package kz.minesweeper.assistant;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Minimal zero-flicker AccessibilityService overlay bot for Draziw.Button.Mines.
 * Shows only a single Start / Stop button tucked inside the top cutout strip so it never
 * overlaps the board or flickers during screenshots.
 */
public final class BotService extends AccessibilityService {
  private static WeakReference<BotService> instance = new WeakReference<>(null);

  public static BotService getInstance() {
    return instance.get();
  }

  private static final String TAG = "MinesweeperBot";
  private static final long TAP_GAP_MS = 42;
  private static final long TAP_DURATION_MS = 30;
  private static final long MIN_SCREENSHOT_INTERVAL_MS = 1080;
  private static final int MAX_TAP_RETRIES = 3;

  private final Handler main = new Handler(Looper.getMainLooper());
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final RunStats stats = new RunStats();

  private WindowManager wm;
  private Button toggleBtn;
  private WindowManager.LayoutParams btnParams;

  private boolean running = false;
  private long lastScreenshotMs = 0;
  private long gameStartMs = 0;
  private long gameSolveUs = 0;
  private int gameSafe = 0;
  private int gameFlags = 0;
  private int gameGuesses = 0;
  private int generation = 0;
  private int stallCount = 0;
  private int lastCov = -1;
  private int lastFlags = -1;
  private int sameBoardTicks = 0;

  @Override
  protected void onServiceConnected() {
    super.onServiceConnected();
    instance = new WeakReference<>(this);
    wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    createOverlay();
  }

  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {}

  @Override
  public void onInterrupt() {
    stopBot("Interrupted");
  }

  @Override
  public void onDestroy() {
    stopBot("Stopped");
    if (wm != null && toggleBtn != null) {
      try {
        wm.removeView(toggleBtn);
      } catch (Exception ignored) {
      }
    }
    worker.shutdownNow();
    instance = new WeakReference<>(null);
    super.onDestroy();
  }

  private void createOverlay() {
    int flags =
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;

    toggleBtn = new Button(this);
    toggleBtn.setAllCaps(false);
    toggleBtn.setTextSize(10.5f);
    toggleBtn.setTypeface(Typeface.DEFAULT_BOLD);
    toggleBtn.setMinWidth(0);
    toggleBtn.setMinimumWidth(0);
    toggleBtn.setMinHeight(0);
    toggleBtn.setMinimumHeight(0);
    toggleBtn.setPadding(UiTheme.dp(this, 6), 0, UiTheme.dp(this, 6), 0);
    toggleBtn.setOnClickListener(
        v -> {
          if (running) {
            stopBot("Stopped");
          } else {
            startRun();
          }
        });
    applyIdleStyle();

    btnParams =
        new WindowManager.LayoutParams(
            UiTheme.dp(this, 78),
            UiTheme.dp(this, 24),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT);
    btnParams.gravity = Gravity.TOP | Gravity.END;
    btnParams.x = UiTheme.dp(this, 10);
    btnParams.y = UiTheme.dp(this, 3);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      btnParams.layoutInDisplayCutoutMode =
          WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      btnParams.layoutInDisplayCutoutMode =
          WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    }

    attachTapOrDrag(toggleBtn);
    wm.addView(toggleBtn, btnParams);
  }

  private void attachTapOrDrag(View target) {
    target.setOnTouchListener(
        new View.OnTouchListener() {
          float startX, startY;
          int initX, initY;
          boolean moved;

          @Override
          public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
              case MotionEvent.ACTION_DOWN:
                startX = e.getRawX();
                startY = e.getRawY();
                initX = btnParams.x;
                initY = btnParams.y;
                moved = false;
                return true;
              case MotionEvent.ACTION_MOVE:
                int dx = Math.round(e.getRawX() - startX);
                int dy = Math.round(e.getRawY() - startY);
                if (Math.abs(dx) > 8 || Math.abs(dy) > 8) {
                  moved = true;
                  btnParams.x = Math.max(0, initX - dx);
                  btnParams.y = Math.max(0, initY + dy);
                  wm.updateViewLayout(target, btnParams);
                }
                return true;
              case MotionEvent.ACTION_UP:
                if (!moved) v.performClick();
                return true;
              default:
                return false;
            }
          }
        });
  }

  private void applyIdleStyle() {
    if (toggleBtn == null) return;
    toggleBtn.setText("▶ Start");
    UiTheme.styleButton(toggleBtn, UiTheme.PRIMARY_BG, 0, 0xFFFFFFFF, 12);
  }

  private void applyRunningStyle() {
    if (toggleBtn == null) return;
    toggleBtn.setText("■ Stop");
    UiTheme.styleButton(toggleBtn, UiTheme.RED_BG, UiTheme.RED_INK, UiTheme.RED_INK, 12);
  }

  private void stopBot(String reason) {
    generation++;
    running = false;
    if (reason != null) Log.i(TAG, "STOP " + reason);
    main.post(this::applyIdleStyle);
  }

  private void startRun() {
    final int gen = ++generation;
    running = true;
    resetGameCounters();
    main.post(this::applyRunningStyle);
    scheduleStep(gen, 100);
  }

  private void resetGameCounters() {
    MinesReader.resetGridLock();
    gameStartMs = SystemClock.elapsedRealtime();
    gameSolveUs = 0;
    gameSafe = 0;
    gameFlags = 0;
    gameGuesses = 0;
    stallCount = 0;
    lastCov = -1;
    lastFlags = -1;
    sameBoardTicks = 0;
  }

  private void scheduleStep(int gen, long delayMs) {
    if (!running || gen != generation) return;
    main.postDelayed(
        () -> {
          if (!running || gen != generation) return;
          captureFrame(
              bitmap -> {
                if (!running || gen != generation) return;
                try {
                  stepFromBitmap(bitmap, gen);
                } catch (Throwable e) {
                  Log.w(TAG, "Step error: " + e.getMessage());
                  stallCount++;
                  if (stallCount > 6) {
                    stopBot("Error: " + e.getMessage());
                  } else {
                    scheduleStep(gen, 1100);
                  }
                }
              },
              () -> {
                if (running && gen == generation) scheduleStep(gen, 1100);
              });
        },
        delayMs);
  }

  private interface TapAction {
    void run(Runnable next);
  }

  private void stepFromBitmap(Bitmap bitmap, int gen) {
    MinesReader.ScanResult scan = MinesReader.scan(bitmap, getRootInActiveWindow());

    if (scan.gameWon) {
      finishGame(gen, true);
      return;
    }

    if (scan.gameLost) {
      finishGame(gen, false);
      return;
    }

    if (scan.coveredCount == lastCov && scan.flagCount == lastFlags) {
      sameBoardTicks++;
      if (sameBoardTicks >= 4) {
        stopBot("Paused: board stopped changing");
        return;
      }
    } else {
      sameBoardTicks = 0;
      lastCov = scan.coveredCount;
      lastFlags = scan.flagCount;
    }

    int remainingUnflagged = scan.coveredCount;
    if (remainingUnflagged == 0) {
      if (scan.flagCount < scan.totalMines) {
        Log.w(
            TAG,
            "False cov=0 guard: flags="
                + scan.flagCount
                + " < total="
                + scan.totalMines
                + ", unlocking grid and rescanning.");
        MinesReader.resetGridLock();
        scheduleStep(gen, 1100);
        return;
      }
      finishGame(gen, true);
      return;
    }

    String reqJson;
    try {
      JSONObject req = new JSONObject();
      req.put("rows", scan.rows);
      req.put("cols", scan.cols);
      req.put("total_mines", scan.totalMines);
      JSONArray arr = new JSONArray();
      for (int v : scan.cells) arr.put(v);
      req.put("cells", arr);
      reqJson = req.toString();
    } catch (Exception e) {
      throw new IllegalStateException("JSON error: " + e.getMessage());
    }

    String raw = NativeSolver.solve(reqJson);
    try {
      JSONObject res = new JSONObject(raw);
      if (res.has("error")) {
        throw new IllegalStateException("Solver: " + res.getString("error"));
      }
      long solveUs = res.optLong("solve_time_us", 0);
      gameSolveUs += solveUs;
      String tier = res.optString("tier", "none");

      JSONArray safeArr = res.optJSONArray("safe");
      JSONArray minesArr = res.optJSONArray("mines");
      List<Integer> safe = new ArrayList<>();
      List<Integer> mines = new ArrayList<>();
      if (safeArr != null) for (int i = 0; i < safeArr.length(); i++) safe.add(safeArr.getInt(i));
      if (minesArr != null) for (int i = 0; i < minesArr.length(); i++) mines.add(minesArr.getInt(i));

      boolean winAfterFlags =
          safe.isEmpty() && !mines.isEmpty() && mines.size() == remainingUnflagged;

      List<TapAction> actions = new ArrayList<>();
      boolean needFlagMode = !mines.isEmpty();

      if (needFlagMode) {
        if (!scan.flagModeActive) {
          actions.add(
              next -> tapPoint(scan.toggleBounds.centerX(), scan.toggleBounds.centerY(), 0, gen, next));
        }
        for (int idx : mines) {
          float mx = scan.cellCenterX(idx);
          float my = scan.cellCenterY(idx);
          gameFlags++;
          actions.add(next -> tapPoint(mx, my, 0, gen, next));
        }
        actions.add(
            next -> tapPoint(scan.toggleBounds.centerX(), scan.toggleBounds.centerY(), 0, gen, next));
      } else if (scan.flagModeActive && (!safe.isEmpty() || res.has("guess"))) {
        actions.add(
            next -> tapPoint(scan.toggleBounds.centerX(), scan.toggleBounds.centerY(), 0, gen, next));
      }

      if (!safe.isEmpty()) {
        for (int idx : safe) {
          float sx = scan.cellCenterX(idx);
          float sy = scan.cellCenterY(idx);
          gameSafe++;
          actions.add(next -> tapPoint(sx, sy, 0, gen, next));
        }
      } else if (mines.isEmpty()) {
        if (res.isNull("guess")) {
          finishGame(gen, true);
          return;
        }
        int g = res.getInt("guess");
        double prob = res.optDouble("guess_mine_prob", 0.0);
        if (!"opening".equals(tier)) gameGuesses++;
        float gx = scan.cellCenterX(g);
        float gy = scan.cellCenterY(g);
        Log.i(
            TAG,
            String.format(
                "GUESS tier=%s cell=R%dC%d mineProb=%.1f%% solve=%dus",
                tier, g / scan.cols + 1, g % scan.cols + 1, prob * 100.0, solveUs));
        gameSafe++;
        actions.add(next -> tapPoint(gx, gy, 0, gen, next));
      }

      Log.i(
          TAG,
          String.format(
              "SCAN %dx%d cov=%d flags=%d flagMode=%b tier=%s safe=%d mines=%d solve=%dus",
              scan.rows,
              scan.cols,
              scan.coveredCount,
              scan.flagCount,
              scan.flagModeActive,
              tier,
              safe.size(),
              mines.size(),
              solveUs));

      stallCount = 0;
      if (actions.isEmpty()) {
        scheduleStep(gen, 1100);
        return;
      }
      runActions(
          actions,
          0,
          gen,
          () -> {
            if (winAfterFlags) {
              finishGame(gen, true);
            } else {
              scheduleStep(gen, 320);
            }
          });
    } catch (IllegalStateException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException("Parse error: " + e.getMessage());
    }
  }

  private void runActions(List<TapAction> actions, int idx, int gen, Runnable onDone) {
    if (!running || gen != generation) return;
    if (idx >= actions.size()) {
      main.post(onDone);
      return;
    }
    actions
        .get(idx)
        .run(() -> main.postDelayed(() -> runActions(actions, idx + 1, gen, onDone), TAP_GAP_MS));
  }

  private void finishGame(int gen, boolean won) {
    long elapsedMs = SystemClock.elapsedRealtime() - gameStartMs;
    stats.add(won, elapsedMs, gameSolveUs, gameSafe, gameFlags, gameGuesses);
    Log.i(
        TAG,
        String.format(
            "GAME_END result=%s elapsed=%.2fs safe=%d flags=%d guesses=%d engine=%s",
            won ? "WIN" : "LOSS",
            elapsedMs / 1000.0,
            gameSafe,
            gameFlags,
            gameGuesses,
            RunStats.formatUs(gameSolveUs)));
    stopBot(won ? "WIN" : "LOSS");
  }

  private interface BitmapCallback {
    void onBitmap(Bitmap bitmap);
  }

  /** Never hides the overlay button — it lives in the top cutout strip outside the board. */
  private void captureFrame(BitmapCallback onOk, Runnable onFail) {
    long now = SystemClock.elapsedRealtime();
    long wait = Math.max(0, MIN_SCREENSHOT_INTERVAL_MS - (now - lastScreenshotMs));
    long delay = Math.max(40, wait);
    main.postDelayed(
        () -> {
          lastScreenshotMs = SystemClock.elapsedRealtime();
          takeScreenshot(
              Display.DEFAULT_DISPLAY,
              worker,
              new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult result) {
                  Bitmap soft = null;
                  try {
                    HardwareBuffer hb = result.getHardwareBuffer();
                    Bitmap hw = Bitmap.wrapHardwareBuffer(hb, result.getColorSpace());
                    soft = hw.copy(Bitmap.Config.ARGB_8888, false);
                    hw.recycle();
                    hb.close();
                    onOk.onBitmap(soft);
                  } catch (Throwable e) {
                    Log.w(TAG, "Frame copy error: " + e.getMessage());
                    if (onFail != null) onFail.run();
                  } finally {
                    if (soft != null) soft.recycle();
                  }
                }

                @Override
                public void onFailure(int errorCode) {
                  Log.w(TAG, "Screenshot failed code=" + errorCode);
                  if (onFail != null) onFail.run();
                }
              });
        },
        delay);
  }

  private void tapPoint(float x, float y, int attempt, int gen, Runnable after) {
    if (!running || gen != generation) return;
    Path path = new Path();
    path.moveTo(x, y);
    GestureDescription.StrokeDescription stroke =
        new GestureDescription.StrokeDescription(path, 0, TAP_DURATION_MS);
    GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
    boolean ok =
        dispatchGesture(
            gesture,
            new GestureResultCallback() {
              @Override
              public void onCompleted(GestureDescription gestureDescription) {
                if (after != null && gen == generation) main.post(after);
              }

              @Override
              public void onCancelled(GestureDescription gestureDescription) {
                if (!running || gen != generation) return;
                if (attempt < MAX_TAP_RETRIES) {
                  long backoff = 280L * (attempt + 1);
                  main.postDelayed(() -> tapPoint(x, y, attempt + 1, gen, after), backoff);
                } else if (after != null) {
                  main.postDelayed(after, 100);
                }
              }
            },
            main);
    if (!ok && running && gen == generation) {
      stopBot("Gesture rejected by Android.");
    }
  }
}
