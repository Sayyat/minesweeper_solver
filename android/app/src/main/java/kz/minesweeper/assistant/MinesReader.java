package kz.minesweeper.assistant;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

/**
 * Zero-OCR, pixel-exact board reader for Draziw.Button.Mines (classic Windows 95 beveled theme).
 * Automatically detects grid dimensions (rows x cols), covered/flagged/opened cells, digits 0..8,
 * Dig/Flag toggle state, and game-over (exploded mine) state.
 */
final class MinesReader {
  static final int FLAG = -2;
  static final int COVERED = -1;

  static final class ScanResult {
    final Rect board;
    final int rows;
    final int cols;
    final float cellW;
    final float cellH;
    final int[] cells; // length rows * cols (-2=flag, -1=covered, 0..8=digit)
    final int coveredCount;
    final int flagCount;
    final int totalMines;
    final boolean flagModeActive;
    final boolean gameLost;
    final boolean gameWon;
    final Rect toggleBounds;
    final Rect smileyBounds;

    ScanResult(
        Rect board,
        int rows,
        int cols,
        float cellW,
        float cellH,
        int[] cells,
        int coveredCount,
        int flagCount,
        int totalMines,
        boolean flagModeActive,
        boolean gameLost,
        boolean gameWon,
        Rect toggleBounds,
        Rect smileyBounds) {
      this.board = board;
      this.rows = rows;
      this.cols = cols;
      this.cellW = cellW;
      this.cellH = cellH;
      this.cells = cells;
      this.coveredCount = coveredCount;
      this.flagCount = flagCount;
      this.totalMines = totalMines;
      this.flagModeActive = flagModeActive;
      this.gameLost = gameLost;
      this.gameWon = gameWon;
      this.toggleBounds = toggleBounds;
      this.smileyBounds = smileyBounds;
    }

    float cellCenterX(int idx) {
      int c = idx % cols;
      return board.left + (c + 0.5f) * cellW;
    }

    float cellCenterY(int idx) {
      int r = idx / cols;
      return board.top + (r + 0.5f) * cellH;
    }
  }

  private static final class LockedGrid {
    final int rows, cols, left, top;
    final float cellW, cellH;

    LockedGrid(int rows, int cols, int left, int top, float cellW, float cellH) {
      this.rows = rows;
      this.cols = cols;
      this.left = left;
      this.top = top;
      this.cellW = cellW;
      this.cellH = cellH;
    }
  }

  private static LockedGrid lockedGrid = null;

  static void resetGridLock() {
    lockedGrid = null;
  }

  private MinesReader() {}

  static ScanResult scan(Bitmap bitmap, AccessibilityNodeInfo root) {
    if (bitmap == null) throw new IllegalArgumentException("Empty screenshot");
    int w = bitmap.getWidth();
    int h = bitmap.getHeight();
    int[] pixels = new int[w * h];
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h);

    // Check for blue Victory celebration screen first (Draziw confetti screen).
    if (isVictoryScreen(pixels, w, h)) {
      return new ScanResult(
          new Rect(0, 0, w, h),
          0,
          0,
          0f,
          0f,
          new int[0],
          0,
          0,
          0,
          false,
          false,
          true,
          new Rect(0, 0, 1, 1),
          new Rect(0, 0, 1, 1));
    }

    // Find board & header button bounds via AccessibilityNodeInfo when available, with ratio fallback.
    Rect boardRect = findNodeBounds(root, "Draziw.Button.Mines:id/minesweeper_board");
    if (boardRect == null) {
      boardRect = new Rect(Math.round(w * 0.011f), Math.round(h * 0.109f), Math.round(w * 0.989f), h - 6);
    }
    Rect smileyRect = findNodeBounds(root, "Draziw.Button.Mines:id/buttonBegin");
    if (smileyRect == null) {
      smileyRect =
          new Rect(
              Math.round(w * 0.447f),
              Math.round(h * 0.049f),
              Math.round(w * 0.553f),
              Math.round(h * 0.096f));
    }
    Rect toggleRect = findNodeBounds(root, "Draziw.Button.Mines:id/ButtonMineFlag");
    if (toggleRect == null) {
      toggleRect =
          new Rect(
              Math.round(w * 0.614f),
              Math.round(h * 0.049f),
              Math.round(w * 0.719f),
              Math.round(h * 0.096f));
    }

    int cols;
    int rows;
    int left;
    int top;
    float cellW;
    float cellH;
    if (lockedGrid != null) {
      rows = lockedGrid.rows;
      cols = lockedGrid.cols;
      left = lockedGrid.left;
      top = lockedGrid.top;
      cellW = lockedGrid.cellW;
      cellH = lockedGrid.cellH;
    } else {
      // Dynamically detect exact board bottom (for 9x9, 16x16, 16x30 boards that leave flat gray space below).
      int detectedBottom = detectBoardBottom(pixels, w, h, boardRect);
      Rect activeArea = new Rect(boardRect.left, boardRect.top, boardRect.right, detectedBottom);

      int[] xs = detectGridLines(pixels, w, h, true, activeArea);
      int[] ys = detectGridLines(pixels, w, h, false, activeArea);

      if (xs != null && xs.length >= 2) {
        cols = xs.length - 1;
        left = xs[0];
        cellW = (xs[xs.length - 1] - xs[0]) / (float) cols;
      } else {
        cols = 11;
        left = Math.round(w * 0.0111f);
        cellW = (w - 2f * left) / 11f;
      }
      if (ys != null && ys.length >= 2) {
        rows = ys.length - 1;
        top = ys[0];
        cellH = (ys[ys.length - 1] - ys[0]) / (float) rows;
      } else {
        rows = 20;
        top = Math.round(h * 0.10875f);
        cellH = (detectedBottom - top) / 20f;
      }
      // Lock grid geometry once detected cleanly on a fresh/early board so opened rows never drift!
      lockedGrid = new LockedGrid(rows, cols, left, top, cellW, cellH);
    }

    Rect exactBoard =
        new Rect(
            left,
            top,
            Math.round(left + cols * cellW),
            Math.round(top + rows * cellH));

    boolean flagMode = detectFlagMode(pixels, w, h, toggleRect);

    int[] cells = new int[rows * cols];
    int covered = 0;
    int flags = 0;
    boolean gameLost = false;
    int explodedBombs = 0;

    for (int r = 0; r < rows; r++) {
      int y0 = Math.round(top + r * cellH);
      int y1 = Math.min(h, Math.round(top + (r + 1) * cellH));
      for (int c = 0; c < cols; c++) {
        int x0 = Math.round(left + c * cellW);
        int x1 = Math.min(w, Math.round(left + (c + 1) * cellW));
        int val = classifyCell(pixels, w, h, x0, y0, x1, y1);
        if (val == -99) {
          gameLost = true;
          explodedBombs++;
          cells[r * cols + c] = COVERED;
          covered++;
        } else {
          cells[r * cols + c] = val;
          if (val == COVERED) covered++;
          else if (val == FLAG) flags++;
        }
      }
    }
    if (explodedBombs >= 2) gameLost = true;

    // Read exact remaining mines from the red 7-segment display (works for ALL modes & difficulties!).
    int displayedRem = readMineCounter(pixels, w, h, root);
    int totalMines = displayedRem >= 0 ? (displayedRem + flags) : guessTotalMines(rows, cols);

    return new ScanResult(
        exactBoard,
        rows,
        cols,
        cellW,
        cellH,
        cells,
        covered,
        flags,
        totalMines,
        flagMode,
        gameLost,
        false,
        toggleRect,
        smileyRect);
  }

  private static boolean isVictoryScreen(int[] pixels, int w, int h) {
    // Draziw victory screen is a bright sky-blue backdrop with blue > red + 40 across left/right margins.
    int hits = 0;
    float[] fxs = {0.06f, 0.94f};
    float[] fys = {0.35f, 0.45f, 0.55f, 0.65f, 0.75f};
    for (float fx : fxs) {
      int x = Math.round(w * fx);
      for (float fy : fys) {
        int y = Math.round(h * fy);
        int c = pixels[y * w + x];
        if ((Color.blue(c) - Color.red(c)) > 40 && Color.green(c) > 100) hits++;
      }
    }
    return hits >= 7;
  }

  private static int guessTotalMines(int rows, int cols) {
    if (rows == 20 && cols == 11) return 33;
    if (rows == 9 && cols == 9) return 10;
    if (rows == 16 && cols == 16) return 40;
    if (rows == 30 && cols == 16) return 99;
    return Math.round(rows * cols * 0.15f);
  }

  /** Finds the bottom Y of the actual cell grid (skipping flat gray space below 9x9/16x16/16x30). */
  private static int detectBoardBottom(int[] pixels, int w, int h, Rect board) {
    int xStart = Math.max(0, board.left + 12);
    int xEnd = Math.min(w, board.right - 12);
    for (int y = h - 4; y > board.top + 80; y--) {
      int minR = 255, maxR = 0;
      int rowOff = y * w;
      for (int x = xStart; x < xEnd; x += 12) {
        int c = pixels[rowOff + x];
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        if (Math.abs(r - g) < 16 && Math.abs(g - b) < 16) {
          if (r < minR) minR = r;
          if (r > maxR) maxR = r;
        }
      }
      if (maxR - minR > 60) {
        return Math.min(h - 2, y + 2);
      }
    }
    return h - 4;
  }

  /**
   * Reads the 3 red 7-segment mine counter digits (MinesDysplay3, MinesDysplay2, MinesDysplay1).
   * Returns -1 if any digit cannot be read cleanly.
   */
  private static int readMineCounter(int[] pixels, int w, int h, AccessibilityNodeInfo root) {
    String[] ids = {
      "Draziw.Button.Mines:id/MinesDysplay3",
      "Draziw.Button.Mines:id/MinesDysplay2",
      "Draziw.Button.Mines:id/MinesDysplay1"
    };
    int val = 0;
    for (int i = 0; i < 3; i++) {
      Rect r = findNodeBounds(root, ids[i]);
      if (r == null) {
        int x0 = Math.round(w * (0.022f + i * 0.0556f));
        int x1 = Math.round(w * (0.0778f + i * 0.0556f));
        r = new Rect(x0, Math.round(h * 0.05125f), x1, Math.round(h * 0.09375f));
      }
      int d = read7SegDigit(pixels, w, h, r);
      if (d < 0) return -1;
      val = val * 10 + d;
    }
    return val;
  }

  private static int read7SegDigit(int[] pixels, int w, int h, Rect r) {
    // 7 segments: A(top), B(top-right), C(bot-right), D(bot), E(bot-left), F(top-left), G(mid).
    boolean a = isSegLit(pixels, w, h, r, 0.50f, 0.10f);
    boolean b = isSegLit(pixels, w, h, r, 0.85f, 0.28f);
    boolean c = isSegLit(pixels, w, h, r, 0.85f, 0.72f);
    boolean d = isSegLit(pixels, w, h, r, 0.50f, 0.90f);
    boolean e = isSegLit(pixels, w, h, r, 0.15f, 0.72f);
    boolean f = isSegLit(pixels, w, h, r, 0.15f, 0.28f);
    boolean g = isSegLit(pixels, w, h, r, 0.50f, 0.50f);
    int mask = (a ? 1 : 0) | (b ? 2 : 0) | (c ? 4 : 0) | (d ? 8 : 0)
        | (e ? 16 : 0) | (f ? 32 : 0) | (g ? 64 : 0);
    return switch (mask) {
      case 0b0111111 -> 0;
      case 0b0000110 -> 1;
      case 0b1011011 -> 2;
      case 0b1001111 -> 3;
      case 0b1100110 -> 4;
      case 0b1101101 -> 5;
      case 0b1111101 -> 6;
      case 0b0000111 -> 7;
      case 0b1111111 -> 8;
      case 0b1101111 -> 9;
      default -> -1;
    };
  }

  private static boolean isSegLit(int[] pixels, int w, int h, Rect r, float fx, float fy) {
    int cx = Math.round(r.left + r.width() * fx);
    int cy = Math.round(r.top + r.height() * fy);
    int lit = 0;
    for (int dy = -2; dy <= 2; dy++) {
      for (int dx = -2; dx <= 2; dx++) {
        int x = cx + dx;
        int y = cy + dy;
        if (x >= 0 && x < w && y >= 0 && y < h) {
          int c = pixels[y * w + x];
          if (Color.red(c) > 200 && Color.green(c) < 60 && Color.blue(c) < 60) lit++;
        }
      }
    }
    return lit >= 3;
  }

  /**
   * Detects equally spaced cell starts using dark-to-light bevel/border transitions so cell 0
   * aligns cleanly on its left/top white bevel.
   */
  private static int[] detectGridLines(int[] pixels, int w, int h, boolean horizontal, Rect board) {
    if (horizontal) {
      int y0 = Math.max(0, board.top + 8);
      int y1 = Math.min(h, Math.max(y0 + 20, board.bottom - 8));
      int x0 = Math.max(0, board.left - 4);
      int x1 = Math.min(w, board.right + 4);
      if (y1 <= y0 || x1 <= x0) return null;

      List<Integer> edges = new ArrayList<>();
      boolean prevDark = false;
      for (int x = x0; x < x1; x++) {
        int white = 0;
        int dark = 0;
        int samples = 0;
        for (int y = y0; y < y1; y += 8) {
          int c = pixels[y * w + x];
          int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
          if (Math.abs(r - g) < 12 && Math.abs(g - b) < 12) {
            if (r > 235) white++;
            else if (r < 155) dark++;
          }
          samples++;
        }
        boolean isDark = samples > 0 && dark > samples * 0.40f;
        boolean isWhite = samples > 0 && white > samples * 0.30f;
        if (prevDark && isWhite) edges.add(x);
        prevDark = isDark;
      }
      return snapUniformGrid(edges, board.left, board.right, 28, 100);
    } else {
      int x0 = Math.max(0, board.left + 8);
      int x1 = Math.min(w, board.right - 8);
      int y0 = Math.max(0, board.top - 4);
      int y1 = Math.min(h, board.bottom + 4);
      if (y1 <= y0 || x1 <= x0) return null;

      List<Integer> edges = new ArrayList<>();
      boolean prevDark = false;
      for (int y = y0; y < y1; y++) {
        int white = 0;
        int dark = 0;
        int samples = 0;
        for (int x = x0; x < x1; x += 12) {
          int c = pixels[y * w + x];
          int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
          if (Math.abs(r - g) < 12 && Math.abs(g - b) < 12) {
            if (r > 235) white++;
            else if (r < 155) dark++;
          }
          samples++;
        }
        boolean isDark = samples > 0 && dark > samples * 0.40f;
        boolean isWhite = samples > 0 && white > samples * 0.30f;
        if (prevDark && isWhite) edges.add(y);
        prevDark = isDark;
      }
      return snapUniformGrid(edges, board.top, board.bottom, 28, 100);
    }
  }

  private static int[] snapUniformGrid(
      List<Integer> rawEdges, int minBound, int maxBound, int minStep, int maxStep) {
    if (rawEdges.size() < 4) return null;
    // Deduplicate adjacent trigger pixels (e.g. [8, 9, 72, 73] -> [8, 72]).
    List<Integer> edges = new ArrayList<>();
    for (int e : rawEdges) {
      if (edges.isEmpty() || e - edges.get(edges.size() - 1) > 8) {
        edges.add(e);
      }
    }
    if (edges.size() < 3) return null;

    // Find dominant cell step in [minStep, maxStep], then average all matching gaps to avoid -1px drift.
    int bestStep = -1;
    int bestCount = 0;
    for (int i = 0; i + 1 < edges.size(); i++) {
      int d = edges.get(i + 1) - edges.get(i);
      if (d < minStep || d > maxStep) continue;
      int cnt = 0;
      for (int j = 0; j + 1 < edges.size(); j++) {
        int d2 = edges.get(j + 1) - edges.get(j);
        if (Math.abs(d2 - d) <= 3) cnt++;
      }
      if (cnt > bestCount) {
        bestCount = cnt;
        bestStep = d;
      }
    }
    if (bestStep < minStep || bestCount < 2) return null;
    float sumGap = 0f;
    int gapCnt = 0;
    for (int j = 0; j + 1 < edges.size(); j++) {
      int d2 = edges.get(j + 1) - edges.get(j);
      if (Math.abs(d2 - bestStep) <= 3) {
        sumGap += d2;
        gapCnt++;
      }
    }
    float avgStep = gapCnt > 0 ? sumGap / gapCnt : bestStep;

    // Anchor at the first edge near minBound and span cleanly to maxBound with rounded exact count.
    int start = edges.get(0);
    for (int e : edges) {
      if (e >= minBound - 4 && e <= minBound + 12) {
        start = e;
        break;
      }
    }
    int count = Math.round((maxBound - start) / avgStep);
    if (count < 5 || count > 32) return null;
    float exactStep = (maxBound - start) / (float) count;
    int[] lines = new int[count + 1];
    for (int i = 0; i <= count; i++) {
      lines[i] = Math.round(start + i * exactStep);
    }
    return lines;
  }

  /** Returns true when ButtonMineFlag is in FLAG mode (large red flag icon), false for DIG mode. */
  private static boolean detectFlagMode(int[] pixels, int w, int h, Rect toggleRect) {
    int cx = toggleRect.centerX();
    int cy = toggleRect.centerY();
    int rx = Math.max(10, Math.round(toggleRect.width() * 0.28f));
    int ry = Math.max(10, Math.round(toggleRect.height() * 0.28f));
    int x0 = Math.max(0, cx - rx);
    int x1 = Math.min(w, cx + rx);
    int y0 = Math.max(0, cy - ry);
    int y1 = Math.min(h, cy + ry);
    int red = 0;
    for (int y = y0; y < y1; y++) {
      int rowOff = y * w;
      for (int x = x0; x < x1; x++) {
        int c = pixels[rowOff + x];
        if (Color.red(c) > 190 && Color.green(c) < 80 && Color.blue(c) < 80) red++;
      }
    }
    return red > 120;
  }

  /**
   * Classifies a single Draziw Minesweeper cell:
   * -99 = exploded/revealed mine (game lost), -2 = flag, -1 = covered, 0..8 = opened number.
   */
  private static int classifyCell(int[] pixels, int w, int h, int x0, int y0, int x1, int y1) {
    int cw = Math.max(1, x1 - x0);
    int ch = Math.max(1, y1 - y0);
    int padX = Math.max(6, Math.round(cw * 0.16f));
    int padY = Math.max(6, Math.round(ch * 0.17f));
    int ix0 = Math.max(0, x0 + padX);
    int ix1 = Math.min(w, x1 - padX);
    int iy0 = Math.max(0, y0 + padY);
    int iy1 = Math.min(h, y1 - padY);

    int span = Math.max(1, iy1 - iy0);
    int probe = Math.max(5, Math.round(cw * 0.14f));
    int bestWhiteLeft = 0;
    for (int lx = Math.max(0, x0); lx < Math.min(w, x0 + probe); lx++) {
      int cnt = 0;
      for (int y = iy0; y < iy1; y++) {
        int cl = pixels[y * w + lx];
        if (Color.red(cl) > 238 && Color.green(cl) > 238 && Color.blue(cl) > 238) cnt++;
      }
      if (cnt > bestWhiteLeft) bestWhiteLeft = cnt;
    }
    int bestDarkRight = 0;
    for (int rx = Math.max(0, x1 - probe); rx < Math.min(w, x1); rx++) {
      int cnt = 0;
      for (int y = iy0; y < iy1; y++) {
        int cr = pixels[y * w + rx];
        if (Color.red(cr) < 155 && Color.green(cr) < 155 && Color.blue(cr) < 155) cnt++;
      }
      if (cnt > bestDarkRight) bestDarkRight = cnt;
    }
    boolean coveredBevel = bestWhiteLeft > span * 0.58f && bestDarkRight > span * 0.58f;

    int cBlue = 0, cGreen = 0, cRed = 0, cNavy = 0, cMaroon = 0, cTeal = 0, cBlack = 0, cDgray = 0;
    int area = Math.max(1, (ix1 - ix0) * (iy1 - iy0));
    for (int y = iy0; y < iy1; y++) {
      int rowOff = y * w;
      for (int x = ix0; x < ix1; x++) {
        int c = pixels[rowOff + x];
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        if (b > 200 && r < 80 && g < 80) cBlue++;
        else if (g > 95 && g < 180 && r < 70 && b < 70) cGreen++;
        else if (r > 200 && g < 70 && b < 70) cRed++;
        else if (b > 90 && b < 175 && r < 60 && g < 60) cNavy++;
        else if (r > 90 && r < 175 && g < 60 && b < 60) cMaroon++;
        else if (g > 90 && g < 175 && b > 90 && b < 175 && r < 60) cTeal++;
        else if (r < 50 && g < 50 && b < 50) cBlack++;
        else if (Math.abs(r - 128) < 20 && Math.abs(g - 128) < 20 && Math.abs(b - 128) < 20) cDgray++;
      }
    }

    if (coveredBevel) {
      if (cRed > area * 0.05f && cBlack > area * 0.015f) return FLAG;
      return COVERED;
    }

    // Exploded red mine cell has BOTH red background AND a black bomb inside (digit '3' has 0% black!).
    if (cRed > area * 0.35f && cBlack > area * 0.10f) return -99;
    // Revealed black bomb icon on loss (much heavier than digit '7').
    if (cBlack > area * 0.32f) return -99;

    int minGlyph = Math.max(40, Math.round(area * 0.035f));
    if (cBlue > minGlyph) return 1;
    if (cGreen > minGlyph) return 2;
    if (cRed > minGlyph) return 3;
    if (cNavy > minGlyph) return 4;
    if (cMaroon > minGlyph) return 5;
    if (cTeal > minGlyph) return 6;
    if (cBlack > minGlyph) return 7;
    if (cDgray > minGlyph * 2) return 8;
    return 0;
  }

  private static Rect findNodeBounds(AccessibilityNodeInfo node, String targetId) {
    if (node == null) return null;
    if (targetId.equals(node.getViewIdResourceName())) {
      Rect r = new Rect();
      node.getBoundsInScreen(r);
      if (r.width() > 10 && r.height() > 10) return r;
    }
    int n = node.getChildCount();
    for (int i = 0; i < n; i++) {
      AccessibilityNodeInfo child = node.getChild(i);
      if (child != null) {
        Rect found = findNodeBounds(child, targetId);
        if (found != null) return found;
      }
    }
    return null;
  }
}
