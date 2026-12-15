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

/**
 * Small native view components for LogLensApp. No external UI dependencies.
 */
final class MonitorUi {
    static final int INK = -15260613;
    static final int MUTED = -9273193;
    static final int BRAND = -11118360;
    static final int SOFT = -1118721;
    static final int CANVAS = -657413;
    static final int WHITE = -1;
    static final int UNREAD = 0xFFEEF0F3;
    static final int LINE = -1643534;
    static final int GREEN = -16083844;
    static final int RED = -2667936;
    static final int AMBER = -4821985;

    private MonitorUi() {
    }

    static float sp(Context c, float n) {
        return android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, n,
                c.getResources().getDisplayMetrics());
    }

    static int dp(Context c, float n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }

    static LinearLayout column(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    static LinearLayout row(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    static LinearLayout.LayoutParams lp(Context c, int w, int h) {
        return new LinearLayout.LayoutParams(w < 0 ? w : dp(c, w), h < 0 ? h : dp(c, h));
    }

    static void pad(View v, int n) {
        int p = dp(v.getContext(), n);
        v.setPadding(p, p, p, p);
    }

    static void gap(LinearLayout p, int h) {
        p.addView(new View(p.getContext()), lp(p.getContext(), 1, h));
    }

    static void round(View v, int fill, int radius, boolean border) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(v.getContext(), radius));
        if (border) {
            bg.setStroke(dp(v.getContext(), 1), LINE);
        }
        v.setBackground(bg);
    }

    static void feedback(View view, int fill, int radius) {
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        int active = fill == BRAND ? 0xFF4546C7 : fill == 0 ? 0x225658E8 : blend(fill, BRAND, .12f);
        int[][] selected = {new int[]{android.R.attr.state_pressed}, new int[]{android.R.attr.state_hovered}, new int[]{android.R.attr.state_focused}};
        for (int[] state : selected) {
            states.addState(state, shape(view.getContext(), active, radius));
        }
        states.addState(new int[]{}, shape(view.getContext(), fill, radius));
        view.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(fill == BRAND ? 0x44FFFFFF : 0x335658E8), states,
                shape(view.getContext(), WHITE, radius)));
    }

    private static GradientDrawable shape(Context context, int fill, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(context, radius));
        return shape;
    }

    private static int blend(int base, int tint, float amount) {
        int red = Math.round(android.graphics.Color.red(base) * (1 - amount) +
                android.graphics.Color.red(tint) * amount), green = Math.round(
                android.graphics.Color.green(base) * (1 - amount) +
                        android.graphics.Color.green(tint) * amount), blue = Math.round(
                android.graphics.Color.blue(base) * (1 - amount) + android.graphics.Color.blue(tint) * amount);
        return android.graphics.Color.argb(android.graphics.Color.alpha(base), red, green, blue);
    }

    static TextView text(Context c, String s, int size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(UiText.text(c, s));
        t.setTextSize(size);
        t.setTextColor(color);
        t.setFontFeatureSettings("kern");
        t.setLineSpacing(dp(c, 2), 1);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return t;
    }

    static TextView label(Context c, String s) {
        TextView t = text(c, s, 10, MUTED, true);
        t.setLetterSpacing(.09f);
        return t;
    }

    static TextView muted(Context c, String s) {
        return text(c, s, 12, MUTED, false);
    }

    static TextView pill(Context c, String s, int color, int fill) {
        TextView t = text(c, s, 10, color, true);
        t.setPadding(dp(c, 9), dp(c, 5), dp(c, 9), dp(c, 5));
        round(t, fill, 7, false);
        return t;
    }

    static TextView button(Context c, String s, boolean primary, Runnable action) {
        TextView b = text(c, s, 13, primary ? WHITE : BRAND, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 48));
        b.setPadding(dp(c, 14), dp(c, 11), dp(c, 14), dp(c, 11));
        feedback(b, primary ? BRAND : SOFT, 12);
        b.setOnClickListener(v -> action.run());
        b.setFocusable(true);
        return b;
    }

    static LinearLayout card(Context c) {
        LinearLayout v = column(c);
        pad(v, 17);
        round(v, WHITE, 17, true);
        return v;
    }

    static void addCard(LinearLayout parent, View view) {
        LinearLayout.LayoutParams p = lp(parent.getContext(), -1, -2);
        p.bottomMargin = dp(parent.getContext(), 12);
        parent.addView(view, p);
    }

    static EditText input(Context c, String hint, String value, boolean multiline) {
        EditText e = new EditText(c);
        e.setHint(UiText.text(c, hint));
        e.setText(value);
        e.setTextSize(13);
        e.setTextColor(INK);
        e.setHintTextColor(MUTED);
        e.setSingleLine(!multiline);
        e.setBackgroundTintList(null);
        pad(e, 13);
        round(e, CANVAS, 11, true);
        if (multiline) {
            e.setGravity(Gravity.TOP);
            e.setMinLines(7);
            e.setTypeface(Typeface.MONOSPACE);
        }
        return e;
    }

    static int severityColor(String s) {
        if (s.equals("Nghiêm trọng")) {
            return RED;
        }
        if (s.equals("Cao")) {
            return AMBER;
        }
        if (s.equals("Thấp")) {
            return GREEN;
        }
        if (s.equals("Chưa phân loại")) {
            return MUTED;
        }
        return BRAND;
    }

    static int severityFill(String s) {
        if (s.equals("Nghiêm trọng")) {
            return 0xFFFFEEF1;
        }
        if (s.equals("Cao")) {
            return 0xFFFFF4E5;
        }
        return SOFT;
    }
}
