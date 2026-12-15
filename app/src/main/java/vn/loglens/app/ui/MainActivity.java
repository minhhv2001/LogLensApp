package vn.loglens.app.ui;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.Incident;
import vn.loglens.app.monitor.IncidentNotifications;
import vn.loglens.app.monitor.LogAnalyzer;
import vn.loglens.app.monitor.MonitorStore;
import vn.loglens.app.monitor.NotificationReadQueue;
import vn.loglens.app.monitor.ProjectCatalog;
import vn.loglens.app.monitor.PushSupport;
import vn.loglens.app.monitor.ServerClient;
import vn.loglens.app.monitor.ServerConfig;
import vn.loglens.app.monitor.ServerSync;
import vn.loglens.app.monitor.ServerSyncService;

/**
 * Native Android client for LogLens.
 */
public final class MainActivity extends PreferenceActivity {

    private static final String[] TABS = {"Tổng quan", "Sự cố", "Phân tích", "Thông báo", "Thống kê", "Cá nhân", "Top"};
    private static final int[] ICONS = {R.drawable.ic_dashboard, R.drawable.ic_incident,
            R.drawable.ic_analyze, R.drawable.ic_bell, R.drawable.ic_chart, R.drawable.ic_auth_user, R.drawable.ic_top};
    private MonitorStore store;
    private DashboardPanel dashboard;
    private StatisticsPanel statistics;
    private DeveloperTopPanel developerTop;
    private String listExceptionType = "";
    private IncidentListPanel incidentList;
    private NotificationListPanel notificationList;
    private AccountDialogs accounts;
    private ProfilePanel profilePanel;
    private NoteImagesPanel noteImagesPanel;
    private IncidentDetailCards detailCards;
    private ProfileDrawer drawerMenu;
    private AccountAvatarView accountAvatar;
    private String pendingNotificationId;
    private String pendingNotificationBase;
    private volatile int detailRequestVersion;
    private String loadingDetailId;
    private final java.util.ArrayDeque<String> detailTrail = new java.util.ArrayDeque<>();
    private LinearLayout header;
    private LinearLayout content;
    private LinearLayout nav;
    private ScrollView scroll;
    private int tab;
    private String environment = "T\u1ea5t c\u1ea3";
    private String severity = "T\u1ea5t c\u1ea3";
    private String status = "T\u1ea5t c\u1ea3";
    private String query = "";
    private String detailId;
    private boolean rawExpanded;
    private String updateOperation = "";
    private String updatingIncidentId = "";
    private String noteDraftFor;

    private boolean updating;
    private boolean activityVisible;
    private boolean authenticationRedirecting;
    private String sourceFilter = "T\u1ea5t c\u1ea3";
    private String serviceFilter = "T\u1ea5t c\u1ea3";
    private String noteDraft = "";
    private long listStart;
    private long listEnd;
    private String projectFilter = "Tất cả";
    private long listWindow;
    private boolean inboxSyncing;
    private String displayedAccountScope;
    private final android.os.Handler inboxHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable inboxTick = new Runnable() {
        @Override
        public void run() {
            if (!activityVisible || isDestroyed()) {
                return;
            }
            if (!ServerConfig.hasSession(MainActivity.this)) {
                showLogin();
                return;
            }
            if (!ServerConfig.active(MainActivity.this)) {
                refreshInboxQuietly();
            }
            inboxHandler.postDelayed(this, Math.max(15, ServerConfig.pollSeconds(MainActivity.this)) * 1000L);
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener syncListener = (preferences, key) -> {
        if ("lastSync".equals(key) || "error".equals(key) || "pushState".equals(key) || "authRevision".equals(key) ||
                "developerProfile".equals(key)) {
            runOnUiThread(() -> {
                if (isDestroyed() || store == null) {
                    return;
                }
                if ("authRevision".equals(key)) {
                    String scope = ServerConfig.notificationScope(MainActivity.this);
                    if (!scope.equals(displayedAccountScope)) {
                        noteDraftFor = null;
                        noteDraft = "";
                        detailId = null;
                        loadingDetailId = null;
                        detailTrail.clear();
                        detailRequestVersion++;
                        displayedAccountScope = scope;
                    }
                    if (!ServerConfig.hasSession(MainActivity.this)) {
                        detailRequestVersion++;
                        detailId = null;
                    }
                    dashboard.invalidate();
                    statistics.invalidate();
                    if (developerTop != null) {
                        developerTop.invalidate();
                    }
                    incidentList.invalidate();
                    notificationList.invalidate();
                    if (profilePanel != null) {
                        profilePanel.invalidate();
                    }
                    render();
                    if (ServerConfig.hasSession(MainActivity.this)) {
                        refreshInboxQuietly();
                    }
                    return;
                }
                if (drawerMenu != null) {
                    drawerMenu.refreshIfOpen();
                }
                buildHeader();
                buildNav();
                if (tab == 3 && detailId == null) {
                    if ("lastSync".equals(key)) {
                        notificationList.invalidate();
                    }
                    renderBody();
                }
            });
        }
    };

    private void refreshInboxQuietly() {
        if (inboxSyncing || !activityVisible || !ServerConfig.hasSession(this)) {
            return;
        }
        inboxSyncing = true;
        new Thread(() -> {
            try {
                ServerSync.Batch batch = ServerSync.fetch(this);
                runOnUiThread(() -> {
                    inboxSyncing = false;
                    if (!isDestroyed() && activityVisible) {
                        ServerSync.apply(this, batch);
                        buildNav();
                    }
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    inboxSyncing = false;
                    if (!isDestroyed() && ServerConfig.hasSession(this)) {
                        ServerConfig.prefs(this).edit().putString("error",
                                        failure instanceof ServerClient.ApiException ? failure.getMessage() : "Chưa cập nhật được hộp thư; sẽ tự thử lại.")
                                .apply();
                    }
                });
            }
        }, "loglens-inbox-refresh").start();
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        if (!ServerConfig.hasSession(this)) {
            if (state != null) {
                pendingNotificationId = state.getString("pendingNotificationId");
                pendingNotificationBase = state.getString("pendingNotificationBase");
            }
            showLogin();
            return;
        }
        store = new MonitorStore(this);
        displayedAccountScope = ServerConfig.notificationScope(this);
        if (state != null) {
            tab = state.getInt("tab");
            environment = state.getString("environment", "Tất cả");
            severity = state.getString("severity", "Tất cả");
            status = state.getString("status", "Tất cả");
            query = state.getString("query", "");
            detailId = state.getString("detailId");
            ArrayList<String> trail = state.getStringArrayList("detailTrail");
            if (trail != null) {
                for (String parent : trail) {
                    if (parent.matches("[1-9][0-9]{0,18}") && detailTrail.size() < 50) {
                        detailTrail.addLast(parent);
                    }
                }
            }
            listExceptionType = state.getString("listExceptionType", "");
            pendingNotificationId = state.getString("pendingNotificationId");
            pendingNotificationBase = state.getString("pendingNotificationBase");
            sourceFilter = state.getString("sourceFilter", "Tất cả");
            serviceFilter = state.getString("serviceFilter", "Tất cả");
            listStart = state.getLong("listStart");
            listEnd = state.getLong("listEnd");
            projectFilter = state.getString("projectFilter", "Tất cả");
            listWindow = state.getLong("listWindow", listStart > 0 ? -1 : 0);
            noteDraftFor = state.getString("noteDraftFor");
            noteDraft = state.getString("noteDraft", "");

        }
        if (tab == 2) {
            tab = 0;
        }
        dashboard = new DashboardPanel(this, () -> {
            if (activityVisible && tab == 0 && detailId == null && content != null) {
                renderBody();
            }
        }, new DashboardPanel.Actions() {
            @Override
            public void detail(String id) {
                openRemoteIncident(id, false);
            }

            @Override
            public void list(String project, String env, long from, long to, String state, String level) {
                projectFilter = project;
                environment = env.equals("PRODUCTION") ? "Production" : env.equals("TEST") ? "Test" : env.equals(
                        "STAGING") ? "Staging" : env;
                listStart = from;
                listEnd = to;
                listWindow = -1;
                status = state;
                severity = level;
                serviceFilter = sourceFilter = "Tất cả";
                query = "";
                listExceptionType = "";
                switchTab(1);
            }
        });
        dashboard.restore(state);
        statistics = new StatisticsPanel(this, new StatisticsPanel.Actions() {
            @Override
            public void detail(String id) {
                openRemoteIncident(id, false);
            }

            @Override
            public void list(String project, String env, long from, long toExclusive, String exceptionType) {
                projectFilter = project;
                environment = env.equals("PRODUCTION") ? "Production" : env.equals("TEST") ? "Test" : env.equals(
                        "STAGING") ? "Staging" : env;
                listStart = from;
                listEnd = toExclusive - 1;
                listWindow = -1;
                listExceptionType = exceptionType;
                severity = status = serviceFilter = sourceFilter = "Tất cả";
                query = "";
                switchTab(1);
            }
        });
        statistics.restore(state);
        developerTop = new DeveloperTopPanel(this);
        developerTop.restore(state);
        incidentList = new IncidentListPanel(this, this::resetListFilters, this::incidentCard);
        notificationList = new NotificationListPanel(this, () -> {
            incidentList.invalidate();
            buildNav();
        }, id -> {
            hideKeyboard();
            openRemoteIncident(id, true);
        });
        accounts = new AccountDialogs(this, () -> {
            if (isDestroyed()) {
                return;
            }
            render();
            if (pendingNotificationId != null && ServerConfig.hasSession(this)) {
                String id = pendingNotificationId, base = pendingNotificationBase;
                pendingNotificationId = pendingNotificationBase = null;
                if (ServerConfig.url(this).equals(base)) {
                    openRemoteIncident(id, true);
                } else {
                    toast("Thông báo thuộc server khác. Chọn lại server trước khi mở.");
                }
            }
        });
        profilePanel = new ProfilePanel(this, () -> {
            if (activityVisible && tab == 5 && detailId == null && content != null) {
                renderBody();
            }
        }, new ProfilePanel.Actions() {
            public void password() {
                accounts.changePassword();
            }

            public void verifyEmail() {
                accounts.verifyEmail();
            }

            public void logout() {
                accounts.logout();
            }

            public void settings() {
                appSettings();
            }
        });
        noteImagesPanel = new NoteImagesPanel(this);
        detailCards = new IncidentDetailCards(this);
        setContentView(R.layout.activity_main);
        drawerMenu = new ProfileDrawer(this, findViewById(R.id.drawer_host), new ProfileDrawer.Actions() {
            public int selectedTab() {
                return tab;
            }

            public void tab(int next) {
                switchTab(next);
            }

            public void password() {
                accounts.changePassword();
            }

            public void settings() {
                appSettings();
            }

            public void logout() {
                accounts.logout();
            }
        });
        View root = findViewById(R.id.root);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        root.requestApplyInsets();
        header = findViewById(R.id.header_container);
        content = findViewById(R.id.content);
        nav = findViewById(R.id.bottom_nav);
        scroll = findViewById(R.id.main_scroll);
        render();
        consumeNotification(getIntent());
        if (store.loadFailed) {
            new UiDialog(this).setTitle("Chưa đọc được dữ liệu cục bộ")
                    .setMessage("Dữ liệu cũ được giữ nguyên. Kiểm tra kết nối server để tải lại dữ liệu.")
                    .setPositiveButton("Đã hiểu", null).show();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (authenticationRedirecting || store == null) {
            return;
        }
        activityVisible = true;
        ServerConfig.prefs(this).registerOnSharedPreferenceChangeListener(syncListener);
        inboxHandler.removeCallbacks(inboxTick);
        inboxHandler.post(inboxTick);
    }

    @Override
    protected void onDestroy() {
        inboxHandler.removeCallbacks(inboxTick);
        detailRequestVersion++;
        if (statistics != null) {
            statistics.close();
        }
        if (developerTop != null) {
            developerTop.close();
        }
        if (dashboard != null) {
            dashboard.close();
        }
        if (incidentList != null) {
            incidentList.close();
        }
        if (notificationList != null) {
            notificationList.close();
        }
        if (profilePanel != null) {
            profilePanel.close();
        }
        if (noteImagesPanel != null) {
            noteImagesPanel.close();
        }
        super.onDestroy();
    }

    @Override
    protected void onStop() {
        activityVisible = false;
        inboxHandler.removeCallbacks(inboxTick);
        if (statistics != null) {
            statistics.pause();
        }
        if (developerTop != null) {
            developerTop.pause();
        }
        if (notificationList != null) {
            notificationList.pause();
        }
        if (incidentList != null) {
            incidentList.pause();
        }
        if (dashboard != null) {
            dashboard.pause();
        }
        if (profilePanel != null) {
            profilePanel.pause();
        }
        ServerConfig.prefs(this).unregisterOnSharedPreferenceChangeListener(syncListener);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (refreshAppearance()) {
            return;
        }
        if (authenticationRedirecting || store == null) {
            return;
        }
        if (!ServerConfig.hasSession(this)) {
            showLogin();
            return;
        }
        if (dashboard != null) {
            dashboard.resume();
        }
        if (content != null) {
            store = new MonitorStore(this);
            render();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!ServerConfig.hasSession(this)) {
            showLogin();
            return;
        }
        consumeNotification(intent);
    }

    private void consumeNotification(Intent intent) {
        String id = intent.getStringExtra(IncidentNotifications.EXTRA_INCIDENT);
        if (id == null) {
            return;
        }
        String base = intent.getStringExtra(IncidentNotifications.EXTRA_SERVER);
        intent.removeExtra(IncidentNotifications.EXTRA_INCIDENT);
        intent.removeExtra(IncidentNotifications.EXTRA_SERVER);
        if (base != null && !base.equals(ServerConfig.url(this))) {
            toast("Thông báo thuộc server khác; chọn lại cấu hình server trước khi mở");
            return;
        }
        openRemoteIncident(id);
    }

    private void openRemoteIncident(String id) {
        openRemoteIncident(id, true);
    }

    private void openRemoteIncident(String id, boolean notification) {
        openRemoteIncident(id, notification, 0);
    }

    private void openRemoteIncident(String id, boolean notification, int navigation) {
        if (id != null && id.equals(loadingDetailId)) {
            return;
        }
        hideKeyboard();
        final int requestVersion = ++detailRequestVersion;
        final int returnTab = notification ? 3 : (tab == 0 || tab == 3 || tab == 4 || tab == 6 ? tab : 1);
        if (id == null || !id.matches("[A-Za-z0-9_.:-]{1,200}")) {
            toast("Thông báo thiếu mã lỗi hợp lệ");
            return;
        }
        if (notification) {
            pendingNotificationId = id;
            pendingNotificationBase = ServerConfig.url(this);
        }
        if (notification && !ServerConfig.hasSession(this)) {
            pendingNotificationId = id;
            pendingNotificationBase = ServerConfig.url(this);
            showLogin();
            return;
        }
        final String parentIncident = navigation == 1 ? detailId : null;
        if (navigation == 0) {
            detailTrail.clear();
        }
        final ServerClient api = new ServerClient(this);
        loadingDetailId = id;
        tab = returnTab;
        render();
        scroll.scrollTo(0, 0);
        // Always load the exact server incident, even if another server/local row has the same cached ID.
        new Thread(() -> {
            try {
                Incident incident = api.get(id);
                if (!id.equals(incident.id) || incident.previewOnly) {
                    throw new java.io.IOException("API chưa trả đầy đủ chi tiết đúng lỗi đã chọn");
                }
                if (isDestroyed() || requestVersion != detailRequestVersion || !api.isCurrent(this)) {
                    return;
                }
                // Decode and persist the cache off the main thread; it may contain multiple large log CLOBs.
                MonitorStore loadedStore = new MonitorStore(this);
                if (isDestroyed() || requestVersion != detailRequestVersion || !api.isCurrent(this)) {
                    return;
                }
                loadedStore.upsertRemote(incident, false);
                runOnUiThread(() -> {
                    if (isDestroyed() || requestVersion != detailRequestVersion || !api.isCurrent(this)) {
                        return;
                    }
                    loadingDetailId = null;
                    store = loadedStore;
                    if (navigation == 1 && parentIncident != null && !parentIncident.equals(id)) {
                        if (detailTrail.size() >= 50) {
                            detailTrail.removeFirst();
                        }
                        detailTrail.addLast(parentIncident);
                    } else if (navigation == 2 && !detailTrail.isEmpty() && id.equals(detailTrail.peekLast())) {
                        detailTrail.removeLast();
                    }
                    rawExpanded = false;
                    showNotificationIncident(id, returnTab);
                    if (notification) {
                        pendingNotificationId = pendingNotificationBase = null;
                    }
                    confirmNotificationRead(id, api, incident.readThroughId);
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    if (isDestroyed() || requestVersion != detailRequestVersion || !api.isCurrent(this)) {
                        return;
                    }
                    loadingDetailId = null;
                    renderBody();
                    String message = failure instanceof ServerClient.ApiException &&
                            ((ServerClient.ApiException) failure).status == 404
                            ? "Lỗi này không còn tồn tại hoặc bạn không có quyền xem. Thông báo vẫn chưa được đánh dấu đã xem."
                            : "Chưa tải được chi tiết lỗi. Kiểm tra kết nối rồi thử lại; thông báo vẫn chưa được đánh dấu đã xem.";
                    new UiDialog(this).setTitle("Chưa mở được chi tiết lỗi").setMessage(message)
                            .setNegativeButton("Đóng", null).setPositiveButton("Thử lại",
                                    (dialog, which) -> openRemoteIncident(id, notification, navigation)).show();
                });
            }
        }, "loglens-incident-detail").start();
    }

    private void confirmNotificationRead(String incidentId, ServerClient api, String readThroughId) {
        try {
            NotificationReadQueue.incident(this, incidentId, readThroughId);
        } catch (Exception failure) {
            toast("Chưa lưu được xác nhận đã xem trên thiết bị; mở lại thông báo để thử lại.");
            return;
        }
        incidentList.invalidate();
        notificationList.invalidate();
        getSystemService(NotificationManager.class).cancel(incidentId, 0);
        getSystemService(NotificationManager.class).cancel(incidentId + ":spike", 0);
        getSystemService(NotificationManager.class).cancel(incidentId + ":reminder", 0);
        new Thread(() -> {
            try {
                NotificationReadQueue.flush(this, api);
                runOnUiThread(() -> {
                    if (!isDestroyed() && api.isCurrent(this)) {
                        notificationList.invalidate();
                        incidentList.invalidate();
                        buildNav();
                    }
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && api.isCurrent(this)) {
                        toast("Đã mở lỗi. Trạng thái đã xem sẽ tự gửi lại khi đồng bộ.");
                    }
                });
            }
        }, "loglens-notification-read").start();
    }

    private void showNotificationIncident(String id, int returnTab) {
        if (!id.equals(detailId)) {
            noteDraftFor = null;
            noteDraft = "";
        }
        tab = returnTab;
        detailId = id;
        render();
        scroll.scrollTo(0, 0);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putString("noteDraftFor", noteDraftFor);
        out.putStringArrayList("detailTrail", new ArrayList<>(detailTrail));
        if (dashboard != null) {
            dashboard.save(out);
        }
        if (developerTop != null) {
            developerTop.save(out);
        }
        if (statistics != null) {
            statistics.save(out);
        }
        out.putString("listExceptionType", listExceptionType);
        out.putString("pendingNotificationId", pendingNotificationId);
        out.putString("pendingNotificationBase", pendingNotificationBase);
        out.putInt("tab", tab);
        out.putString("environment", environment);
        out.putString("severity", severity);
        out.putString("status", status);
        out.putString("query", query);
        out.putString("detailId", detailId);

        out.putString("sourceFilter", sourceFilter);
        out.putString("serviceFilter", serviceFilter);
        out.putLong("listStart", listStart);
        out.putLong("listEnd", listEnd);
        out.putString("projectFilter", projectFilter);
        out.putLong("listWindow", listWindow);
        out.putString("noteDraft", LogAnalyzer.redact(noteDraft));
        super.onSaveInstanceState(out);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
    }

    private void switchTab(int next) {
        if (drawerMenu != null) {
            drawerMenu.closeIfOpen();
        }
        pendingNotificationId = pendingNotificationBase = null;
        detailRequestVersion++;
        loadingDetailId = null;
        detailTrail.clear();
        hideKeyboard();
        if (dashboard != null) {
            dashboard.pause();
        }
        tab = next;
        detailId = null;
        rawExpanded = false;
        render();
        scroll.scrollTo(0, 0);
        if (next != 1 && incidentList != null) {
            incidentList.pause();
        }
    }

    private void showLogin() {
        if (authenticationRedirecting || isFinishing()) {
            return;
        }
        authenticationRedirecting = true;
        detailRequestVersion++;
        loadingDetailId = null;
        if (drawerMenu != null) {
            drawerMenu.hideForLogin();
        }
        View root = findViewById(R.id.root);
        if (root != null) {
            root.setVisibility(View.INVISIBLE);
        }
        Intent login = new Intent(this, LoginActivity.class).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        LoginActivity.copyNotification(getIntent(), login);
        if (pendingNotificationId != null) {
            login.putExtra(IncidentNotifications.EXTRA_INCIDENT, pendingNotificationId);
            if (pendingNotificationBase != null) {
                login.putExtra(IncidentNotifications.EXTRA_SERVER, pendingNotificationBase);
            }
        }
        startActivity(login);
        finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void render() {
        if (!ServerConfig.hasSession(this)) {
            showLogin();
            return;
        }
        if (authenticationRedirecting) {
            return;
        }
        buildHeader();
        buildNav();
        renderBody();
    }

    private void buildHeader() {
        if (authenticationRedirecting || header == null) {
            return;
        }
        header.setVisibility(View.VISIBLE);
        if (header.getChildCount() == 0) {
            LinearLayout top = row(this);
            top.setPadding(dp(this, 12), dp(this, 6), dp(this, 12), dp(this, 6));
            ImageView menu = new ImageView(this);
            menu.setImageResource(R.drawable.ic_menu);
            menu.setColorFilter(INK);
            menu.setPadding(dp(this, 12), dp(this, 12), dp(this, 12), dp(this, 12));
            menu.setContentDescription("Mở menu cá nhân");
            menu.setFocusable(true);
            menu.setOnClickListener(v -> {
                hideKeyboard();
                if (drawerMenu != null) {
                    drawerMenu.open();
                }
            });
            top.addView(menu, lp(this, 48, 48));
            TextView brand = text(this, "LOGLENS", 22, BRAND, true);
            brand.setGravity(Gravity.CENTER);
            brand.setSingleLine(true);
            brand.setLetterSpacing(.08f);
            top.addView(brand, new LinearLayout.LayoutParams(0, dp(this, 48), 1));
            accountAvatar = new AccountAvatarView(this);
            accountAvatar.setFocusable(true);
            accountAvatar.setOnClickListener(this::showAccountMenu);
            top.addView(accountAvatar, lp(this, 48, 48));
            header.addView(top);
            View line = new View(this);
            line.setBackgroundColor(LINE);
            header.addView(line, lp(this, -1, 1));
        }
        accountAvatar.update(ServerConfig.profile(this));
    }

    private void showAccountMenu(View anchor) {
        hideKeyboard();
        if (!ServerConfig.hasSession(this)) {
            showLogin();
            return;
        }
        android.widget.PopupMenu popup = new android.widget.PopupMenu(this, anchor, Gravity.END);
        popup.getMenu().add(0, 1, 0, UiText.text(this, "Đổi mật khẩu")).setIcon(R.drawable.ic_auth_lock);
        popup.getMenu().add(0, 2, 1, UiText.text(this, "Cài đặt")).setIcon(R.drawable.ic_profile_settings);
        popup.getMenu().add(0, 3, 2, UiText.text(this, "Đăng xuất")).setIcon(R.drawable.ic_drawer_logout);
        for (int i = 0; i < popup.getMenu().size(); i++) {
            android.view.MenuItem item = popup.getMenu().getItem(i);
            android.graphics.drawable.Drawable icon = item.getIcon();
            if (icon != null) {
                icon = icon.mutate();
                icon.setTint(item.getItemId() == 3 ? RED : BRAND);
                item.setIcon(icon);
            }
        }
        if (Build.VERSION.SDK_INT >= 29) {
            popup.setForceShowIcon(true);
        }
        popup.setOnMenuItemClickListener(item -> {
            if (!ServerConfig.hasSession(this)) {
                showLogin();
                return true;
            }
            switch (item.getItemId()) {
                case 1:
                    accounts.changePassword();
                    return true;
                case 2:
                    appSettings();
                    return true;
                case 3:
                    accounts.logout();
                    return true;
                default:
                    return false;
            }
        });
        popup.show();
    }

    private void buildNav() {
        if (authenticationRedirecting || nav == null) {
            return;
        }
        nav.removeAllViews();
        nav.setClipChildren(false);
        nav.setClipToPadding(false);
        for (int n : new int[]{0, 1, 4, 6, 3, 5}) {
            final int next = n;
            LinearLayout item = column(this);
            item.setGravity(Gravity.CENTER);
            item.setClipChildren(false);
            item.setClipToPadding(false);
            item.setOnClickListener(v -> switchTab(next));
            item.setFocusable(true);
            long unread = n == 3 && ServerConfig.hasSession(this) ? ServerConfig.unreadNotifications(this) : 0;
            item.setContentDescription(TABS[n] + (unread > 0 ? ", " + unread + " thông báo chưa đọc" : ""));
            android.widget.FrameLayout picture = new android.widget.FrameLayout(this);
            picture.setClipChildren(false);
            picture.setClipToPadding(false);
            ImageView icon = new ImageView(this);
            icon.setImageResource(ICONS[n]);
            icon.setColorFilter(tab == n ? BRAND : MUTED);
            picture.addView(icon,
                    new android.widget.FrameLayout.LayoutParams(dp(this, 23), dp(this, 23), Gravity.CENTER));
            if (unread > 0) {
                TextView badge = UnreadBadge.create(this, unread);
                android.widget.FrameLayout.LayoutParams count = new android.widget.FrameLayout.LayoutParams(-2, -2,
                        Gravity.TOP | Gravity.END);
                picture.addView(badge, count);
            }
            item.addView(picture, lp(this, 44, 32));
            gap(item, 4);
            TextView caption = text(this, TABS[n], 10, tab == n ? BRAND : MUTED, tab == n);
            caption.setGravity(Gravity.CENTER);
            caption.setSingleLine(true);
            item.addView(caption);
            nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
        }
    }

    private void renderBody() {
        if (noteImagesPanel != null && (detailId == null || loadingDetailId != null)) {
            noteImagesPanel.pause();
        }
        if (developerTop != null && (tab != 6 || detailId != null || loadingDetailId != null)) {
            developerTop.pause();
        }
        if (profilePanel != null && (tab != 5 || detailId != null || loadingDetailId != null)) {
            profilePanel.pause();
        }
        if (statistics != null && (tab != 4 || detailId != null || loadingDetailId != null)) {
            statistics.pause();
        }
        if (notificationList != null && (tab != 3 || detailId != null || loadingDetailId != null)) {
            notificationList.pause();
        }
        content.removeAllViews();
        content.setPadding(dp(this, 18), dp(this, 20), dp(this, 18), dp(this, 26));
        if (!ServerConfig.hasSession(this)) {
            showLogin();
            return;
        }
        if (loadingDetailId != null) {
            if (incidentList != null) {
                incidentList.pause();
            }
            if (dashboard != null) {
                dashboard.pause();
            }
            detailLoading();
            return;
        }
        if (detailId != null) {
            if (incidentList != null) {
                incidentList.pause();
            }
            detail();
            return;
        }
        switch (tab) {
            case 0:
                overview();
                break;
            case 1:
                incidents();
                break;

            case 4:
                insights();
                break;
            case 5:
                profilePanel.render(content);
                break;
            case 6:
                developerTop.render(content);
                break;
            default:
                alerts();
                break;
        }
    }

    private void title(String eyebrow, String heading, String subtitle) {
        content.addView(label(this, eyebrow));
        gap(content, 6);
        content.addView(text(this, heading, 27, INK, true));
        gap(content, 5);
        content.addView(muted(this, subtitle));
        gap(content, 19);
    }

    private void section(String heading, String action, Runnable click) {
        LinearLayout line = row(this);
        line.setPadding(0, dp(this, 8), 0, dp(this, 12));
        line.addView(text(this, heading, 17, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        if (action != null) {
            TextView link = text(this, action, 11, BRAND, true);
            link.setMinHeight(dp(this, 42));
            link.setGravity(Gravity.CENTER);
            link.setOnClickListener(v -> click.run());
            line.addView(link);
        }
        content.addView(line);
    }

    private interface Choice {
        void select(String value);
    }

    private void overview() {
        dashboard.render(content);
    }

    private String[] projectChoices(boolean all) {
        java.util.Set<String> values = new java.util.LinkedHashSet<>();
        if (all) {
            values.add("Tất cả");
        }
        java.util.Collections.addAll(values, ProjectCatalog.PROJECTS);
        try {
            org.json.JSONArray projects = new org.json.JSONArray(
                    ServerConfig.prefs(this).getString("projectsCache", "[]"));
            for (int n = 0; n < projects.length(); n++) {
                values.add(projects.getString(n));
            }
        } catch (org.json.JSONException ignored) { /* The static catalog remains available offline. */ }
        for (Incident i : store.incidents()) {
            if (!ProjectCatalog.normalize(i.project).isEmpty()) {
                values.add(ProjectCatalog.display(i));
            }
        }
        values.add(ProjectCatalog.UNKNOWN);
        return values.toArray(new String[0]);
    }

    private void resetListFilters() {
        query = "";
        listExceptionType = "";
        environment = severity = status = sourceFilter = serviceFilter = projectFilter = "Tất cả";
        listWindow = listStart = listEnd = 0;
        renderBody();
    }

    private void insights() {
        statistics.render(content);
    }

    private void incidents() {
        LinearLayout heading = column(this);
        content.addView(heading);
        gap(content, 15);
        LinearLayout searchBar = row(this);
        searchBar.setPadding(dp(this, 12), 0, dp(this, 5), 0);
        round(searchBar, WHITE, 14, true);
        ImageView magnifier = new ImageView(this);
        magnifier.setImageResource(R.drawable.ic_search);
        magnifier.setColorFilter(MUTED);
        searchBar.addView(magnifier, lp(this, 20, 20));
        EditText search = input(this, getString(R.string.incidents_search_hint), query, false);
        search.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        search.setPadding(dp(this, 10), dp(this, 12), dp(this, 5), dp(this, 12));
        search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
        search.setContentDescription(getString(R.string.incidents_search));
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchBar.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        android.widget.FrameLayout clear = new android.widget.FrameLayout(this);
        ImageView close = new ImageView(this);
        close.setImageResource(R.drawable.ic_drawer_close);
        close.setColorFilter(MUTED);
        clear.addView(close, new android.widget.FrameLayout.LayoutParams(dp(this, 17), dp(this, 17), Gravity.CENTER));
        feedback(clear, android.graphics.Color.TRANSPARENT, 12);
        clear.setContentDescription(getString(R.string.incidents_clear_search));
        clear.setFocusable(true);
        clear.setVisibility(query.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        clear.setOnClickListener(view -> search.setText(""));
        searchBar.addView(clear, lp(this, 38, 44));
        content.addView(searchBar, lp(this, -1, -2));
        gap(content, 11);
        LinearLayout filters = row(this);
        LinearLayout filter = row(this);
        filter.setGravity(Gravity.CENTER);
        filter.setMinimumHeight(dp(this, 44));
        filter.setPadding(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10));
        feedback(filter, SOFT, 12);
        ImageView filterIcon = new ImageView(this);
        filterIcon.setImageResource(R.drawable.ic_filter);
        filterIcon.setColorFilter(BRAND);
        filter.addView(filterIcon, lp(this, 19, 19));
        TextView label = text(this, getString(R.string.incidents_filter), 12, BRAND, true);
        label.setPadding(dp(this, 7), 0, 0, 0);
        filter.addView(label);
        int active = IncidentFiltersDialog.activeCount(incidentFilters());
        if (active > 0) {
            TextView badge = text(this, String.valueOf(active), 10, WHITE, true);
            badge.setGravity(Gravity.CENTER);
            round(badge, BRAND, 9, false);
            LinearLayout.LayoutParams position = lp(this, 18, 18);
            position.leftMargin = dp(this, 7);
            filter.addView(badge, position);
        }
        filter.setFocusable(true);
        filter.setContentDescription(getString(R.string.incidents_advanced));
        filter.setOnClickListener(view -> advancedIncidentFilters());
        filters.addView(filter);
        TextView selected = text(this, IncidentFiltersDialog.summary(this, incidentFilters()), 11, MUTED, false);
        selected.setPadding(dp(this, 12), 0, 0, 0);
        selected.setMaxLines(2);
        selected.setEllipsize(android.text.TextUtils.TruncateAt.END);
        filters.addView(selected, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(filters);
        gap(content, 13);
        LinearLayout results = column(this);
        content.addView(results);
        search.addTextChangedListener(watcher(value -> {
            query = value;
            clear.setVisibility(value.isEmpty() ? View.INVISIBLE : View.VISIBLE);
            incidentList.render(results, incidentFilters(), true, heading);
        }));
        search.setOnEditorActionListener((view, action, event) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard();
                return true;
            }
            return false;
        });
        incidentList.render(results, incidentFilters(), false, heading);
    }

    private void advancedIncidentFilters() {
        hideKeyboard();
        new IncidentFiltersDialog(this, incidentFilters(), filters -> {
            projectFilter = filters.project;
            environment = filters.environment;
            severity = filters.severity;
            status = filters.status;
            query = filters.query;
            serviceFilter = IncidentFiltersDialog.all(filters.function) ? "Tất cả" : filters.function;
            sourceFilter = IncidentFiltersDialog.all(filters.source) ? "Tất cả" : filters.source;
            listExceptionType = filters.exceptionType;
            listWindow = filters.window;
            listStart = filters.from;
            listEnd = filters.to;
            renderBody();
        }, this::resetListFilters).show(projectChoices(true));
    }

    private IncidentListPanel.Filters incidentFilters() {
        return new IncidentListPanel.Filters(projectFilter, environment, severity, status, query,
                serviceFilter, sourceFilter, listWindow, listStart, listEnd, listExceptionType);
    }

    private void incidentCard(Incident i) {
        incidentCard(content, i);
    }

    private void incidentCard(LinearLayout parent, Incident incident) {
        IncidentCardView.add(this, parent, incident, () -> {
            hideKeyboard();
            if (!incident.remoteId.isEmpty()) {
                openRemoteIncident(incident.remoteId, false);
            } else {
                openIncident(incident.id);
            }
        });
    }

    private void openIncident(String id) {
        detailRequestVersion++;
        hideKeyboard();
        Incident cached = store.incident(id);
        if (cached != null && !cached.remoteId.isEmpty()) {
            openRemoteIncident(id, false);
            return;
        }
        if (!id.equals(detailId)) {
            noteDraftFor = null;
            noteDraft = "";
        }
        detailId = id;
        rawExpanded = false;
        renderBody();
        scroll.scrollTo(0, 0);
    }

    private void cancelDetailLoading() {
        detailRequestVersion++;
        loadingDetailId = null;
        pendingNotificationId = pendingNotificationBase = null;
        renderBody();
        scroll.scrollTo(0, 0);
    }

    private void detailLoading() {
        TextView back = text(this, "←  Quay lại", 13, BRAND, true);
        back.setMinHeight(dp(this, 45));
        feedback(back, 0, 10);
        back.setOnClickListener(v -> cancelDetailLoading());
        content.addView(back);
        gap(content, 14);
        content.addView(text(this, getString(R.string.detail_loading_title), 24, INK, true));
        gap(content, 16);
        LinearLayout state = card(this), line = row(this);
        android.widget.ProgressBar spinner = new android.widget.ProgressBar(this);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(BRAND));
        line.addView(spinner, lp(this, 24, 24));
        TextView caption = text(this, getString(R.string.detail_loading_message), 14, BRAND, true);
        caption.setPadding(dp(this, 12), 0, 0, 0);
        line.addView(caption, new LinearLayout.LayoutParams(0, -2, 1));
        state.addView(line);
        gap(state, 13);
        state.addView(muted(this, getString(R.string.detail_loading_hint)));
        addCard(content, state);
        for (int n = 0; n < 2; n++) {
            LinearLayout skeleton = card(this);
            for (int i = 0; i < 3; i++) {
                View placeholder = new View(this);
                round(placeholder, LINE, 5, false);
                skeleton.addView(placeholder, lp(this, i == 2 ? 160 : -1, i == 0 ? 17 : 11));
                if (i < 2) {
                    gap(skeleton, 12);
                }
            }
            addCard(content, skeleton);
        }
    }

    private void backFromDetail() {
        if (!detailTrail.isEmpty()) {
            openRemoteIncident(detailTrail.peekLast(), false, 2);
            return;
        }
        detailRequestVersion++;
        detailId = null;
        renderBody();
        scroll.scrollTo(0, 0);
    }

    private void detail() {
        Incident i = store.incident(detailId);
        if (i == null) {
            detailId = null;
            renderBody();
            return;
        }
        TextView back = text(this, "←  Quay lại", 13, BRAND, true);
        back.setMinHeight(dp(this, 45));
        back.setOnClickListener(v -> backFromDetail());
        content.addView(back);

        detailCards.header(content, i);
        detailCards.alerts(content, i, id -> openRemoteIncident(id, false, 1));
        detailCards.source(content, i);
        if (!i.status.equals("Mới") && canEdit(i)) {
            if (i.open()) {
                content.addView(
                        incidentAction(i, "✓ Đánh dấu đã xử lý", true, () -> updateIncident(i, "Đã xử lý", "")));
            } else {
                content.addView(incidentAction(i, "Mở lại sự cố", false, () -> updateIncident(i, "Mới", "")));
            }
        } else if (!i.status.equals("Mới")) {
            content.addView(muted(this, "Sự cố được cập nhật bởi Dev tiếp nhận: " + i.owner));
        }
        if (i.resolvedAt > 0) {
            gap(content, 8);
            content.addView(muted(this, "Hoàn thành lúc: " + date(i.resolvedAt)));
        }
        gap(content, 16);
        notes(i);
        content.addView(button(this, "Làm mới chi tiết / phân tích", false, () -> openRemoteIncident(i.id, false, 3)));
        gap(content, 12);

        detailCards.analysis(content, i);
        detailCards.log(content, i, rawExpanded, () -> {
            rawExpanded = !rawExpanded;
            renderBody();
        });
        detailCards.timeline(content, i);
        gap(content, 10);
        content.addView(button(this, "Chia sẻ bản phân tích…", false, () -> {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, store.report(i));
            startActivity(Intent.createChooser(send, "Chia sẻ bản phân tích"));
        }));

    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (noteImagesPanel != null && noteImagesPanel.onActivityResult(request, result, data)) {
            return;
        }
        if (profilePanel != null) {
            profilePanel.onActivityResult(request, result, data);
        }
    }

    private void alerts() {
        title("DEV NOTIFICATIONS", "Thông báo", "Danh sách lỗi gửi đến bạn, có log gốc và kết quả AI khi sẵn sàng.");
        if (ServerConfig.hasSession(this)) {
            LinearLayout inbox = column(this);
            content.addView(inbox);
            notificationList.render(inbox);
        } else {
            notificationList.pause();
            empty("Đăng nhập để xem thông báo",
                    "Dùng tài khoản được cấp để xem danh sách noti, trạng thái đã đọc và mở đúng chẩn đoán AI. Có Quên mật khẩu trên form đăng nhập.");
        }
        section("Kết nối & nhận noti tự động", null, null);
        serverPanel();
    }

    private boolean canEdit(Incident incident) {
        org.json.JSONObject profile = ServerConfig.profile(this);
        return "ADMIN".equals(profile.optString("role")) ||
                !incident.assignedDeveloperId.isEmpty() && incident.assignedDeveloperId.equals(profile.optString("id"));
    }

    private void invalidateIncidentViews() {
        incidentList.invalidate();
        dashboard.invalidate();
        statistics.invalidate();
        if (developerTop != null) {
            developerTop.invalidate();
        }
        if (profilePanel != null) {
            profilePanel.invalidate();
        }
    }

    private TextView incidentAction(Incident incident, String title, boolean primary, Runnable click) {
        TextView action = button(this, title, primary, click);
        action.setEnabled(!updating);
        if (updating && incident.id.equals(updatingIncidentId) && "status".equals(updateOperation)) {
            UiBusy.show(action, "Đang cập nhật server…");
        }
        return action;
    }

    private void updateIncident(Incident incident, String status, String owner) {
        if (updating) {
            toast("Đang cập nhật server…");
            return;
        }
        final ServerClient api = new ServerClient(this);
        updating = true;
        updateOperation = "status";
        updatingIncidentId = incident.id;
        hideKeyboard();
        if (incident.id.equals(detailId)) {
            renderBody();
        }
        new Thread(() -> {
            try {
                Incident changed = api.update(incident, status, "");
                runOnUiThread(() -> {
                    updating = false;
                    if (isDestroyed() || !api.isCurrent(this)) {
                        return;
                    }
                    store = new MonitorStore(this);
                    store.upsertRemote(changed, false);
                    getSystemService(NotificationManager.class).cancel(incident.id + ":reminder", 0);
                    invalidateIncidentViews();
                    confirmNotificationRead(incident.id, api, changed.readThroughId);
                    if (incident.id.equals(detailId)) {
                        renderBody();
                    }
                    toast("Đã cập nhật trạng thái trên server");
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    updating = false;
                    if (isDestroyed() || !api.isCurrent(this)) {
                        return;
                    }
                    if (incident.id.equals(detailId)) {
                        renderBody();
                    }
                    new UiDialog(this).setTitle("Chưa xác nhận cập nhật")
                            .setMessage(
                                    failure instanceof ServerClient.ApiException ? failure.getMessage() : "Kiểm tra kết nối. Tải lại chi tiết hoặc thử lại để xác nhận trạng thái.")
                            .setNegativeButton("Đóng", null).setPositiveButton("Tải lại chi tiết",
                                    (dialog, which) -> openRemoteIncident(incident.id, false)).show();
                });
            }
        }, "loglens-status").start();
    }

    private void notes(Incident incident) {
        boolean editable = canEdit(incident);
        boolean awaitingClaim = "Mới".equals(incident.status) && incident.assignedDeveloperId.isEmpty();
        LinearLayout form = card(this);
        form.addView(text(this, getString(R.string.incident_note_title), 17, INK, true));
        gap(form, 8);
        form.addView(muted(this, getString(R.string.incident_note_explanation)));
        gap(form, 12);
        if (editable || awaitingClaim) {
            if (!incident.id.equals(noteDraftFor)) {
                noteDraftFor = incident.id;
                noteDraft = incident.resolutionNote;
            }
        }
        form.addView(label(this, getString(R.string.incident_note_label)));
        gap(form, 7);
        EditText note = input(this, getString(R.string.incident_note_hint),
                editable || awaitingClaim ? noteDraft : incident.resolutionNote, true);
        note.setContentDescription(getString(R.string.incident_note_label));
        note.setMinLines(4);
        note.setMaxLines(10);
        note.setTypeface(Typeface.DEFAULT);
        note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(50000)});
        if (editable || awaitingClaim) {
            note.addTextChangedListener(watcher(value -> noteDraft = value));
            note.setEnabled(!updating);
        } else {
            note.setKeyListener(null);
            note.setTextIsSelectable(true);
            note.setHint(getString(R.string.incident_note_empty));
        }
        form.addView(note);
        gap(form, 10);
        if (!editable) {
            form.addView(muted(this, awaitingClaim ? getString(R.string.incident_note_claim_hint)
                    : getString(R.string.incident_note_read_only,
                    incident.owner.isEmpty() ? getString(R.string.incident_note_assignee) : incident.owner)));
            gap(form, 10);
        }
        if ("Mới".equals(incident.status)) {
            form.addView(
                    incidentAction(incident, "Nhận xử lý", true, () -> updateIncident(incident, "Đang xử lý", "")));
            if (editable) {
                gap(form, 10);
            }
        }
        if (editable) {
            TextView save = button(this, getString(R.string.incident_note_save), true, () -> saveNote(incident));
            save.setEnabled(!updating);
            if (updating && incident.id.equals(updatingIncidentId) && "note".equals(updateOperation)) {
                UiBusy.show(save, "Đang lưu…");
            }
            form.addView(save);
        }
        if (noteImagesPanel != null) {
            noteImagesPanel.render(form, incident, editable);
        }
        addCard(content, form);
    }

    private void saveNote(Incident incident) {
        if (!canEdit(incident)) {
            toast(getString(R.string.incident_note_claim_hint));
            return;
        }
        if (updating) {
            toast("Đang cập nhật server…");
            return;
        }
        final String text = noteDraft.trim();
        final ServerClient api = new ServerClient(this);
        hideKeyboard();
        updating = true;
        updateOperation = "note";
        updatingIncidentId = incident.id;
        if (incident.id.equals(detailId)) {
            renderBody();
        }
        new Thread(() -> {
            try {
                Incident changed = api.note(incident, "", "", text);
                runOnUiThread(() -> {
                    updating = false;
                    if (isDestroyed() || !api.isCurrent(this)) {
                        return;
                    }
                    store = new MonitorStore(this);
                    store.upsertRemote(changed, false);
                    invalidateIncidentViews();
                    if (incident.id.equals(noteDraftFor) && text.equals(noteDraft.trim())) {
                        noteDraft = changed.resolutionNote;
                    }
                    if (incident.id.equals(detailId)) {
                        renderBody();
                    }
                    toast("Đã lưu ghi chú trên server");
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    updating = false;
                    if (isDestroyed() || !api.isCurrent(this)) {
                        return;
                    }
                    if (incident.id.equals(detailId)) {
                        renderBody();
                    }
                    new UiDialog(this).setTitle("Chưa xác nhận lưu ghi chú")
                            .setMessage(
                                    failure instanceof ServerClient.ApiException ? failure.getMessage() : "Chưa xác nhận lưu. Bản đang nhập được giữ lại để thử lại.")
                            .setPositiveButton("Đã hiểu", null).show();
                });
            }
        }, "loglens-note").start();
    }

    private void serverPanel() {
        LinearLayout c = card(this);
        c.addView(pill(this, "EXCEPTION → SERVER → CHẨN ĐOÁN → NOTI", BRAND, SOFT));
        gap(c, 12);
        c.addView(text(this, ServerConfig.active(this) ? "Đang nhận cảnh báo server" : "Kết nối luồng tự động", 18, INK,
                true));
        gap(c, 8);
        c.addView(muted(this, ServerConfig.url(this)));
        String error = ServerConfig.prefs(this).getString("error", "");
        long last = ServerConfig.prefs(this).getLong("lastSync", 0);
        gap(c, 6);
        c.addView(muted(this, !error.isEmpty() ?
                "Chưa đồng bộ: " + error : last == 0 ? "Chưa đồng bộ server" : "Đồng bộ gần nhất: " + date(last)));
        gap(c, 12);
        c.addView(button(this, "Kiểm tra kết nối API", false, this::checkApi));
        gap(c, 9);
        c.addView(button(this, ServerConfig.active(this) ? "Dừng nhận noti tự động" : "Bật nhận noti tự động", true,
                () -> {
                    if (ServerConfig.active(this)) {
                        stopService(new Intent(this, ServerSyncService.class));
                        ServerConfig.prefs(this).edit().putBoolean("running", false).apply();
                        render();
                    } else {
                        startMonitoring();
                    }
                }));
        gap(c, 9);
        c.addView(button(this, "Đồng bộ ngay", false, this::syncOnce));
        gap(c, 12);
        c.addView(text(this, "Push Firebase (FCM)", 15, INK, true));
        gap(c, 6);
        c.addView(muted(this, ServerConfig.prefs(this).getString("pushState",
                PushSupport.available() ? "Đã có SDK; chờ cấu hình Firebase và backend đăng ký thiết bị" : "Bản app này chưa có Firebase; cần cài bản đã cấu hình để nhận push.")));
        gap(c, 9);
        c.addView(button(this,
                ServerConfig.prefs(this).getBoolean("pushEnabled", false) ? "Tắt push FCM" : "Bật / đăng ký push FCM",
                false, () -> {
                    if (ServerConfig.prefs(this).getBoolean("pushEnabled", false)) {
                        PushSupport.disable(this);
                    } else if (!IncidentNotifications.systemAllowed(this)) {
                        if (Build.VERSION.SDK_INT >= 33 &&
                                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                                        PackageManager.PERMISSION_GRANTED) {
                            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 56);
                        } else {
                            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(
                                    Settings.EXTRA_APP_PACKAGE, getPackageName()));
                        }
                        return;
                    } else {
                        PushSupport.enable(this);
                    }
                    renderBody();
                }));
        addCard(content, c);
    }

    private void checkApi() {
        toast("Đang kiểm tra kết nối server…");
        final ServerClient api;
        try {
            api = new ServerClient(this);
        } catch (IllegalArgumentException error) {
            toast(error.getMessage());
            return;
        }
        new Thread(() -> {
            try {
                org.json.JSONObject info = api.connectionInfo();
                String name = info.optString("application", "LogLensBE"), version = info.optString("version", "");
                runOnUiThread(() -> {
                    if (!isDestroyed() && api.isCurrent(this)) {
                        new UiDialog(this)
                                .setTitle("Đã kết nối server")
                                .setMessage(name + (version.isEmpty() ? "" : " · " + version) + "\n" + api.baseUrl()
                                        + "\n\nBackend đã phản hồi. Đăng nhập Dev để tải dữ liệu ứng dụng.")
                                .setPositiveButton("Đóng", null).show();
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && api.isCurrent(this)) {
                        new UiDialog(this)
                                .setTitle("Chưa kết nối được server").setMessage(error.getMessage())
                                .setPositiveButton("Đã hiểu", null).show();
                    }
                });
            }
        }, "loglens-connection").start();
    }

    private void appSettings() {
        hideKeyboard();
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private void startMonitoring() {
        if (!ServerConfig.hasSession(this)) {
            accounts.show();
            return;
        }
        IncidentNotifications.channels(this);
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 55);
            return;
        }
        if (!IncidentNotifications.systemAllowed(this)) {
            new UiDialog(this).setTitle("Cho phép thông báo LogLensApp")
                    .setMessage("Bật quyền thông báo và kênh Chẩn đoán lỗi mới để nhận noti.")
                    .setNegativeButton("Để sau", null).setPositiveButton("Mở cài đặt", (d, w) -> startActivity(
                            new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,
                                    getPackageName()))).show();
            return;
        }
        ServerConfig.prefs(this).edit().putBoolean("running", true).putLong("lastTick", System.currentTimeMillis())
                .apply();
        try {
            startForegroundService(new Intent(this, ServerSyncService.class));
            render();
        } catch (RuntimeException error) {
            ServerConfig.prefs(this).edit().putBoolean("running", false).apply();
            toast("Chưa bật được phiên nhận. Mở app và thử lại.");
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == 55) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
                startMonitoring();
            } else {
                toast("Chưa có quyền hiện noti. Vẫn có thể dùng Đồng bộ ngay để xem sự cố trong app.");
            }
        }
        if (request == 56 && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            PushSupport.enable(this);
            renderBody();
        }
    }

    private void syncOnce() {
        if (!ServerConfig.hasSession(this)) {
            accounts.show();
            return;
        }
        toast("Đang cập nhật hộp thư server…");
        new Thread(() -> {
            try {
                ServerSync.Batch batch = ServerSync.fetch(this);
                runOnUiThread(() -> {
                    if (isDestroyed()) {
                        return;
                    }
                    int count = ServerSync.apply(this, batch);
                    store = new MonitorStore(this);
                    render();
                    toast("Đã cập nhật hộp thư · " + count + " thông báo");
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isDestroyed()) {
                        return;
                    }
                    ServerConfig.prefs(this).edit()
                            .putString("error", error.getMessage() == null ? "Không kết nối được" : error.getMessage())
                            .apply();
                    render();
                    toast("Chưa đồng bộ được. Kiểm tra kết nối và phiên đăng nhập Dev.");
                });
            }
        }, "loglens-sync-once").start();
    }

    private void empty(String title, String message) {
        LinearLayout c = card(this);
        c.addView(text(this, title, 17, INK, true));
        gap(c, 8);
        c.addView(muted(this, message));
        addCard(content, c);
    }

    private TextWatcher watcher(Choice action) {
        return new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
                action.select(s.toString());
            }

            public void afterTextChanged(Editable editable) {
            }
        };
    }

    private void toast(String s) {
        UiToast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private String date(long value) {
        return IncidentDetailCards.date(value);
    }

    @Override
    public void onBackPressed() {
        if (drawerMenu != null && drawerMenu.closeIfOpen()) {
            return;
        }
        if (loadingDetailId != null) {
            cancelDetailLoading();
            return;
        }
        detailRequestVersion++;
        if (detailId != null) {
            backFromDetail();
        } else if (tab != 0) {
            switchTab(0);
        } else {
            super.onBackPressed();
        }
    }

}
