package vn.loglens.app.ui;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.view.animation.LinearInterpolator;
import android.widget.TextView;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;

/**
 * Actual request feedback for regular and dialog buttons; animation stops on detach.
 */
final class UiBusy {
    private UiBusy() {
    }

    static void show(TextView button, String label) {
        if (button.getTag(R.id.ui_busy_state) instanceof State) {
            return;
        }
        State state = new State(button);
        button.setTag(R.id.ui_busy_state, state);
        button.addOnAttachStateChangeListener(state);
        button.setText(UiText.text(button.getContext(), label));
        button.setEnabled(false);
        button.setTextColor(state.color);
        button.setCompoundDrawablePadding(dp(button.getContext(), 8));
        button.setCompoundDrawablesRelative(state.spinner, null, null, null);
        state.spinner.start();
    }

    static void hide(TextView button) {
        Object state = button.getTag(R.id.ui_busy_state);
        if (state instanceof State) {
            ((State) state).clear();
        }
    }

    private static final class State implements View.OnAttachStateChangeListener {
        final TextView button;
        final CharSequence label;
        final boolean enabled;
        final int padding, color;
        final android.content.res.ColorStateList colors;
        final Drawable[] icons;
        final Spinner spinner;

        State(TextView button) {
            this.button = button;
            label = button.getText();
            enabled = button.isEnabled();
            padding = button.getCompoundDrawablePadding();
            colors = button.getTextColors();
            color = button.getCurrentTextColor();
            icons = button.getCompoundDrawablesRelative();
            spinner = new Spinner(dp(button.getContext(), 18), color);
        }

        void clear() {
            spinner.stop();
            button.setTag(R.id.ui_busy_state, null);
            button.removeOnAttachStateChangeListener(this);
            button.setCompoundDrawablesRelative(icons[0], icons[1], icons[2], icons[3]);
            button.setCompoundDrawablePadding(padding);
            button.setText(label);
            button.setTextColor(colors);
            button.setEnabled(enabled);
        }

        @Override
        public void onViewAttachedToWindow(View view) {
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            clear();
        }
    }

    private static final class Spinner extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ValueAnimator animation;
        private float angle;

        Spinner(int size, int color) {
            setBounds(0, 0, size, size);
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2, size * .11f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            animation = ValueAnimator.ofFloat(0, 360);
            animation.setDuration(800);
            animation.setRepeatCount(ValueAnimator.INFINITE);
            animation.setInterpolator(new LinearInterpolator());
            animation.addUpdateListener(value -> {
                angle = (float) value.getAnimatedValue();
                invalidateSelf();
            });
        }

        void start() {
            animation.start();
        }

        void stop() {
            animation.cancel();
            animation.removeAllUpdateListeners();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float inset = paint.getStrokeWidth() / 2 + 1;
            canvas.drawArc(
                    new RectF(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset),
                    angle - 90, 270, false, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
