package vn.loglens.app.ui;

import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Locale;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.*;

/**
 * Purple OTP action with real request progress and a persistent per-server/recipient resend deadline.
 */
final class OtpSendButton extends LinearLayout {
    private static final String FILE = "loglens_otp_resend_v1";
    private final String key;
    private final SharedPreferences preferences;
    private final TextView caption;
    private final ProgressBar spinner;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean sending;
    private final Runnable tick = this::render;

    OtpSendButton(Context context, String recipient) {
        super(context);
        key = key(context, recipient);
        preferences = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setMinimumHeight(dp(context, 52));
        setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        setFocusable(true);
        setClickable(true);
        setSaveEnabled(false);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_activated}, shape(BRAND));
        states.addState(new int[]{-android.R.attr.state_enabled}, shape(SOFT));
        states.addState(new int[]{android.R.attr.state_pressed}, shape(0xFF4546C7));
        states.addState(new int[]{android.R.attr.state_hovered}, shape(0xFF6558DF));
        states.addState(new int[]{android.R.attr.state_focused}, shape(0xFF6558DF));
        states.addState(new int[]{}, shape(BRAND));
        setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), states, shape(WHITE)));
        spinner = new ProgressBar(context);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(WHITE));
        spinner.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams progress = new LayoutParams(dp(context, 19), dp(context, 19));
        progress.rightMargin = dp(context, 9);
        addView(spinner, progress);
        caption = text(context, "", 13, WHITE, true);
        caption.setGravity(Gravity.CENTER);
        addView(caption);
        render();
    }

    private GradientDrawable shape(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(getContext(), 13));
        return background;
    }

    boolean canSend() {
        return !sending && preferences.getLong(key, 0) <= System.currentTimeMillis();
    }

    void start() {
        sending = true;
        render();
    }

    /**
     * May run on the request thread, before an Activity callback, so a completed send survives rotation.
     */
    void sent() {
        hold(preferences, key, 60);
    }

    static void rememberSent(Context context, String recipient) {
        hold(context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE), key(context, recipient),
                60);
    }

    void finish(Exception failure) {
        sending = false;
        if (failure instanceof ServerClient.ApiException) {
            ServerClient.ApiException response = (ServerClient.ApiException) failure;
            if (response.status == 429) {
                hold(preferences, key, response.retrySeconds > 0 ? response.retrySeconds : 60);
            } else if ("EMAIL_SEND_FAILED".equals(response.errorCode)) {
                hold(preferences, key, 60);
            }
        }
        render();
    }

    private static void hold(SharedPreferences preferences, String key, int seconds) {
        long deadline = System.currentTimeMillis() + Math.max(1, Math.min(3600, seconds)) * 1000L;
        preferences.edit().putLong(key, Math.max(preferences.getLong(key, 0), deadline)).apply();
    }

    private void render() {
        handler.removeCallbacks(tick);
        long remaining = Math.max(0, (preferences.getLong(key, 0) - System.currentTimeMillis() + 999) / 1000);
        setActivated(sending);
        setEnabled(!sending && remaining == 0);
        setClickable(!sending && remaining == 0);
        caption.setEnabled(!sending && remaining == 0);
        spinner.setVisibility(sending ? VISIBLE : GONE);
        String label = sending ? getContext().getString(R.string.otp_sending) :
                remaining > 0 ? getContext().getString(R.string.otp_resend_countdown,
                        String.format(Locale.ROOT, "%02d:%02d", remaining / 60,
                                remaining % 60)) : getContext().getString(
                        preferences.contains(key) ? R.string.otp_resend : R.string.otp_send);
        caption.setText(label);
        caption.setTextColor(remaining > 0 && !sending ? BRAND : WHITE);
        setContentDescription(label);
        if (!sending && remaining > 0 && isAttachedToWindow()) {
            handler.postDelayed(tick, 1000);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        render();
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private static String key(Context context, String recipient) {
        String value =
                ServerConfig.url(context) + "\n" + (recipient == null ? "" : recipient.trim().toLowerCase(Locale.ROOT));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder("resend:");
            for (byte item : digest) {
                key.append(String.format(Locale.ROOT, "%02x", item & 255));
            }
            return key.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
