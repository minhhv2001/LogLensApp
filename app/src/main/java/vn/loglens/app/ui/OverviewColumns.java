package vn.loglens.app.ui;

import android.content.Context;
import android.graphics.*;
import android.text.TextUtils;
import android.view.*;

import java.util.Locale;
import java.util.function.IntConsumer;

import static vn.loglens.app.ui.MonitorUi.*;

/**
 * Native vertical bars. Null values mean unavailable, never invented zero counts.
 */
@android.annotation.SuppressLint("ViewConstructor")
final class OverviewColumns extends View {
    private final String[] labels;
    private final long[] values;
    private final int[] colors;
    private final IntConsumer selected;
    private final android.text.TextPaint paint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private float downX;
    private float downY;
    private int tapped = -1;

    OverviewColumns(Context context, String[] labels, long[] values, int[] colors, IntConsumer selected) {
        super(context);
        this.labels = labels;
        this.values = values;
        this.colors = colors;
        this.selected = selected;
        setClickable(values != null && labels.length > 0);
        setFocusable(isClickable());
        StringBuilder description = new StringBuilder();
        for (int i = 0; i < labels.length; i++) {
            description.append(i == 0 ? "" : "; ").append(labels[i]).append(": ")
                    .append(values == null ? "—" : number(values[i]));
        }
        setContentDescription(description.toString());
    }

    private float u(float value) {
        return dp(getContext(), value);
    }

    private void caption(Canvas canvas, String value, float x, float y, int color, int size, Paint.Align align) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(sp(getContext(), size));
        paint.setTextAlign(align);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        canvas.drawText(value, x, y, paint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = u(38), right = getWidth() - u(8), top = u(32), bottom = getHeight() - u(52);
        if (right <= left || bottom <= top) {
            return;
        }
        long maximum = 1;
        if (values != null) {
            for (long value : values) {
                maximum = Math.max(maximum, value);
            }
        }
        int divisions = (int) Math.min(4, maximum);
        double scale = Math.ceil(maximum / (double) divisions) * divisions;
        for (int tick = 0; tick <= divisions; tick++) {
            float y = bottom - (bottom - top) * tick / divisions;
            paint.setShader(null);
            paint.setColor(LINE);
            paint.setStrokeWidth(u(1));
            canvas.drawLine(left, y, right, y, paint);
            caption(canvas, values == null ? "—" : compact(Math.round(scale * tick / divisions)), left - u(6), y + u(3),
                    MUTED, 9, Paint.Align.RIGHT);
        }
        if (labels.length == 0) {
            caption(canvas,
                    UiText.text(getContext(), values == null ? "Chưa có số liệu" : "Không có lỗi trong khoảng đã chọn"),
                    (left + right) / 2, (top + bottom) / 2, MUTED, 12, Paint.Align.CENTER);
            return;
        }
        float step = (right - left) / labels.length, width = Math.min(u(35), step * .58f);
        for (int i = 0; i < labels.length; i++) {
            long value = values == null ? 0 : values[i];
            float center = left + step * (i + .5f), y = bottom - (float) (value / scale) * (bottom - top);
            int color = colors == null ? BRAND : colors[i % colors.length];
            if (values != null && value > 0) {
                paint.setShader(new LinearGradient(0, y, 0, bottom, lighten(color), color, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(center - width / 2, y, center + width / 2, bottom, u(6), u(6), paint);
                paint.setShader(null);
            }
            caption(canvas, values == null ? "—" : compact(value), center, y - u(9), values == null ? MUTED : color, 10,
                    Paint.Align.CENTER);
            String[] lines = lines(labels[i]);
            for (int line = 0; line < Math.min(2, lines.length); line++) {
                paint.setTextSize(sp(getContext(), 9));
                String label = TextUtils.ellipsize(lines[line], paint, Math.max(u(8), step - u(6)),
                        TextUtils.TruncateAt.END).toString();
                caption(canvas, label, center, bottom + u(19 + line * 14), MUTED, 9, Paint.Align.CENTER);
            }
        }
    }

    private String[] lines(String label) {
        int split = label.lastIndexOf(' ');
        if (split > 0) {
            String first = label.substring(0, split), last = label.substring(split + 1);
            return label.matches("[0-9/]+ [0-9:]+") ? new String[]{last, first} : new String[]{first, last};
        }
        return new String[]{label};
    }

    private static int lighten(int color) {
        return Color.rgb((Color.red(color) * 3 + 255) / 4, (Color.green(color) * 3 + 255) / 4,
                (Color.blue(color) * 3 + 255) / 4);
    }

    private static String number(long value) {
        return java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value);
    }

    private static String compact(long value) {
        return value < 10000 ? number(value) : String.format(Locale.forLanguageTag("vi-VN"), "%.1f%s",
                value / (value >= 1000000 ? 1000000.0 : 1000.0), value >= 1000000 ? "M" : "k");
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (values == null || labels.length == 0) {
            return super.onTouchEvent(event);
        }
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            if (Math.abs(event.getX() - downX) < u(8) && Math.abs(event.getY() - downY) < u(8)) {
                float step = (getWidth() - u(46)) / labels.length;
                int index = (int) Math.floor((event.getX() - u(38)) / step);
                if (index >= 0 && index < labels.length) {
                    tapped = index;
                    performClick();
                }
            }
            return true;
        }
        return event.getActionMasked() != MotionEvent.ACTION_CANCEL;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (selected != null && tapped >= 0 && tapped < labels.length) {
            selected.accept(tapped);
        }
        return true;
    }
}
