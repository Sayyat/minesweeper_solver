package kz.minesweeper.assistant;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Setup screen to enable Accessibility overlay and launch Minesweeper (Draziw.Button.Mines). */
public final class MainActivity extends Activity {
  static final String TARGET_PACKAGE = "Draziw.Button.Mines";

  private TextView statusText;
  private Button enableBtn;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(UiTheme.PAGE_BG);
    int p = UiTheme.dp(this, 24);
    root.setPadding(p, UiTheme.dp(this, 56), p, p);

    TextView title = new TextView(this);
    title.setText("Minesweeper Bot");
    title.setTextSize(30f);
    title.setTypeface(Typeface.DEFAULT_BOLD);
    title.setTextColor(UiTheme.INK);
    root.addView(title);

    TextView subtitle = new TextView(this);
    subtitle.setText("Classic Minesweeper · Rust Tank/CSP + Overlay");
    subtitle.setTextSize(14f);
    subtitle.setTextColor(UiTheme.MUTED);
    LinearLayout.LayoutParams subLp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    subLp.topMargin = UiTheme.dp(this, 6);
    subLp.bottomMargin = UiTheme.dp(this, 24);
    root.addView(subtitle, subLp);

    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setBackground(UiTheme.rounded(this, UiTheme.CARD_BG, UiTheme.BORDER, 16));
    int cp = UiTheme.dp(this, 18);
    card.setPadding(cp, cp, cp, cp);

    statusText = new TextView(this);
    statusText.setTextSize(15f);
    statusText.setTypeface(Typeface.DEFAULT_BOLD);
    card.addView(statusText);

    TextView help = new TextView(this);
    help.setText(
        "1. Enable Minesweeper Bot in Accessibility Settings.\n"
            + "2. Open Minesweeper and start any game.\n"
            + "3. Tap Start / Stop on the top corner button.");
    help.setTextSize(14f);
    help.setLineSpacing(UiTheme.dp(this, 4), 1f);
    help.setTextColor(UiTheme.MUTED);
    LinearLayout.LayoutParams helpLp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    helpLp.topMargin = UiTheme.dp(this, 12);
    card.addView(help, helpLp);

    root.addView(card);

    enableBtn = new Button(this);
    enableBtn.setText("Open Accessibility Settings");
    enableBtn.setTextSize(15f);
    enableBtn.setTypeface(Typeface.DEFAULT_BOLD);
    UiTheme.styleButton(enableBtn, UiTheme.PRIMARY_BG, 0, 0xFFFFFFFF, 12);
    enableBtn.setOnClickListener(
        v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    LinearLayout.LayoutParams btnLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 50));
    btnLp.topMargin = UiTheme.dp(this, 20);
    root.addView(enableBtn, btnLp);

    Button launchBtn = new Button(this);
    launchBtn.setText("Open Minesweeper");
    launchBtn.setTextSize(15f);
    launchBtn.setTypeface(Typeface.DEFAULT_BOLD);
    UiTheme.styleButton(launchBtn, UiTheme.TEAL_BG, UiTheme.TEAL, UiTheme.TEAL, 12);
    launchBtn.setOnClickListener(
        v -> {
          Intent intent = getPackageManager().getLaunchIntentForPackage(TARGET_PACKAGE);
          if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
          } else {
            statusText.setText("Minesweeper (Draziw.Button.Mines) is not installed.");
            statusText.setTextColor(UiTheme.RED_INK);
          }
        });
    LinearLayout.LayoutParams lLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 50));
    lLp.topMargin = UiTheme.dp(this, 12);
    root.addView(launchBtn, lLp);

    TextView footer = new TextView(this);
    footer.setText("100% offline · Tank/CSP exact probability solver");
    footer.setGravity(Gravity.CENTER);
    footer.setTextSize(12f);
    footer.setTextColor(UiTheme.MUTED);
    LinearLayout.LayoutParams fLp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    fLp.topMargin = UiTheme.dp(this, 28);
    root.addView(footer, fLp);

    setContentView(root);
  }

  @Override
  protected void onResume() {
    super.onResume();
    boolean active = BotService.getInstance() != null;
    if (active) {
      statusText.setText("● Overlay active — ready to solve");
      statusText.setTextColor(UiTheme.TEAL);
      enableBtn.setText("Accessibility Settings");
    } else {
      statusText.setText("○ Accessibility service is OFF");
      statusText.setTextColor(UiTheme.RED_INK);
      enableBtn.setText("Enable Accessibility Service");
    }
  }
}
