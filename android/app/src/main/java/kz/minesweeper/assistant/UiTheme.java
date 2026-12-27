package kz.minesweeper.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.Button;

final class UiTheme {
  static final int PAGE_BG = 0xFFFAF8EF;
  static final int PANEL_BG = 0xF2FAF8EF;
  static final int CARD_BG = 0xFFFFFFFF;
  static final int BORDER = 0xFFDDD2C3;
  static final int INK = 0xFF2E2924;
  static final int MUTED = 0xFF7D7063;
  static final int PRIMARY_BG = 0xFF8F7A66;
  static final int TEAL = 0xFF1F8A70;
  static final int TEAL_BG = 0xFFE3F4EE;
  static final int RED_INK = 0xFFB91C1C;
  static final int RED_BG = 0xFFFDECEC;
  static final int RIPPLE = 0x22776E65;

  private UiTheme() {}

  static int dp(Context context, int value) {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }

  static GradientDrawable rounded(Context context, int fill, int stroke, int radiusDp) {
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(fill);
    shape.setCornerRadius(radiusDp * context.getResources().getDisplayMetrics().density);
    if (stroke != 0) shape.setStroke(Math.max(1, dp(context, 1)), stroke);
    return shape;
  }

  static void styleButton(Button button, int fill, int stroke, int ink, int radiusDp) {
    button.setStateListAnimator(null);
    button.setElevation(0f);
    button.setAllCaps(false);
    button.setTextColor(ink);
    button.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(RIPPLE), rounded(button.getContext(), fill, stroke, radiusDp), null));
  }
}
