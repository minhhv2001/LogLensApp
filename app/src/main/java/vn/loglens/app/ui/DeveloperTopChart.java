package vn.loglens.app.ui;

import android.content.Context;
import android.graphics.*;
import android.text.TextUtils;
import android.util.Base64;
import android.view.*;

import java.util.*;
import java.util.function.Consumer;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.monitor.DeveloperTopData.Entry;

/**
 * Horizontally scrollable columns with real author avatars above each column.
 */
@android.annotation.SuppressLint("ViewConstructor")
final class DeveloperTopChart extends View {
    private final List<Entry> rows;
    private final Map<String, Bitmap> photos;
    private final Consumer<Entry> selected;
    private final android.text.TextPaint paint = new android.text.TextPaint(
            Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private float downX;
    private float downY;
    private int tapped = -1;

    DeveloperTopChart(Context context, List<Entry> rows, Map<String, Bitmap> photos, Consumer<Entry> selected) {
        super(context);
        this.rows = rows;
        this.photos = photos;
        this.selected = selected;
        setClickable(true);
        setFocusable(true);
        StringBuilder description = new StringBuilder("Biểu đồ xếp hạng tác giả lỗi");
        for (Entry row : rows) {
            description.append("; ").append(row.name).append(": ").append(row.incidents).append(" sự cố, ")
                    .append(row.occurrences).append(" lượt lỗi");
        }
        setContentDescription(description.toString());
    }

    private float u(float value) {
        return dp(getContext(), value);
    }

    private void text(Canvas canvas, String value, float x, float y, int color, int size, Paint.Align align) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(sp(getContext(), size));
        paint.setTextAlign(align);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        canvas.drawText(UiText.text(getContext(), value), x, y, paint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = u(40), right = getWidth() - u(8), bottom = getHeight() - u(49), top = u(80);
        if (right <= left || bottom <= top) {
            return;
        }
        long max = 1;
        for (Entry row : rows) {
            max = Math.max(max, row.value);
        }
        int divisions = (int) Math.min(4, max);
        double scale = Math.ceil(max / (double) divisions) * divisions;
        for (int tick = 0; tick <= divisions; tick++) {
            float y = bottom - (bottom - top) * tick / divisions;
            paint.setColor(LINE);
            paint.setShader(null);
            paint.setStrokeWidth(u(1));
            canvas.drawLine(left, y, right, y, paint);
            text(canvas, compact(Math.round(scale * tick / divisions)), left - u(6), y + u(3), MUTED, 9,
                    Paint.Align.RIGHT);
        }
        float step = (right - left) / Math.max(1, rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Entry row = rows.get(i);
            float x = left + step * (i + .5f), y =
                    bottom - (float) (row.value / scale) * (bottom - top), width = Math.min(u(38), step * .5f);
            if (row.value > 0) {
                paint.setShader(new LinearGradient(0, y, 0, bottom, row.rank == 1 ? 0xFF8F73F2 : 0xFF8989EF, BRAND,
                        Shader.TileMode.CLAMP));
                canvas.drawRoundRect(x - width / 2, y, x + width / 2, bottom, u(9), u(9), paint);
                paint.setShader(null);
            }
            drawAvatar(canvas, paint, photos.get(row.id), row.name, x, y - u(22), u(15),
                    row.rank == 1 ? 0xFFE6B34D : WHITE);
            text(canvas, compact(row.value), x, y - u(44), row.value > 0 ? BRAND : MUTED, 11, Paint.Align.CENTER);
            paint.setTextSize(sp(getContext(), 11));
            String name = TextUtils.ellipsize(lastName(row.name), paint, step - u(8), TextUtils.TruncateAt.END)
                    .toString();
            text(canvas, name, x, bottom + u(21), INK, 11, Paint.Align.CENTER);
            text(canvas, row.rank == 0 ? "Chưa có lỗi" : "#" + row.rank, x, bottom + u(38),
                    row.rank == 1 ? AMBER : MUTED, 9, Paint.Align.CENTER);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            if (Math.abs(event.getX() - downX) < u(8) && Math.abs(event.getY() - downY) < u(8)) {
                float step = (getWidth() - u(48)) / Math.max(1, rows.size());
                int index = (int) Math.floor((event.getX() - u(40)) / step);
                if (index >= 0 && index < rows.size()) {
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
        if (tapped >= 0 && tapped < rows.size()) {
            selected.accept(rows.get(tapped));
        }
        return true;
    }

    static Bitmap decode(String encoded) {
        if (!encoded.startsWith("data:image/jpeg;base64,") || encoded.length() > 140000) {
            return null;
        }
        try {
            byte[] bytes = Base64.decode(encoded.substring(encoded.indexOf(',') + 1), Base64.NO_WRAP);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (options.outWidth < 1 || options.outHeight < 1 || options.outWidth > 512 || options.outHeight > 512) {
                return null;
            }
            options.inJustDecodeBounds = false;
            options.inSampleSize = 4;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static String lastName(String name) {
        String[] words = name.trim().split("\\s+");
        return words.length == 0 ? "Dev" : words[words.length - 1];
    }

    private static String initials(String name) {
        String[] words = name.trim().split("\\s+");
        if (words.length == 0 || words[0].isEmpty()) {
            return "DV";
        }
        String result = new String(Character.toChars(words[0].codePointAt(0)));
        if (words.length > 1) {
            result += new String(Character.toChars(words[words.length - 1].codePointAt(0)));
        }
        return result.toUpperCase(Locale.getDefault());
    }

    private static String compact(long value) {
        if (value < 10000) {
            return java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value);
        }
        return String.format(Locale.forLanguageTag("vi-VN"), "%.1f%s", value / (value >= 1000000 ? 1000000.0 : 1000.0),
                value >= 1000000 ? "tr" : "k");
    }

    private static void drawAvatar(Canvas canvas, Paint paint, Bitmap bitmap, String name, float x, float y,
            float radius, int border) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(SOFT);
        canvas.drawCircle(x, y, radius, paint);
        if (bitmap != null) {
            canvas.save();
            Path clip = new Path();
            clip.addCircle(x, y, radius, Path.Direction.CW);
            canvas.clipPath(clip);
            int side = Math.min(bitmap.getWidth(), bitmap.getHeight());
            Rect source = new Rect((bitmap.getWidth() - side) / 2, (bitmap.getHeight() - side) / 2,
                    (bitmap.getWidth() + side) / 2, (bitmap.getHeight() + side) / 2);
            canvas.drawBitmap(bitmap, source, new RectF(x - radius, y - radius, x + radius, y + radius), paint);
            canvas.restore();
        } else {
            paint.setColor(BRAND);
            paint.setTextSize(radius * .72f);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            Paint.FontMetrics font = paint.getFontMetrics();
            canvas.drawText(initials(name), x, y - (font.ascent + font.descent) / 2, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(border);
        canvas.drawCircle(x, y, radius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    static final class Avatar extends View {
        private final Entry row;
        private final Bitmap bitmap;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        Avatar(Context context, Entry row, Bitmap bitmap) {
            super(context);
            this.row = row;
            this.bitmap = bitmap;
            setContentDescription("Ảnh đại diện " + row.name);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            drawAvatar(canvas, paint, bitmap, row.name, getWidth() / 2f, getHeight() / 2f,
                    Math.min(getWidth(), getHeight()) / 2f - dp(getContext(), 2), row.rank == 1 ? 0xFFE6B34D : WHITE);
        }
    }
}
