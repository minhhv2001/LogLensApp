package vn.loglens.app.ui;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.AppPreferences;
import vn.loglens.app.R;
import vn.loglens.app.monitor.*;

/**
 * Local app preferences. Notification delivery/history and account authentication stay separate.
 */
public final class SettingsActivity extends PreferenceActivity {
    private static final int PERMISSION = 73;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        if (!ServerConfig.hasSession(this)) {
            finish();
            return;
        }
        draw();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!ServerConfig.hasSession(this)) {
            finish();
            return;
        }
        if (!refreshAppearance()) {
            draw();
        }
    }

    private void draw() {
        LinearLayout root = column(this);
        root.setBackgroundColor(CANVAS);
        setContentView(root);
        AuthUi.insets(this, root);
        LinearLayout toolbar = row(this);
        toolbar.setPadding(dp(this, 12), dp(this, 6), dp(this, 16), dp(this, 6));
        toolbar.setBackgroundColor(WHITE);
        TextView back = text(this, "‹", 32, BRAND, false);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription(getString(R.string.settings_back));
        back.setFocusable(true);
        back.setOnClickListener(v -> finish());
        toolbar.addView(back, lp(this, 48, 48));
        toolbar.addView(text(this, getString(R.string.settings_title), 20, INK, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(toolbar);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = column(this);
        body.setPadding(dp(this, 18), dp(this, 20), dp(this, 18), dp(this, 28));
        scroll.addView(body);
        LinearLayout hero = card(this);
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF735AE8, 0xFF5658E8, 0xFF4546C7});
        gradient.setCornerRadius(dp(this, 18));
        hero.setBackground(gradient);
        hero.addView(text(this, "LogLens", 23, WHITE, true));
        gap(hero, 7);
        hero.addView(text(this, getString(R.string.settings_caption), 13, 0xFFE4DEFF, false));
        addCard(body, hero);
        LinearLayout notices = card(this);
        notices.addView(label(this, getString(R.string.settings_notifications_section)));
        gap(notices, 12);
        LinearLayout toggle = row(this);
        LinearLayout caption = column(this);
        caption.setPadding(0, 0, dp(this, 12), 0);
        caption.addView(text(this, getString(R.string.settings_notifications), 15, INK, true));
        gap(caption, 5);
        caption.addView(muted(this, getString(R.string.settings_notifications_hint)));
        toggle.addView(caption, new LinearLayout.LayoutParams(0, -2, 1));
        Switch enabled = new Switch(this);
        enabled.setContentDescription(getString(R.string.settings_notifications));
        enabled.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{BRAND, 0xFFB9C1D0}));
        enabled.setChecked(AppPreferences.notifications(this));
        enabled.setOnCheckedChangeListener((view, checked) -> {
            AppPreferences.notifications(this, checked);
            if (!checked) {
                cancelIncidentBanners();
            } else if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, PERMISSION);
            } else if (IncidentNotifications.systemAllowed(this) && PushSupport.available()) {
                PushSupport.enable(this);
            }
            draw();
        });
        toggle.addView(enabled);
        notices.addView(toggle);
        gap(notices, 12);
        boolean system = IncidentNotifications.systemAllowed(this);
        notices.addView(pill(this, getString(!AppPreferences.notifications(
                        this) ? R.string.settings_notifications_off : system ? R.string.settings_notifications_on : R.string.settings_notifications_blocked),
                system ? BRAND : AMBER, system ? SOFT : 0xFFFFF5E7));
        if (!system) {
            gap(notices, 10);
            notices.addView(button(this, getString(R.string.settings_system_notifications), false, () -> startActivity(
                    new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,
                            getPackageName()))));
        }
        gap(notices, 10);
        notices.addView(muted(this, getString(R.string.settings_history_retained)));
        addCard(body, notices);
        LinearLayout display = card(this);
        display.addView(label(this, getString(R.string.settings_display)));
        gap(display, 8);
        action(display, R.drawable.ic_profile_settings, getString(R.string.settings_language), languageName(),
                this::chooseLanguage);
        action(display, R.drawable.ic_auth_user, getString(R.string.settings_font), fontName(), this::chooseFont);
        gap(display, 10);
        LinearLayout preview = column(this);
        pad(preview, 14);
        round(preview, SOFT, 12, false);
        preview.addView(label(this, getString(R.string.settings_preview)));
        gap(preview, 6);
        preview.addView(text(this, getString(R.string.settings_preview_title), 18, BRAND, true));
        gap(preview, 6);
        preview.addView(text(this, getString(R.string.settings_preview_body), 13, INK, false));
        display.addView(preview);
        addCard(body, display);
        LinearLayout connection = card(this);
        connection.addView(label(this, getString(R.string.settings_connection_section)));
        gap(connection, 8);
        action(connection, R.drawable.ic_profile_settings, getString(R.string.settings_connection),
                getString(R.string.settings_connection_hint), this::connectionSettings);
        addCard(body, connection);
        body.addView(muted(this, getString(R.string.settings_local_notice)));
    }

    private void connectionSettings() {
        LinearLayout form = column(this);
        pad(form, 20);
        form.addView(muted(this, getString(R.string.settings_connection_help)));
        gap(form, 14);
        form.addView(label(this, getString(R.string.settings_server_address)));
        gap(form, 6);
        EditText url = input(this, "http://192.168.100.201:1702", ServerConfig.address(this), false);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        form.addView(url);
        gap(form, 8);
        form.addView(button(this, getString(R.string.settings_use_local), false,
                () -> url.setText(R.string.local_backend_url)));
        gap(form, 18);
        form.addView(label(this, "CHU KỲ ĐỒNG BỘ (GIÂY)"));
        gap(form, 6);
        EditText interval = input(this, "Chu kỳ polling (5–300 giây)", String.valueOf(ServerConfig.pollSeconds(this)),
                false);
        interval.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        form.addView(interval);
        gap(form, 12);
        form.addView(muted(this, getString(R.string.settings_connection_relogin)));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new UiDialog(this).setTitle(R.string.settings_connection).setView(scroll)
                .setNegativeButton("Hủy", null).setPositiveButton("Lưu", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (!dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled()) {
                return;
            }
            final String address;
            final int seconds;
            try {
                address = ServerConfig.validateUrl(url.getText().toString());
            } catch (IllegalArgumentException invalid) {
                url.setError(UiText.text(this, invalid.getMessage()));
                return;
            }
            int selected;
            try {
                selected = Integer.parseInt(interval.getText().toString());
            } catch (NumberFormatException invalid) {
                selected = 0;
            }
            if (selected < 5 || selected > 300) {
                interval.setError(UiText.text(this, "Nhập từ 5 đến 300 giây"));
                return;
            }
            seconds = selected;
            final String token = address.equals(ServerConfig.url(this)) ? ServerConfig.key(this) : "";
            UiBusy.show(dialog.getButton(AlertDialog.BUTTON_POSITIVE), getString(R.string.action_processing));
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            dialog.setCancelable(false);
            url.setEnabled(false);
            interval.setEnabled(false);
            new Thread(() -> {
                Exception error = null;
                try {
                    stopService(new Intent(this, ServerSyncService.class));
                    ServerConfig.save(this, address, token);
                    ServerConfig.prefs(this).edit().putInt("pollSeconds", seconds).putBoolean("serverInbox", true)
                            .putBoolean("serverProjects", true).putBoolean("running", false).putString("error", "")
                            .putLong("lastSync", 0).apply();
                } catch (RuntimeException failed) {
                    error = failed;
                }
                final Exception failure = error;
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || !dialog.isShowing()) {
                        return;
                    }
                    UiBusy.hide(dialog.getButton(AlertDialog.BUTTON_POSITIVE));
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                    dialog.setCancelable(true);
                    url.setEnabled(true);
                    interval.setEnabled(true);
                    if (failure != null) {
                        UiToast.makeText(this, R.string.settings_connection_failed, Toast.LENGTH_LONG).show();
                        return;
                    }
                    dialog.dismiss();
                    UiToast.makeText(this, R.string.settings_connection_saved, Toast.LENGTH_SHORT).show();
                    if (!ServerConfig.hasSession(this)) {
                        startActivity(new Intent(this, LoginActivity.class).addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                        finish();
                    } else {
                        draw();
                    }
                });
            }, "loglens-save-connection").start();
        });
    }

    private void action(LinearLayout parent, int resource, String title, String subtitle, Runnable click) {
        LinearLayout row = row(this);
        row.setMinimumHeight(dp(this, 70));
        row.setPadding(0, dp(this, 10), 0, dp(this, 10));
        ImageView icon = new ImageView(this);
        icon.setImageResource(resource);
        icon.setColorFilter(BRAND);
        row.addView(icon, lp(this, 24, 24));
        LinearLayout labels = column(this);
        labels.setPadding(dp(this, 12), 0, dp(this, 8), 0);
        labels.addView(text(this, title, 14, INK, true));
        gap(labels, 4);
        labels.addView(muted(this, subtitle));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(text(this, "›", 24, MUTED, false));
        feedback(row, WHITE, 12);
        row.setFocusable(true);
        row.setOnClickListener(v -> click.run());
        parent.addView(row);
    }

    private String languageName() {
        String choice = AppPreferences.language(this);
        return choice.equals("vi") ? "Tiếng Việt" : choice.equals("en") ? "English" : getString(
                R.string.settings_system_default);
    }

    private void chooseLanguage() {
        String[] values = {"system", "vi", "en"};
        String[] labels = {getString(R.string.settings_system_default), "Tiếng Việt", "English"};
        int selected = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(AppPreferences.language(this))) {
                selected = i;
            }
        }
        new UiDialog(this).setTitle(R.string.settings_language)
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    dialog.dismiss();
                    if (!values[index].equals(AppPreferences.language(this))) {
                        AppPreferences.language(this, values[index]);
                        recreate();
                    }
                }).setNegativeButton(R.string.settings_cancel, null).show();
    }

    private String fontName() {
        float size = AppPreferences.font(this);
        return size == 0 ? getString(R.string.settings_system_default) : getResources().getStringArray(
                R.array.settings_font_labels)[fontIndex(size)];
    }

    private int fontIndex(float size) {
        float[] values = {0, .9f, 1f, 1.15f, 1.3f};
        for (int i = 0; i < values.length; i++) {
            if (values[i] == size) {
                return i;
            }
        }
        return 0;
    }

    private void chooseFont() {
        float[] values = {0, .9f, 1f, 1.15f, 1.3f};
        new UiDialog(this).setTitle(R.string.settings_font)
                .setSingleChoiceItems(getResources().getStringArray(R.array.settings_font_labels),
                        fontIndex(AppPreferences.font(this)), (dialog, index) -> {
                            dialog.dismiss();
                            if (values[index] != AppPreferences.font(this)) {
                                AppPreferences.font(this, values[index]);
                                recreate();
                            }
                        }).setNegativeButton(R.string.settings_cancel, null).show();
    }

    private void cancelIncidentBanners() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        for (android.service.notification.StatusBarNotification active : manager.getActiveNotifications()) {
            if (IncidentNotifications.ALERTS.equals(active.getNotification().getChannelId())) {
                manager.cancel(active.getTag(), active.getId());
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == PERMISSION) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED &&
                    AppPreferences.notifications(this) && PushSupport.available()) {
                PushSupport.enable(this);
            }
            draw();
        }
    }
}
