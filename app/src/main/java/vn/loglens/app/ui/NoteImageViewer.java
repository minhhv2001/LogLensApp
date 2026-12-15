package vn.loglens.app.ui;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;

import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;

/**
 * Authenticated image bytes are supplied by the caller; the viewer never opens an arbitrary URL.
 */
final class NoteImageViewer {
    static Dialog show(Activity activity, String title, Callable<Bitmap> download, ExecutorService executor,
            BooleanSupplier current) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = column(activity);
        root.setBackgroundColor(0xFF151625);
        LinearLayout toolbar = row(activity);
        toolbar.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 12), dp(activity, 8));
        TextView close = text(activity, "‹", 30, WHITE, true);
        close.setGravity(Gravity.CENTER);
        close.setMinWidth(dp(activity, 48));
        close.setMinHeight(dp(activity, 48));
        close.setContentDescription(activity.getString(R.string.note_images_close));
        feedback(close, 0, 10);
        close.setOnClickListener(v -> dialog.dismiss());
        toolbar.addView(close);
        TextView heading = text(activity, title, 16, WHITE, true);
        heading.setMaxLines(2);
        toolbar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(toolbar);
        FrameLayout stage = new FrameLayout(activity);
        ProgressBar progress = new ProgressBar(activity);
        progress.setIndeterminateTintList(ColorStateList.valueOf(WHITE));
        stage.addView(progress, new FrameLayout.LayoutParams(dp(activity, 28), dp(activity, 28), Gravity.CENTER));
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView hint = text(activity, activity.getString(R.string.note_images_zoom_hint), 12, 0xFFDDD9F8, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 20));
        root.addView(hint);
        dialog.setContentView(root);
        dialog.show();
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        dialog.getWindow().setLayout(-1, -1);
        Handler main = new Handler(Looper.getMainLooper());
        executor.execute(() -> {
            try {
                Bitmap image = download.call();
                main.post(() -> {
                    if (activity.isDestroyed() || !dialog.isShowing() || !current.getAsBoolean()) {
                        return;
                    }
                    stage.removeAllViews();
                    stage.addView(new ZoomView(activity, image), new FrameLayout.LayoutParams(-1, -1));
                });
            } catch (Exception failure) {
                main.post(() -> {
                    if (activity.isDestroyed() || !dialog.isShowing() || !current.getAsBoolean()) {
                        return;
                    }
                    stage.removeAllViews();
                    TextView error = text(activity, activity.getString(R.string.note_images_view_failed), 14, WHITE,
                            false);
                    error.setGravity(Gravity.CENTER);
                    pad(error, 24);
                    stage.addView(error, new FrameLayout.LayoutParams(-1, -1));
                });
            }
        });
        return dialog;
    }

    private static final class ZoomView extends View {
        final Bitmap bitmap;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final ScaleGestureDetector pinch;
        final GestureDetector taps;
        float zoom = 1, fit = 1, x, y, lastX, lastY;

        ZoomView(Context context, Bitmap bitmap) {
            super(context);
            this.bitmap = bitmap;
            setContentDescription(context.getString(R.string.note_images_zoom_hint));
            pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector detector) {
                    scale(zoom * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                    return true;
                }
            });
            taps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDown(MotionEvent event) {
                    return true;
                }

                @Override
                public boolean onDoubleTap(MotionEvent event) {
                    scale(zoom > 1 ? 1 : 3, event.getX(), event.getY());
                    return true;
                }
            });
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            fit = Math.min(w / (float) bitmap.getWidth(), h / (float) bitmap.getHeight());
            zoom = 1;
            x = (w - bitmap.getWidth() * fit) / 2;
            y = (h - bitmap.getHeight() * fit) / 2;
        }

        void scale(float value, float focusX, float focusY) {
            float next = Math.max(1, Math.min(6, value)), ratio = next / zoom;
            x = focusX - (focusX - x) * ratio;
            y = focusY - (focusY - y) * ratio;
            zoom = next;
            clamp();
            invalidate();
        }

        void clamp() {
            float w = bitmap.getWidth() * fit * zoom, h = bitmap.getHeight() * fit * zoom;
            x = w <= getWidth() ? (getWidth() - w) / 2 : Math.max(getWidth() - w, Math.min(0, x));
            y = h <= getHeight() ? (getHeight() - h) / 2 : Math.max(getHeight() - h, Math.min(0, y));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.save();
            canvas.translate(x, y);
            canvas.scale(fit * zoom, fit * zoom);
            canvas.drawBitmap(bitmap, 0, 0, paint);
            canvas.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            pinch.onTouchEvent(event);
            taps.onTouchEvent(event);
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE && !pinch.isInProgress() &&
                    event.getPointerCount() == 1 && zoom > 1) {
                x += event.getX() - lastX;
                y += event.getY() - lastY;
                clamp();
                invalidate();
            }
            lastX = event.getX();
            lastY = event.getY();
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                performClick();
            }
            return true;
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }
}
