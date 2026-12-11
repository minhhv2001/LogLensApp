package vn.loglens.app.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small native view components for LogLensApp. No external UI dependencies. */
final class MonitorUi {
  static final int INK = 0xFF17243B, MUTED = 0xFF728097, BRAND = 0xFF5658E8;
  static final int SOFT = 0xFFEEEDFF, CANVAS = 0xFFF5F7FB, WHITE = 0xFFFFFFFF;
  static final int LINE = 0xFFE6EBF2, GREEN = 0xFF0A947C, RED = 0xFFD74A60, AMBER = 0xFFB66C1F;
  private MonitorUi() {}
  static int dp(Context c, float n) { return Math.round(n * c.getResources().getDisplayMetrics().density); }
  static LinearLayout column(Context c) {
    LinearLayout v = new LinearLayout(c); v.setOrientation(LinearLayout.VERTICAL); return v;
  }
  static LinearLayout row(Context c) {
    LinearLayout v = new LinearLayout(c); v.setOrientation(LinearLayout.HORIZONTAL);
    v.setGravity(Gravity.CENTER_VERTICAL); return v;
  }
  static LinearLayout.LayoutParams lp(Context c, int w, int h) {
    return new LinearLayout.LayoutParams(w < 0 ? w : dp(c, w), h < 0 ? h : dp(c, h));
  }
  static void pad(View v, int n) { int p = dp(v.getContext(), n); v.setPadding(p, p, p, p); }
  static void gap(LinearLayout p, int h) { p.addView(new View(p.getContext()), lp(p.getContext(), 1, h)); }
  static void round(View v, int fill, int radius, boolean border) {
    GradientDrawable bg = new GradientDrawable(); bg.setColor(fill); bg.setCornerRadius(dp(v.getContext(), radius));
    if (border) bg.setStroke(dp(v.getContext(), 1), LINE); v.setBackground(bg);
  }
  static TextView text(Context c, String s, int size, int color, boolean bold) {
    TextView t = new TextView(c); t.setText(s); t.setTextSize(size); t.setTextColor(color);
    t.setFontFeatureSettings("kern"); t.setLineSpacing(dp(c, 2), 1);
    t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL)); return t;
  }
  static TextView label(Context c, String s) {
    TextView t = text(c, s, 10, MUTED, true); t.setLetterSpacing(.09f); return t;
  }
  static TextView muted(Context c, String s) { return text(c, s, 12, MUTED, false); }
  static TextView pill(Context c, String s, int color, int fill) {
    TextView t = text(c, s, 10, color, true);
    t.setPadding(dp(c, 9), dp(c, 5), dp(c, 9), dp(c, 5)); round(t, fill, 7, false); return t;
  }
  static TextView button(Context c, String s, boolean primary, Runnable action) {
    TextView b = text(c, s, 13, primary ? WHITE : BRAND, true);
    b.setGravity(Gravity.CENTER); b.setMinHeight(dp(c, 48));
    b.setPadding(dp(c, 14), dp(c, 11), dp(c, 14), dp(c, 11)); round(b, primary ? BRAND : SOFT, 12, false);
    b.setOnClickListener(v -> action.run()); b.setFocusable(true); return b;
  }
  static LinearLayout card(Context c) {
    LinearLayout v = column(c); pad(v, 17); round(v, WHITE, 17, true); return v;
  }
  static void addCard(LinearLayout parent, View view) {
    LinearLayout.LayoutParams p = lp(parent.getContext(), -1, -2);
    p.bottomMargin = dp(parent.getContext(), 12); parent.addView(view, p);
  }
  static EditText input(Context c, String hint, String value, boolean multiline) {
    EditText e = new EditText(c); e.setHint(hint); e.setText(value); e.setTextSize(13);
    e.setTextColor(INK); e.setHintTextColor(MUTED); e.setSingleLine(!multiline);
    e.setBackgroundTintList(null); pad(e, 13); round(e, CANVAS, 11, true);
    if (multiline) { e.setGravity(Gravity.TOP); e.setMinLines(7); e.setTypeface(Typeface.MONOSPACE); }
    return e;
  }
  static int severityColor(String s) {
    if (s.equals("Nghiêm trọng")) return RED; if (s.equals("Cao")) return AMBER; return BRAND;
  }
  static int severityFill(String s) {
    if (s.equals("Nghiêm trọng")) return 0xFFFFEEF1; if (s.equals("Cao")) return 0xFFFFF4E5; return SOFT;
  }
}
