package vn.loglens.app.ui;

import android.content.Context;
import android.graphics.*;
import android.util.Base64;
import android.view.View;

import java.util.Locale;

import org.json.JSONObject;

import static vn.loglens.app.ui.MonitorUi.*;

/**
 * Small circular account button; the authenticated profile supplies the photo.
 */
final class AccountAvatarView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap bitmap;
    private String imageKey = "";
    private String initials = "DV";

    AccountAvatarView(Context context) {
        super(context);
        setClickable(true);
    }

    void update(JSONObject profile) {
        String name = profile.isNull("name") ? "" : profile.optString("name", "").trim();
        String[] words = name.isEmpty() ? new String[0] : name.split("\\s+");
        initials = words.length == 0 ? "DV" : letter(words[0]) + (words.length > 1 ? letter(words[words.length - 1]) : "");
        setContentDescription("Mở menu tài khoản" + (name.isEmpty() ? "" : ": " + name));
        String encoded = profile.isNull("avatarImage") ? "" : profile.optString("avatarImage", "");
        if (!encoded.equals(imageKey)) {
            imageKey = encoded;
            bitmap = null;
            if (encoded.startsWith("data:image/jpeg;base64,") && encoded.length() < 140000) {
                try {
                    byte[] bytes = Base64.decode(encoded.substring(encoded.indexOf(',') + 1), Base64.NO_WRAP);
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                    if (bounds.outWidth > 0 && bounds.outWidth <= 512 && bounds.outHeight > 0 && bounds.outHeight <= 512) {
                        bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        invalidate();
    }

    private String letter(String word) {
        return new String(Character.toChars(word.codePointAt(0))).toUpperCase(Locale.getDefault());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(getWidth(), getHeight()) / 2f - dp(getContext(), 5);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(isPressed() ? 0xFFDDD9FF : SOFT);
        canvas.drawCircle(cx, cy, r, paint);
        if (bitmap != null) {
            canvas.save();
            Path circle = new Path();
            circle.addCircle(cx, cy, r, Path.Direction.CW);
            canvas.clipPath(circle);
            int side = Math.min(bitmap.getWidth(), bitmap.getHeight());
            Rect source = new Rect((bitmap.getWidth() - side) / 2, (bitmap.getHeight() - side) / 2, (bitmap.getWidth() + side) / 2, (bitmap.getHeight() + side) / 2);
            canvas.drawBitmap(bitmap, source, new RectF(cx - r, cy - r, cx + r, cy + r), paint);
            canvas.restore();
        } else {
            paint.setColor(BRAND);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            paint.setTextSize(dp(getContext(), 14));
            paint.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics font = paint.getFontMetrics();
            canvas.drawText(initials, cx, cy - (font.ascent + font.descent) / 2, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(getContext(), 1));
        paint.setColor(0xFFDAD5FC);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }
}
