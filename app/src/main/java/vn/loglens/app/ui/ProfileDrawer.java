package vn.loglens.app.ui;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.drawerlayout.widget.DrawerLayout;

import java.util.Locale;

import org.json.JSONObject;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.ServerConfig;

/**
 * Side menu reuses the current signed-in profile; opening it does not call an API.
 */
final class ProfileDrawer {
    interface Actions {
        int selectedTab();

        void tab(int tab);

        void password();

        void settings();

        void logout();
    }

    private final Activity activity;
    private final DrawerLayout host;
    private final LinearLayout content;
    private final Actions actions;
    private String imageKey = "";
    private Bitmap image;

    ProfileDrawer(Activity activity, DrawerLayout host, Actions actions) {
        this.activity = activity;
        this.host = host;
        this.actions = actions;
        content = activity.findViewById(R.id.drawer_content);
        ScrollView panel = activity.findViewById(R.id.drawer_scroll);
        DrawerLayout.LayoutParams params = (DrawerLayout.LayoutParams) panel.getLayoutParams();
        params.width = Math.min(dp(activity, 340),
                Math.round(activity.getResources().getDisplayMetrics().widthPixels * .86f));
        panel.setLayoutParams(params);
        host.setScrimColor(0x66131A35);
        host.setDrawerElevation(dp(activity, 14));
        host.setDrawerTitle(Gravity.START, "Menu cá nhân");
        panel.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, 0, safe.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), 0,
                        insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        panel.requestApplyInsets();
        host.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(View drawerView) {
                refresh();
            }
        });
        refresh();
    }

    void open() {
        if (!ServerConfig.hasSession(activity)) {
            return;
        }
        refresh();
        host.openDrawer(Gravity.START);
    }

    boolean closeIfOpen() {
        if (!host.isDrawerVisible(Gravity.START)) {
            return false;
        }
        host.closeDrawer(Gravity.START);
        return true;
    }

    void hideForLogin() {
        host.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        host.setVisibility(View.INVISIBLE);
    }

    void refreshIfOpen() {
        if (host.isDrawerVisible(Gravity.START)) {
            refresh();
        }
    }

    private void select(Runnable action) {
        host.closeDrawer(Gravity.START);
        action.run();
    }

    private void refresh() {
        content.removeAllViews();
        JSONObject profile = ServerConfig.profile(activity);
        header(profile);
        LinearLayout items = column(activity);
        items.setPadding(dp(activity, 12), dp(activity, 14), dp(activity, 12), dp(activity, 18));
        item(items, R.drawable.ic_dashboard, "Tổng quan", 0, 0, () -> actions.tab(0));
        item(items, R.drawable.ic_incident, "Danh sách sự cố", 1, 0, () -> actions.tab(1));
        item(items, R.drawable.ic_chart, "Thống kê", 4, 0, () -> actions.tab(4));
        item(items, R.drawable.ic_top, "Top Dev", 6, 0, () -> actions.tab(6));
        item(items, R.drawable.ic_bell, "Thông báo", 3, ServerConfig.unreadNotifications(activity),
                () -> actions.tab(3));
        item(items, R.drawable.ic_auth_user, "Hồ sơ cá nhân", 5, 0, () -> actions.tab(5));
        gap(items, 12);
        View line = new View(activity);
        line.setBackgroundColor(LINE);
        items.addView(line, lp(activity, -1, 1));
        gap(items, 18);
        TextView section = label(activity, "QUẢN LÝ TÀI KHOẢN");
        section.setPadding(dp(activity, 14), 0, 0, dp(activity, 8));
        items.addView(section);
        item(items, R.drawable.ic_auth_lock, "Đổi mật khẩu", -1, 0, actions::password);
        item(items, R.drawable.ic_profile_settings, "Cài đặt", -1, 0, actions::settings);
        item(items, R.drawable.ic_drawer_logout, "Đăng xuất", -2, 0, actions::logout);
        gap(items, 16);
        TextView footer = text(activity, "PTDV · GIÁM SÁT EXCEPTION", 10, MUTED, true);
        footer.setGravity(Gravity.CENTER);
        items.addView(footer);
        content.addView(items);
    }

    private void header(JSONObject profile) {
        LinearLayout header = column(activity);
        header.setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 16), dp(activity, 24));
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF735AE8, 0xFF5658E8, 0xFF4546C7});
        background.setCornerRadii(new float[]{0, 0, 0, 0, dp(activity, 22), dp(activity, 22), 0, 0});
        header.setBackground(background);
        LinearLayout top = row(activity);
        TextView brand = text(activity, "PHÂN TÍCH LỖI", 12, 0xFFE7E3FF, true);
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView close = new ImageView(activity);
        close.setImageResource(R.drawable.ic_drawer_close);
        close.setColorFilter(WHITE);
        close.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12));
        close.setContentDescription("Đóng menu");
        close.setFocusable(true);
        close.setOnClickListener(v -> host.closeDrawer(Gravity.START));
        top.addView(close, lp(activity, 44, 44));
        header.addView(top);
        gap(header, 12);
        LinearLayout identity = row(activity);
        String name = value(profile, "name");
        Bitmap avatar = avatar(value(profile, "avatarImage"));
        FrameLayout circle = new FrameLayout(activity);
        round(circle, WHITE, 36, false);
        circle.setClipToOutline(true);
        circle.setPadding(dp(activity, 3), dp(activity, 3), dp(activity, 3), dp(activity, 3));
        if (avatar != null) {
            ImageView photo = new ImageView(activity);
            photo.setImageBitmap(avatar);
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            round(photo, SOFT, 36, false);
            photo.setClipToOutline(true);
            circle.addView(photo, new FrameLayout.LayoutParams(-1, -1));
        } else {
            TextView letters = text(activity, initials(name), 22, BRAND, true);
            letters.setGravity(Gravity.CENTER);
            round(letters, SOFT, 36, false);
            circle.addView(letters, new FrameLayout.LayoutParams(-1, -1));
        }
        identity.addView(circle, lp(activity, 70, 70));
        LinearLayout info = column(activity);
        info.setPadding(dp(activity, 13), 0, 0, 0);
        TextView display = text(activity, name.isEmpty() ? "Tài khoản Dev" : name, 18, WHITE, true);
        display.setMaxLines(2);
        display.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(display);
        gap(info, 5);
        info.addView(text(activity, "ADMIN".equals(value(profile, "role")) ? "Quản trị viên" : "Lập trình viên", 12,
                0xFFE0DCFF, false));
        gap(info, 5);
        TextView email = text(activity, value(profile, "email"), 11, 0xFFDAD6FF, false);
        email.setMaxLines(1);
        email.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(email);
        identity.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(identity);
        identity.setFocusable(true);
        identity.setContentDescription("Xem hồ sơ cá nhân của " + name);
        identity.setOnClickListener(v -> select(() -> actions.tab(5)));
        content.addView(header);
    }

    private void item(LinearLayout parent, int resource, String title, int tab, long badge, Runnable action) {
        boolean selected = tab >= 0 && tab == actions.selectedTab();
        int color = tab == -2 ? RED : selected ? BRAND : INK;
        LinearLayout item = row(activity);
        item.setMinimumHeight(dp(activity, 53));
        item.setPadding(dp(activity, 14), dp(activity, 9), dp(activity, 12), dp(activity, 9));
        feedback(item, selected ? SOFT : WHITE, 13);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(resource);
        icon.setColorFilter(tab == -2 ? RED : selected ? BRAND : MUTED);
        item.addView(icon, lp(activity, 22, 22));
        TextView label = text(activity, title, 14, color, selected);
        label.setPadding(dp(activity, 14), 0, dp(activity, 5), 0);
        item.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        if (badge > 0) {
            item.addView(UnreadBadge.create(activity, badge), lp(activity, -2, -2));
        }
        item.setFocusable(true);
        item.setContentDescription(title + (badge > 0 ? ", " + badge + " thông báo chưa đọc" : ""));
        item.setOnClickListener(v -> select(action));
        parent.addView(item);
        gap(parent, 3);
    }

    private Bitmap avatar(String encoded) {
        if (encoded.equals(imageKey)) {
            return image;
        }
        imageKey = encoded;
        image = null;
        if (encoded.startsWith("data:image/jpeg;base64,") && encoded.length() < 140000) {
            try {
                byte[] bytes = android.util.Base64.decode(encoded.substring(encoded.indexOf(',') + 1),
                        android.util.Base64.NO_WRAP);
                image = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return image;
    }

    private String value(JSONObject profile, String key) {
        return profile.isNull(key) ? "" : profile.optString(key, "").trim();
    }

    private String initials(String name) {
        String[] words = name.trim().split("\\s+");
        if (words.length == 0 || words[0].isEmpty()) {
            return "DV";
        }
        String first = new String(Character.toChars(words[0].codePointAt(0)));
        String last = words.length > 1 ? new String(Character.toChars(words[words.length - 1].codePointAt(0))) : "";
        return (first + last).toUpperCase(Locale.getDefault());
    }
}
