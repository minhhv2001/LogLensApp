package vn.loglens.app.ui;

import android.content.Context;
import android.graphics.*;
import android.view.View;

import java.util.List;
import java.util.Locale;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.monitor.StatisticsData;

final class StatisticsCharts {
    private StatisticsCharts() {
    }

    static final int[] COLORS = {BRAND, 0xFF20A39E, 0xFFF0AB4E, 0xFFE57183, 0xFF458EDB, 0xFF9F73CE, 0xFF58B67F, 0xFFCC8958};

    @android.annotation.SuppressLint("ViewConstructor")
    static final class Types extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds = new RectF();
        private final List<StatisticsData.Type> rows;
        private final long total;

        Types(Context context, List<StatisticsData.Type> rows, long total) {
            super(context);
            this.rows = rows;
            this.total = total;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            StringBuilder info = new StringBuilder("Cơ cấu loại exception");
            if (rows != null) {
                for (StatisticsData.Type type : rows) {
                    info.append("; ").append(type.exceptionType).append(": ").append(type.count);
                }
            } else {
                info.append(": chưa có dữ liệu");
            }
            setContentDescription(info.toString());
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density, cx = getWidth() / 2f, cy = getHeight() / 2f;
            float radius = Math.min(cx, cy) - 20 * density;
            bounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(23 * density);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setColor(LINE);
            canvas.drawOval(bounds, paint);
            if (rows != null && total > 0) {
                float start = -90;
                for (int n = 0; n < rows.size(); n++) {
                    float sweep = (float) (360.0 * rows.get(n).count / total);
                    paint.setColor(COLORS[n % COLORS.length]);
                    if (sweep > 0) {
                        canvas.drawArc(bounds, start + Math.min(1, sweep / 4),
                                Math.max(0, sweep - Math.min(2, sweep / 2)), false, paint);
                    }
                    start += sweep;
                }
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            paint.setColor(INK);
            paint.setTextSize(sp(getContext(), 30));
            canvas.drawText(
                    rows == null ? "—" : java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))
                            .format(total), cx, cy + 5 * density, paint);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setTextSize(sp(getContext(), 10));
            paint.setColor(MUTED);
            canvas.drawText(UiText.text(getContext(), "LƯỢT LỖI"), cx, cy + 27 * density, paint);
        }
    }
}
