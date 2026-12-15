package vn.loglens.app.ui;

import android.content.Context;
import android.graphics.*;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;
import java.util.Locale;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.monitor.DashboardData;

/**
 * Native charts for backend aggregates. Null data draws an explicit unavailable state.
 */
@android.annotation.SuppressLint("ViewConstructor")
// These charts are created with typed data, never inflated from XML.
final class DashboardCharts {
    static final int[] LEVEL_COLORS = {RED, 0xFFF3A23B, BRAND, GREEN, 0xFFAAB6CA};

    private DashboardCharts() {
    }

    private static String number(long n) {
        return java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(n);
    }

    private abstract static class Chart extends View {
        final android.text.TextPaint paint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        final float density;
        final Typeface face = Typeface.create("sans-serif", Typeface.NORMAL);

        Chart(Context c) {
            super(c);
            density = c.getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        float u(float value) {
            return value * density;
        }

        void caption(Canvas c, String value, float x, float y, int color, int size, Paint.Align align) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setTypeface(face);
            paint.setTextSize(sp(getContext(), size));
            paint.setTextAlign(align);
            c.drawText(UiText.text(getContext(), value), x, y, paint);
        }

        void empty(Canvas c, String value) {
            caption(c, value, getWidth() / 2f, getHeight() / 2f, MUTED, 12, Paint.Align.CENTER);
        }
    }

    static final class Trend extends Chart {
        private final List<DashboardData.Bucket> rows;
        private int selected = -1;
        private final Path stroke = new Path(), area = new Path();
        private Shader fill;

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            fill = new LinearGradient(0, u(36), 0, Math.max(u(37), h - u(32)), 0x405658E8, 0x035658E8,
                    Shader.TileMode.CLAMP);
        }

        Trend(Context c, List<DashboardData.Bucket> rows) {
            super(c);
            this.rows = rows;
            setClickable(rows != null && !rows.isEmpty());
            setFocusable(isClickable());
            StringBuilder description = new StringBuilder("Xu hướng lỗi");
            if (rows != null) {
                for (DashboardData.Bucket b : rows) {
                    description.append("; ").append(b.label).append(": ").append(number(b.count));
                }
            } else {
                description.append(": chưa có dữ liệu từ server");
            }
            setContentDescription(description.toString());
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float left = u(40), right = getWidth() - u(14), top = u(36), bottom = getHeight() - u(32);
            if (right <= left || bottom <= top) {
                return;
            }
            long maximum = 1;
            if (rows != null) {
                for (DashboardData.Bucket b : rows) {
                    maximum = Math.max(maximum, b.count);
                }
            }
            // Integer ticks preserve accurate axes for small and large counts.
            int divisions = rows == null ? 4 : (int) Math.min(4, maximum);
            double scale = Math.ceil(maximum / (double) divisions) * divisions;
            for (int tick = 0; tick <= divisions; tick++) {
                float y = bottom - (bottom - top) * tick / divisions;
                paint.setShader(null);
                paint.setColor(LINE);
                paint.setStrokeWidth(u(1));
                c.drawLine(left, y, right, y, paint);
                caption(c, rows == null ? "—" : number((long) Math.ceil(scale * tick / divisions)), left - u(9),
                        y + u(4), MUTED, 10, Paint.Align.RIGHT);
            }
            if (rows == null || rows.isEmpty()) {
                empty(c, rows == null ? "Chưa có dữ liệu từ server" : "Không có lỗi trong khoảng đã chọn");
                return;
            }
            stroke.reset();
            area.reset();
            for (int n = 0; n < rows.size(); n++) {
                float x = x(n, left, right), y = bottom - (float) (rows.get(n).count / scale) * (bottom - top);
                if (n == 0) {
                    stroke.moveTo(x, y);
                    area.moveTo(x, bottom);
                    area.lineTo(x, y);
                } else {
                    stroke.lineTo(x, y);
                    area.lineTo(x, y);
                }
            }
            area.lineTo(x(rows.size() - 1, left, right), bottom);
            area.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(fill);
            c.drawPath(area, paint);
            paint.setShader(null);
            paint.setColor(BRAND);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(u(2.5f));
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            c.drawPath(stroke, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int n = 0; n < rows.size(); n++) {
                float x = x(n, left, right), y = bottom - (float) (rows.get(n).count / scale) * (bottom - top);
                if (rows.size() <= 16 || n == selected) {
                    paint.setColor(WHITE);
                    c.drawCircle(x, y, u(4), paint);
                    paint.setColor(BRAND);
                    c.drawCircle(x, y, u(2.5f), paint);
                }
            }
            int labels = Math.min(4, rows.size());
            for (int n = 0; n < labels; n++) {
                int index = labels == 1 ? 0 : Math.round(n * (rows.size() - 1f) / (labels - 1));
                String label = rows.get(index).label;
                paint.setTextSize(sp(getContext(), 10));
                label = TextUtils.ellipsize(label, paint, (right - left) / Math.max(1, labels - 1) - u(4),
                        TextUtils.TruncateAt.END).toString();
                caption(c, label, x(index, left, right), bottom + u(23), MUTED, 10, labels == 1 ? Paint.Align.CENTER :
                        n == 0 ? Paint.Align.LEFT : n == labels - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            }
            if (selected >= 0) {
                float x = x(selected, left, right), y =
                        bottom - (float) (rows.get(selected).count / scale) * (bottom - top);
                paint.setColor(0x555658E8);
                paint.setStrokeWidth(u(1));
                c.drawLine(x, top, x, bottom, paint);
                paint.setColor(BRAND);
                c.drawCircle(x, y, u(5), paint);
                caption(c, rows.get(selected).label + " · " + number(rows.get(selected).count) + " lỗi", left,
                        top - u(14), BRAND, 12, Paint.Align.LEFT);
            } else {
                caption(c, "SỐ LỖI", left, top - u(14), MUTED, 10, Paint.Align.LEFT);
            }
        }

        private float x(int n, float left, float right) {
            return rows.size() == 1 ? (left + right) / 2 : left + (right - left) * n / (rows.size() - 1);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (rows == null || rows.isEmpty()) {
                return false;
            }
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_UP) {
                float fraction = (event.getX() - u(40)) / Math.max(1, getWidth() - u(54));
                selected = Math.max(0, Math.min(rows.size() - 1, Math.round(fraction * (rows.size() - 1))));
                invalidate();
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    performClick();
                    announceForAccessibility(
                            rows.get(selected).label + ", " + number(rows.get(selected).count) + " lỗi");
                }
                return true;
            }
            return event.getAction() == MotionEvent.ACTION_MOVE;
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    static final class Donut extends Chart {
        private final long[] values;
        private final long total;
        private final RectF bounds = new RectF();

        Donut(Context c, long[] values, long total) {
            super(c);
            this.values = values;
            this.total = total;
            setContentDescription(values == null ? "Cơ cấu mức độ: chưa có dữ liệu" :
                    "Cơ cấu mức độ, tổng " + number(total) + " lỗi; xem số liệu trong chú giải bên dưới");
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - u(17), width = u(19);
            if (r <= 0) {
                return;
            }
            bounds.set(cx - r, cy - r, cx + r, cy + r);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setColor(LINE);
            c.drawOval(bounds, paint);
            float angle = -90;
            if (values != null && total > 0) {
                for (int n = 0; n < values.length; n++) {
                    float sweep = (float) (360.0 * values[n] / total);
                    if (sweep > 0) {
                        paint.setColor(LEVEL_COLORS[n]);
                        c.drawArc(bounds, angle + Math.min(1, sweep / 4), Math.max(0, sweep - Math.min(2, sweep / 2)),
                                false, paint);
                    }
                    angle += sweep;
                }
            }
            caption(c, values == null ? "—" : number(total), cx, cy + u(5), INK, 30, Paint.Align.CENTER);
            caption(c, "TỔNG LỖI", cx, cy + u(26), MUTED, 10, Paint.Align.CENTER);
        }
    }

    static final class Status extends Chart {
        private final long[] values;
        private final long total;
        private final RectF bounds = new RectF();
        private final Path clip = new Path();
        private final int[] colors = {RED, AMBER, GREEN};

        Status(Context c, long[] values, long total) {
            super(c);
            this.values = values;
            this.total = total;
            setContentDescription(values == null ? "Tiến độ xử lý: chưa có dữ liệu" :
                    "Tiến độ xử lý: " + number(values[0]) + " chưa xử lý, " + number(values[1]) + " đang xử lý, " +
                            number(values[2]) + " đã xử lý");
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            bounds.set(0, u(4), getWidth(), getHeight() - u(4));
            paint.setColor(LINE);
            paint.setStyle(Paint.Style.FILL);
            c.drawRoundRect(bounds, u(6), u(6), paint);
            if (values == null || total == 0) {
                return;
            }
            int save = c.save();
            clip.reset();
            clip.addRoundRect(bounds, u(6), u(6), Path.Direction.CW);
            c.clipPath(clip);
            float left = 0;
            for (int n = 0; n < values.length; n++) {
                float right = left + (float) (getWidth() * (double) values[n] / total);
                paint.setColor(colors[n]);
                c.drawRect(left, bounds.top, right, bounds.bottom, paint);
                left = right;
            }
            c.restoreToCount(save);
        }
    }

    static final class Projects extends Chart {
        private final List<DashboardData.Bucket> rows;
        private Shader fill;

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            fill = new LinearGradient(Math.min(u(108), w * .3f), 0, Math.max(u(109), w - u(40)), 0, 0xFF9697FF, BRAND,
                    Shader.TileMode.CLAMP);
        }

        Projects(Context c, List<DashboardData.Bucket> rows) {
            super(c);
            this.rows = rows;
            StringBuilder description = new StringBuilder("Lỗi theo dự án");
            if (rows != null) {
                for (DashboardData.Bucket b : rows) {
                    description.append("; ").append(b.label).append(": ").append(number(b.count));
                }
            } else {
                description.append(": chưa có dữ liệu");
            }
            setContentDescription(description.toString());
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (rows == null || rows.isEmpty()) {
                empty(c, rows == null ? "Chưa có dữ liệu từ server" : "Không có lỗi theo dự án");
                return;
            }
            long maximum = 1;
            for (DashboardData.Bucket b : rows) {
                maximum = Math.max(maximum, b.count);
            }
            float labelWidth = Math.min(u(108), getWidth() * .3f), right = getWidth() - u(40), top = u(4), step = u(
                    43), height = u(12);
            for (int n = 0; n < rows.size(); n++) {
                DashboardData.Bucket b = rows.get(n);
                float y = top + step * n;
                paint.setTextSize(sp(getContext(), 11));
                String name = TextUtils.ellipsize(b.label, paint, labelWidth - u(10), TextUtils.TruncateAt.END)
                        .toString();
                caption(c, name, 0, y + height, MUTED, 11, Paint.Align.LEFT);
                paint.setColor(CANVAS);
                c.drawRoundRect(labelWidth, y, right, y + height, u(4), u(4), paint);
                if (b.count > 0) {
                    paint.setShader(fill);
                    c.drawRoundRect(labelWidth, y,
                            labelWidth + (float) ((right - labelWidth) * (double) b.count / maximum), y + height, u(4),
                            u(4), paint);
                    paint.setShader(null);
                }
                caption(c, number(b.count), getWidth(), y + height, INK, 12, Paint.Align.RIGHT);
            }
        }
    }
}
