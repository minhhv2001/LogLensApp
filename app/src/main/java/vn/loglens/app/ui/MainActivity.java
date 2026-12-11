package vn.loglens.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.Manifest;
import android.app.NotificationManager;
import android.content.SharedPreferences;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import vn.loglens.app.R;
import vn.loglens.app.monitor.DemoData;
import vn.loglens.app.monitor.Incident;
import vn.loglens.app.monitor.LogAnalyzer;
import vn.loglens.app.monitor.MonitorStore;
import vn.loglens.app.monitor.ServerClient;
import vn.loglens.app.monitor.ServerConfig;
import vn.loglens.app.monitor.ServerSyncService;
import vn.loglens.app.monitor.IncidentNotifications;
import vn.loglens.app.monitor.IncidentAnalytics;
import vn.loglens.app.monitor.ProjectCatalog;
import vn.loglens.app.monitor.ServerSync;
import vn.loglens.app.monitor.PushSupport;
import static vn.loglens.app.ui.MonitorUi.*;

/** Native Android log monitoring workspace with offline and connected demo modes. */
public final class MainActivity extends Activity {
  private static final int IMPORT_LOG = 40, MAX_LOG_BYTES = 64 * 1024;
  private static final String[] TABS = {"Tổng quan", "Sự cố", "Phân tích", "Cảnh báo", "Thống kê"};
  private static final int[] ICONS = {R.drawable.ic_dashboard, R.drawable.ic_incident,
      R.drawable.ic_analyze, R.drawable.ic_bell, R.drawable.ic_chart};
  private MonitorStore store;
  private LinearLayout header, content, nav;
  private ScrollView scroll;
  private int tab;
  private String environment = "Tất cả", severity = "Tất cả", status = "Tất cả", query = "";
  private String detailId, logInput = "", inputService = DemoData.SERVICES[0], inputEnvironment = "Test";
  private boolean rawExpanded;
  private LogAnalyzer.Analysis analysis;
  private boolean updating;
  private String sourceFilter = "Tất cả", serviceFilter = "Tất cả", noteActor = "Dev", noteDraft = "", noteId = java.util.UUID.randomUUID().toString();
  private long chartWindow = 24 * IncidentAnalytics.HOUR, listStart, listEnd;
  private String projectFilter = "Tất cả", inputProject = "", inputAuthor = "", demoProject = "HRM";
  private long listWindow;
  private final SharedPreferences.OnSharedPreferenceChangeListener syncListener = (preferences, key) -> {
    if ("lastSync".equals(key) || "error".equals(key) || "pushState".equals(key)) runOnUiThread(() -> {
      if (isDestroyed() || store == null) return;
      store = new MonitorStore(MainActivity.this); buildHeader(); buildNav();
      if (tab != 2 && detailId == null) renderBody();
    });
  };

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    store = new MonitorStore(this);
    if (state != null) {
      tab = state.getInt("tab"); environment = state.getString("environment", "Tất cả");
      severity = state.getString("severity", "Tất cả"); status = state.getString("status", "Tất cả");
      query = state.getString("query", ""); detailId = state.getString("detailId");
      sourceFilter = state.getString("sourceFilter", "Tất cả"); serviceFilter = state.getString("serviceFilter", "Tất cả");
      chartWindow = state.getLong("chartWindow", 24 * IncidentAnalytics.HOUR); listStart = state.getLong("listStart"); listEnd = state.getLong("listEnd");
      projectFilter = state.getString("projectFilter", "Tất cả"); inputProject = state.getString("inputProject", "");
      inputAuthor = state.getString("inputAuthor", ""); demoProject = state.getString("demoProject", "HRM"); listWindow = state.getLong("listWindow", listStart > 0 ? -1 : 0);
      noteActor = state.getString("noteActor", "Dev"); noteDraft = state.getString("noteDraft", ""); noteId = state.getString("noteId", noteId);
      logInput = state.getString("logInput", ""); inputService = state.getString("inputService", DemoData.SERVICES[0]);
      inputEnvironment = state.getString("inputEnvironment", "Test");
      if (state.getBoolean("analyzed")) analysis = LogAnalyzer.analyze(logInput);
    }
    setContentView(R.layout.activity_main);
    View root = findViewById(R.id.root);
    root.setOnApplyWindowInsetsListener((v, insets) -> {
      if (Build.VERSION.SDK_INT >= 30) {
        android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
            | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
        v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
      } else v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
          insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
      return insets;
    });
    root.requestApplyInsets();
    header = findViewById(R.id.header_container); content = findViewById(R.id.content);
    nav = findViewById(R.id.bottom_nav); scroll = findViewById(R.id.main_scroll);
    render();
    consumeNotification(getIntent());
    if (store.loadFailed) new AlertDialog.Builder(this).setTitle("Chưa đọc được dữ liệu cục bộ")
        .setMessage("Dữ liệu cũ được giữ nguyên. Vào phần giới thiệu để chủ động khôi phục dữ liệu mẫu nếu muốn.")
        .setPositiveButton("Đã hiểu", null).show();
  }

  @Override protected void onStart() {
    super.onStart(); ServerConfig.prefs(this).registerOnSharedPreferenceChangeListener(syncListener);
  }
  @Override protected void onStop() { ServerConfig.prefs(this).unregisterOnSharedPreferenceChangeListener(syncListener); super.onStop(); }
  @Override protected void onResume() {
    super.onResume(); if (content != null) { store = new MonitorStore(this); render(); }
  }
  @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); consumeNotification(intent); }
  private void consumeNotification(Intent intent) {
    String id = intent.getStringExtra(IncidentNotifications.EXTRA_INCIDENT); if (id == null) return;
    String base = intent.getStringExtra(IncidentNotifications.EXTRA_SERVER);
    intent.removeExtra(IncidentNotifications.EXTRA_INCIDENT); intent.removeExtra(IncidentNotifications.EXTRA_SERVER);
    if (base != null && !base.equals(ServerConfig.url(this))) { toast("Thông báo thuộc server khác; chọn lại cấu hình server trước khi mở"); return; }
    openRemoteIncident(id);
  }
  private void openRemoteIncident(String id) {
    store = new MonitorStore(this);
    Incident cached = store.incident(id);
    if (cached == null) {
      final ServerClient api = new ServerClient(this); toast("Đang tải chi tiết sự cố từ server…");
      new Thread(() -> {
        try { Incident i = api.get(id); runOnUiThread(() -> {
          if (isDestroyed() || !api.isCurrent(this)) return;
          store = new MonitorStore(this); store.upsertRemote(i, !ServerConfig.inbox(this)); showNotificationIncident(id);
        }); } catch (Exception error) { runOnUiThread(() -> { if (!isDestroyed()) new AlertDialog.Builder(this).setTitle("Chưa tải được sự cố")
            .setMessage("Kiểm tra kết nối, token hoặc quyền xem sự cố rồi mở lại từ hộp thư. " + error.getMessage()).setPositiveButton("Đã hiểu", null).show(); }); }
      }, "loglens-notification-detail").start(); return;
    }
    if (!cached.remoteBaseUrl.isEmpty() && !cached.remoteBaseUrl.equals(ServerConfig.url(this))) { toast("Sự cố thuộc server khác"); return; }
    showNotificationIncident(id);
  }
  private void showNotificationIncident(String id) {
    store.readIncidentAlerts(id); getSystemService(NotificationManager.class).cancel(id, 0);
    syncReadFlags();
    if (!id.equals(detailId)) { noteDraft = ""; noteId = java.util.UUID.randomUUID().toString(); }
    tab = 3; detailId = id; render(); scroll.scrollTo(0, 0);
  }

  @Override protected void onSaveInstanceState(Bundle out) {
    out.putInt("tab", tab); out.putString("environment", environment); out.putString("severity", severity);
    out.putString("status", status); out.putString("query", query); out.putString("detailId", detailId);
    out.putString("logInput", LogAnalyzer.redact(logInput)); out.putString("inputService", inputService);
    out.putString("inputEnvironment", inputEnvironment); out.putBoolean("analyzed", analysis != null);
    out.putString("sourceFilter", sourceFilter); out.putString("serviceFilter", serviceFilter); out.putLong("chartWindow", chartWindow);
    out.putLong("listStart", listStart); out.putLong("listEnd", listEnd);
    out.putString("projectFilter", projectFilter); out.putString("inputProject", inputProject); out.putString("inputAuthor", LogAnalyzer.redact(inputAuthor));
    out.putString("demoProject", demoProject); out.putLong("listWindow", listWindow);
    out.putString("noteActor", LogAnalyzer.redact(noteActor)); out.putString("noteDraft", LogAnalyzer.redact(noteDraft)); out.putString("noteId", noteId);
    super.onSaveInstanceState(out);
  }

  private void hideKeyboard() {
    View focus = getCurrentFocus();
    if (focus != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
        .hideSoftInputFromWindow(focus.getWindowToken(), 0);
  }

  private void switchTab(int next) {
    hideKeyboard(); tab = next; detailId = null; rawExpanded = false; render(); scroll.scrollTo(0, 0);
  }

  private void render() { buildHeader(); buildNav(); renderBody(); }

  private void buildHeader() {
    header.removeAllViews();
    LinearLayout top = row(this); top.setPadding(dp(this, 20), dp(this, 12), dp(this, 18), dp(this, 12));
    ImageView logo = new ImageView(this); logo.setImageResource(R.drawable.ic_loglens);
    top.addView(logo, lp(this, 35, 35));
    LinearLayout brand = column(this); brand.setPadding(dp(this, 10), 0, 0, 0);
    brand.addView(text(this, "LogLensApp", 23, INK, true)); brand.addView(label(this, "PTDV · LOG INTELLIGENCE"));
    top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
    TextView demo = pill(this, ServerConfig.active(this) ? "● SERVER" : "● DEMO", GREEN, 0xFFE5F5F0);
    demo.setMinHeight(dp(this, 40)); demo.setGravity(Gravity.CENTER);
    demo.setOnClickListener(v -> about()); demo.setContentDescription("Thông tin bản demo LogLensApp");
    top.addView(demo); header.addView(top);
    View line = new View(this); line.setBackgroundColor(LINE); header.addView(line, lp(this, -1, 1));
  }

  private void buildNav() {
    nav.removeAllViews();
    for (int n = 0; n < TABS.length; n++) {
      final int next = n; LinearLayout item = column(this); item.setGravity(Gravity.CENTER);
      item.setOnClickListener(v -> switchTab(next)); item.setContentDescription(TABS[n]); item.setFocusable(true);
      ImageView icon = new ImageView(this); icon.setImageResource(ICONS[n]);
      icon.setColorFilter(tab == n ? BRAND : MUTED); item.addView(icon, lp(this, 23, 23)); gap(item, 5);
      String title = TABS[n] + (n == 3 && store.unread() > 0 ? " · " + store.unread() : "");
      TextView caption = text(this, title, 10, tab == n ? BRAND : MUTED, tab == n);
      caption.setGravity(Gravity.CENTER); item.addView(caption);
      nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
    }
  }

  private void renderBody() {
    content.removeAllViews(); content.setPadding(dp(this, 18), dp(this, 20), dp(this, 18), dp(this, 26));
    if (detailId != null) { detail(); return; }
    switch (tab) {
      case 0: overview(); break;
      case 1: incidents(); break;
      case 2: analyzeScreen(); break;
      case 4: insights(); break;
      default: alerts(); break;
    }
  }

  private void title(String eyebrow, String heading, String subtitle) {
    content.addView(label(this, eyebrow)); gap(content, 6);
    content.addView(text(this, heading, 27, INK, true)); gap(content, 5);
    content.addView(muted(this, subtitle)); gap(content, 19);
  }

  private void section(String heading, String action, Runnable click) {
    LinearLayout line = row(this); line.setPadding(0, dp(this, 8), 0, dp(this, 12));
    line.addView(text(this, heading, 17, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
    if (action != null) {
      TextView link = text(this, action, 11, BRAND, true); link.setMinHeight(dp(this, 42));
      link.setGravity(Gravity.CENTER); link.setOnClickListener(v -> click.run()); line.addView(link);
    }
    content.addView(line);
  }

  private void environmentFilter() {
    chips(content, new String[]{"Tất cả", "Production", "Test"}, environment, value -> {
      environment = value; renderBody();
    }); gap(content, 16);
  }

  private interface Choice { void select(String value); }
  private void chips(LinearLayout parent, String[] values, String selected, Choice action) {
    HorizontalScrollView sc = new HorizontalScrollView(this); sc.setHorizontalScrollBarEnabled(false);
    LinearLayout bar = row(this);
    for (String value : values) {
      TextView chip = button(this, value, value.equals(selected), () -> action.select(value));
      chip.setTextSize(11); chip.setMinHeight(dp(this, 40));
      LinearLayout.LayoutParams p = lp(this, -2, -2); p.rightMargin = dp(this, 7); bar.addView(chip, p);
    }
    sc.addView(bar); parent.addView(sc, lp(this, -1, -2));
  }

  private List<Incident> environmentRows() {
    List<Incident> result = new ArrayList<>();
    for (Incident i : store.incidents()) if ((environment.equals("Tất cả") || i.environment.equals(environment)) && ProjectCatalog.matches(i, projectFilter)) result.add(i);
    return result;
  }

  private void overview() {
    title("WORKSPACE / VẬN HÀNH", "Nhìn rõ mọi sự cố.", "Theo dõi lỗi tập trung, chủ động hướng xử lý.");
    LinearLayout project = row(this); picker(project, "Dự án", projectFilter, projectChoices(true), v -> { projectFilter = v; renderBody(); }); content.addView(project); gap(content, 10);
    environmentFilter();
    List<Incident> rows = environmentRows(); int open = 0, critical = 0, volume = 0;
    for (Incident i : rows) { volume += i.occurrences; if (i.open()) { open++; if (i.critical()) critical++; } }
    LinearLayout metrics = row(this);
    metric(metrics, Integer.toString(open), "Nhóm lỗi đang mở", "Trong bộ dữ liệu hiện tại", BRAND);
    metric(metrics, Integer.toString(critical), "Nghiêm trọng", "Cần ưu tiên kiểm tra", RED);
    content.addView(metrics); gap(content, 14);
    LinearLayout hero = column(this); pad(hero, 20);
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFF242B57, 0xFF5552A9});
    bg.setCornerRadius(dp(this, 19)); hero.setBackground(bg);
    hero.addView(pill(this, "✦  PHÂN TÍCH THÔNG MINH", 0xFFE2DEFF, 0xFF444474)); gap(hero, 15);
    hero.addView(text(this, "Từ exception đến\nhướng xử lý rõ ràng.", 23, WHITE, true)); gap(hero, 9);
    hero.addView(text(this, "Đọc stack trace · Diễn giải tiếng Việt\nĐịnh vị code · Kết nối đúng nhóm Dev", 12, 0xFFD8DDF4, false));
    gap(hero, 18); TextView cta = button(this, ServerConfig.active(this) ? "Xem chẩn đoán mới  →" : "Kết nối server nhận lỗi  →", false, () -> switchTab(3));
    round(cta, WHITE, 11, false); hero.addView(cta, lp(this, -1, -2)); gap(hero, 10);
    hero.addView(text(this, getString(R.string.demo_notice), 10, 0xFFD8DDF4, false)); addCard(content, hero);
    LinearLayout activity = card(this); LinearLayout stat = row(this);
    stat.addView(text(this, "Phân bố lượt lỗi", 15, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
    stat.addView(pill(this, volume + " lượt", BRAND, SOFT)); activity.addView(stat); gap(activity, 17);
    activity.addView(new SeverityChart(this, rows), lp(this, -1, 100)); gap(activity, 9);
    activity.addView(muted(this, "Số lượt trong các nhóm lỗi đã lưu; không phải số liệu realtime.")); gap(activity, 12);
    activity.addView(button(this, "Xem biểu đồ theo thời gian →", false, () -> switchTab(4))); addCard(content, activity);
    section("Ưu tiên xử lý", "Tất cả →", () -> switchTab(1));
    List<Incident> priority = new ArrayList<>(); for (Incident i : rows) if (i.open()) priority.add(i);
    priority.sort((a, b) -> Integer.compare(rank(a), rank(b)));
    if (priority.isEmpty()) empty("Chưa có sự cố đang mở", "Nhập log để thử phân tích và theo dõi.");
    for (int n = 0; n < Math.min(3, priority.size()); n++) incidentCard(priority.get(n));
    section("Hệ thống theo dõi", null, null); LinearLayout systems = card(this);
    java.util.Set<String> systemsToShow = new java.util.LinkedHashSet<>();
    java.util.Collections.addAll(systemsToShow, DemoData.SERVICES);
    for (Incident i : rows) systemsToShow.add(i.service);
    int systemIndex = 0;
    for (String name : systemsToShow) {
      int pending = 0;
      for (Incident i : rows) if (i.service.equals(name) && i.open()) pending++;
      systemRow(systems, name, pending); if (++systemIndex < systemsToShow.size()) divider(systems);
    }
    systems.addView(muted(this, "Trạng thái suy ra từ lỗi mẫu / log đã nhập; chưa đo health check.")); addCard(content, systems);
  }

  private void picker(LinearLayout parent, String title, String current, String[] values, Choice action) {
    TextView b = button(this, title + ": " + current + " ▾", false, () -> new AlertDialog.Builder(this)
        .setTitle(title).setItems(values, (d, n) -> action.select(values[n])).show());
    b.setTextSize(11); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
    if (parent.getChildCount() > 0) p.leftMargin = dp(this, 6); parent.addView(b, p);
  }

  private String[] projectChoices(boolean all) {
    java.util.Set<String> values = new java.util.LinkedHashSet<>();
    if (all) values.add("Tất cả"); java.util.Collections.addAll(values, ProjectCatalog.PROJECTS);
    try {
      org.json.JSONArray projects = new org.json.JSONArray(ServerConfig.prefs(this).getString("projectsCache", "[]"));
      for (int n = 0; n < projects.length(); n++) values.add(projects.getString(n));
    } catch (org.json.JSONException ignored) { /* The static catalog remains available offline. */ }
    for (Incident i : store.incidents()) if (!ProjectCatalog.normalize(i.project).isEmpty()) values.add(ProjectCatalog.display(i));
    values.add(ProjectCatalog.UNKNOWN); return values.toArray(new String[0]);
  }

  private String rangeLabel() {
    if (listWindow == 0) return "Tất cả";
    if (listWindow < 0) return "Tùy chọn";
    return listWindow == IncidentAnalytics.HOUR ? "1 giờ" : listWindow == 24 * IncidentAnalytics.HOUR ? "24 giờ" : "7 ngày";
  }
  private long rangeStart(long now) { return listWindow > 0 ? now - listWindow : listStart; }
  private long rangeEnd(long now) { return listWindow > 0 ? now : listEnd; }
  private void chooseListTime() {
    new AlertDialog.Builder(this).setTitle("Lọc thời gian phát sinh / ghi nhận")
        .setItems(new String[]{"Tất cả thời gian", "1 giờ vừa qua", "24 giờ vừa qua", "7 ngày vừa qua", "Chọn khoảng ngày giờ…"}, (d, n) -> {
          if (n < 4) { listWindow = new long[]{0, IncidentAnalytics.HOUR, 24 * IncidentAnalytics.HOUR, 7 * 24 * IncidentAnalytics.HOUR}[n]; listStart = listEnd = 0; renderBody(); return; }
          long now = System.currentTimeMillis();
          pickDateTime("Từ ngày giờ", listStart > 0 ? listStart : now - 24 * IncidentAnalytics.HOUR, from ->
              pickDateTime("Đến ngày giờ", listEnd > 0 ? listEnd : now, until -> {
                long end = until + 59999;
                if (from > end) { toast("Thời gian kết thúc phải sau thời gian bắt đầu"); return; }
                listWindow = -1; listStart = from; listEnd = end; renderBody();
              }));
        }).setNegativeButton("Hủy", null).show();
  }
  private void pickDateTime(String title, long initial, java.util.function.LongConsumer done) {
    Calendar value = Calendar.getInstance(); value.setTimeInMillis(initial);
    DatePickerDialog dateDialog = new DatePickerDialog(this, (view, year, month, day) -> {
      TimePickerDialog timeDialog = new TimePickerDialog(this, (clock, hour, minute) -> {
        Calendar result = Calendar.getInstance(); result.clear(); result.set(year, month, day, hour, minute); done.accept(result.getTimeInMillis());
      }, value.get(Calendar.HOUR_OF_DAY), value.get(Calendar.MINUTE), true);
      timeDialog.setTitle(title); timeDialog.show();
    }, value.get(Calendar.YEAR), value.get(Calendar.MONTH), value.get(Calendar.DAY_OF_MONTH));
    dateDialog.setTitle(title); dateDialog.show();
  }
  private void resetListFilters() {
    query = ""; environment = severity = status = sourceFilter = serviceFilter = projectFilter = "Tất cả";
    listWindow = listStart = listEnd = 0; renderBody();
  }

  private void insights() {
    title("ERROR ANALYTICS", "Nhịp lỗi hệ thống", "Đếm lượt có thời điểm ghi nhận. Chạm cột để xem từng khoảng.");
    LinearLayout project = row(this); picker(project, "Dự án", projectFilter, projectChoices(true), v -> { projectFilter = v; renderBody(); }); content.addView(project); gap(content, 10);
    String selected = chartWindow == IncidentAnalytics.HOUR ? "1 giờ" : chartWindow == 7 * 24 * IncidentAnalytics.HOUR ? "7 ngày" : "24 giờ";
    chips(content, new String[]{"1 giờ", "24 giờ", "7 ngày"}, selected, value -> {
      chartWindow = (value.equals("1 giờ") ? 1 : value.equals("7 ngày") ? 7 * 24 : 24) * IncidentAnalytics.HOUR; renderBody();
    }); gap(content, 10);
    LinearLayout first = row(this);
    picker(first, "Nguồn", sourceFilter, new String[]{"Tất cả", IncidentAnalytics.REAL, IncidentAnalytics.DEMO, IncidentAnalytics.MANUAL}, v -> { sourceFilter = v; renderBody(); });
    picker(first, "Môi trường", environment, new String[]{"Tất cả", "Production", "Test"}, v -> { environment = v; renderBody(); });
    content.addView(first); gap(content, 8);
    java.util.Set<String> services = new java.util.TreeSet<>(); for (Incident i : store.incidents()) services.add(i.service);
    List<String> choices = new ArrayList<>(); choices.add("Tất cả"); choices.addAll(services);
    LinearLayout second = row(this);
    picker(second, "Hệ thống", serviceFilter, choices.toArray(new String[0]), v -> { serviceFilter = v; renderBody(); });
    picker(second, "Mức độ", severity, new String[]{"Tất cả", "Nghiêm trọng", "Cao", "Trung bình"}, v -> { severity = v; renderBody(); });
    content.addView(second); gap(content, 14);
    IncidentAnalytics.Result data = IncidentAnalytics.calculate(store.incidents(), System.currentTimeMillis(), chartWindow, environment, severity, serviceFilter, sourceFilter, projectFilter);
    LinearLayout metrics = row(this);
    metric(metrics, Long.toString(data.total), "Lượt có thời điểm", "Trong " + selected + " vừa qua", BRAND);
    metric(metrics, Integer.toString(data.groups), "Nhóm lỗi phát sinh", "Theo bộ lọc hiện tại", RED);
    content.addView(metrics); gap(content, 14);
    LinearLayout chart = card(this); chart.addView(text(this, "Lượt lỗi theo thời gian", 16, INK, true)); gap(chart, 6);
    chart.addView(muted(this, sourceFilter + " · mỗi cột " + (data.width / 60000 < 60 ? data.width / 60000 + " phút" : data.width / IncidentAnalytics.HOUR + " giờ")));
    TextView selection = muted(this, date(data.start) + " → " + date(data.end));
    final long[] bounds = {data.start, data.end};
    chart.addView(new TimeChart(this, data, bucket -> {
      bounds[0] = data.start + bucket * data.width;
      bounds[1] = bucket == data.buckets.length - 1 ? data.end : bounds[0] + data.width - 1;
      selection.setText(getString(R.string.chart_selection, date(bounds[0]), date(bounds[1]), data.buckets[bucket]));
    }), lp(this, -1, 178));
    gap(chart, 8); chart.addView(selection); gap(chart, 10);
    chart.addView(button(this, "Xem sự cố trong khoảng đã chọn →", false, () -> openAnalyticsList(serviceFilter, bounds[0], bounds[1])));
    addCard(content, chart);
    if (data.total == 0) empty("Chưa có lượt lỗi trong khoảng này", "Thử đổi nguồn / thời gian, nhập log hoặc tạo sự cố thử trong Cảnh báo.");
    section("Theo từng hệ thống", null, null);
    for (java.util.Map.Entry<String, Long> e : data.services.entrySet()) {
      LinearLayout c = card(this); LinearLayout line = row(this);
      line.addView(text(this, e.getKey(), 13, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
      line.addView(pill(this, e.getValue() + " lượt →", BRAND, SOFT)); c.addView(line); gap(c, 12);
      android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
      bar.setMax(1000); bar.setProgress((int) (1000 * e.getValue() / Math.max(1, data.total)));
      bar.setProgressTintList(android.content.res.ColorStateList.valueOf(BRAND)); c.addView(bar, lp(this, -1, 8));
      c.setOnClickListener(v -> openAnalyticsList(e.getKey(), data.start, data.end)); c.setFocusable(true);
      c.setContentDescription(e.getKey() + ", " + e.getValue() + " lượt, xem sự cố"); addCard(content, c);
    }
    LinearLayout coverage = card(this); coverage.addView(muted(this,
        "Dùng thời gian phát sinh do máy nguồn gửi; khi thiếu, dùng thời gian nhận / lưu log. Nguồn Mẫu / thử có thời gian mô phỏng. Giữ tối đa 256 lượt gần nhất mỗi nhóm."
        + (data.missing > 0 ? "\n" + data.missing + " lượt tổng cộng thiếu thời điểm chi tiết (dữ liệu cũ / vượt giới hạn), không đưa vào biểu đồ; chưa biết chúng thuộc khoảng nào." : "")
        + "\nSố trên thẻ sự cố là tổng tích lũy; số biểu đồ là các lượt trong khoảng đang chọn.")); addCard(content, coverage);
  }

  private void openAnalyticsList(String service, long start, long end) {
    serviceFilter = service; listStart = start; listEnd = end; listWindow = -1; query = ""; status = "Tất cả"; switchTab(1);
  }

  private int rank(Incident i) { return i.critical() ? 0 : i.analysis.severity.equals("Cao") ? 1 : 2; }
  private void metric(LinearLayout parent, String number, String label, String note, int color) {
    LinearLayout c = card(this); c.addView(text(this, number, 31, color, true)); gap(c, 5);
    c.addView(text(this, label, 12, INK, true)); gap(c, 4); c.addView(text(this, note, 10, MUTED, false));
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
    if (parent.getChildCount() == 0) p.rightMargin = dp(this, 10); parent.addView(c, p);
  }
  private void systemRow(LinearLayout parent, String name, int pending) {
    LinearLayout r = row(this); r.setPadding(0, dp(this, 11), 0, dp(this, 11));
    TextView dot = text(this, "●", 13, pending > 0 ? AMBER : GREEN, true); r.addView(dot, lp(this, 24, -2));
    r.addView(text(this, name, 12, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
    r.addView(text(this, pending > 0 ? pending + " lỗi mở" : "Không có lỗi mở", 10, pending > 0 ? AMBER : GREEN, false));
    r.setOnClickListener(v -> { tab = 1; query = ""; serviceFilter = name; sourceFilter = "Tất cả"; listWindow = listStart = listEnd = 0;
      severity = "Tất cả"; status = "Tất cả"; render(); scroll.scrollTo(0, 0); }); parent.addView(r);
  }

  private void incidents() {
    title("INCIDENT INBOX", "Sự cố hệ thống", "Gom lỗi trùng. Giữ ngữ cảnh. Ưu tiên đúng việc.");
    LinearLayout filters = row(this); picker(filters, "Dự án", projectFilter, projectChoices(true), v -> { projectFilter = v; renderBody(); });
    TextView time = button(this, "Thời gian: " + rangeLabel() + " ▾", false, this::chooseListTime); time.setTextSize(11);
    LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1); tp.leftMargin = dp(this, 6); filters.addView(time, tp);
    content.addView(filters); gap(content, 12);
    EditText search = input(this, "Tìm lỗi, class, người code hoặc máy nguồn…", query, false);
    search.setContentDescription("Tìm kiếm sự cố"); content.addView(search, lp(this, -1, 49)); gap(content, 12);
    LinearLayout results = column(this);
    search.addTextChangedListener(watcher(value -> { query = value; drawIncidents(results); }));
    content.addView(button(this, "Môi trường · Mức độ · Trạng thái ▾", false, this::secondaryFilters), lp(this, -1, -2)); gap(content, 10);
    if (!environment.equals("Tất cả") || !severity.equals("Tất cả") || !status.equals("Tất cả")) {
      content.addView(muted(this, environment + " · " + severity + " · " + status)); gap(content, 8);
    }
    content.addView(results); drawIncidents(results);
    if (!sourceFilter.equals("Tất cả") || !serviceFilter.equals("Tất cả") || !projectFilter.equals("Tất cả") || listWindow != 0) {
      long now = System.currentTimeMillis();
      LinearLayout context = column(this); LinearLayout line = row(this);
      line.addView(muted(this, "Bộ lọc đang dùng · " + projectFilter + (serviceFilter.equals("Tất cả") ? "" : " · " + serviceFilter)
          + (sourceFilter.equals("Tất cả") ? "" : " · " + sourceFilter)), new LinearLayout.LayoutParams(0, -2, 1));
      TextView reset = text(this, "Đặt lại toàn bộ bộ lọc", 10, BRAND, true); reset.setMinHeight(dp(this, 40)); reset.setGravity(Gravity.CENTER);
      reset.setOnClickListener(v -> resetListFilters()); line.addView(reset); context.addView(line);
      if (listWindow != 0) context.addView(text(this, date(rangeStart(now)) + " → " + date(rangeEnd(now)), 11, MUTED, false)); gap(context, 12);
      content.addView(context, content.indexOfChild(results));
    }
  }
  private android.widget.Spinner filterSpinner(LinearLayout form, String title, String[] values, String selected) {
    form.addView(label(this, title)); gap(form, 5);
    android.widget.Spinner spinner = new android.widget.Spinner(this);
    spinner.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, values));
    for (int n = 0; n < values.length; n++) if (values[n].equals(selected)) spinner.setSelection(n);
    spinner.setContentDescription(title); form.addView(spinner, lp(this, -1, 48)); gap(form, 12); return spinner;
  }
  private void secondaryFilters() {
    LinearLayout form = column(this); pad(form, 20);
    android.widget.Spinner env = filterSpinner(form, "Môi trường", new String[]{"Tất cả", "Production", "Test"}, environment);
    android.widget.Spinner level = filterSpinner(form, "Mức độ", new String[]{"Tất cả", "Nghiêm trọng", "Cao", "Trung bình"}, severity);
    android.widget.Spinner state = filterSpinner(form, "Trạng thái", new String[]{"Tất cả", "Mới", "Đang xử lý", "Đã xử lý"}, status);
    new AlertDialog.Builder(this).setTitle("Bộ lọc sự cố").setView(form).setNegativeButton("Hủy", null)
        .setPositiveButton("Áp dụng", (d, w) -> { environment = env.getSelectedItem().toString(); severity = level.getSelectedItem().toString(); status = state.getSelectedItem().toString(); renderBody(); }).show();
  }
  private void drawIncidents(LinearLayout target) {
    target.removeAllViews(); String keyword = query.trim().toLowerCase(Locale.ROOT); List<Incident> filtered = new ArrayList<>();
    long now = System.currentTimeMillis(), start = rangeStart(now), end = rangeEnd(now);
    for (Incident i : environmentRows()) {
      String searchable = (i.id + " " + i.service + " " + ProjectCatalog.display(i) + " " + ProjectCatalog.author(i) + " " + i.sourceHost + " " + i.analysis.exception + " " + i.analysis.location()).toLowerCase(Locale.ROOT);
      if (IncidentAnalytics.matches(i, environment, severity, serviceFilter, sourceFilter)
          && (listWindow == 0 || ProjectCatalog.inRange(i, start, end))
          && (status.equals("Tất cả") || i.status.equals(status)) && searchable.contains(keyword)) filtered.add(i);
    }
    target.addView(muted(this, filtered.size() + " nhóm lỗi · Theo thời gian phát sinh / ghi nhận mới nhất")); gap(target, 12);
    for (Incident i : filtered) incidentCard(target, i);
    if (filtered.isEmpty()) {
      LinearLayout c = card(this); c.addView(text(this, "Không tìm thấy sự cố", 17, INK, true)); gap(c, 8);
      c.addView(muted(this, "Thử từ khóa khác hoặc đặt lại bộ lọc.")); gap(c, 14);
      c.addView(button(this, "Đặt lại bộ lọc", false, this::resetListFilters)); addCard(target, c);
    }
  }
  private void incidentCard(Incident i) { incidentCard(content, i); }
  private void incidentCard(LinearLayout parent, Incident i) {
    LinearLayout c = card(this); LinearLayout tags = row(this);
    tags.addView(pill(this, i.analysis.severity, severityColor(i.analysis.severity), severityFill(i.analysis.severity)));
    tags.addView(text(this, "  " + i.environment.toUpperCase(Locale.ROOT), 9,
        i.environment.equals("Production") ? AMBER : MUTED, true), new LinearLayout.LayoutParams(0, -2, 1));
    tags.addView(text(this, "↗", 19, MUTED, false)); c.addView(tags); gap(c, 12);
    c.addView(text(this, shortException(i.analysis.exception), 17, INK, true)); gap(c, 5);
    c.addView(text(this, ProjectCatalog.display(i) + " · " + i.service, 12, BRAND, true)); gap(c, 7);
    c.addView(text(this, "Người code: " + ProjectCatalog.author(i), 11, INK, false)); gap(c, 5);
    c.addView(muted(this, "Gần nhất: " + date(ProjectCatalog.eventTime(i)))); gap(c, 5);
    c.addView(text(this, IncidentAnalytics.source(i), 10, MUTED, false)); gap(c, 5);
    TextView summary = muted(this, i.analysis.summary); summary.setMaxLines(2); c.addView(summary); gap(c, 13);
    LinearLayout meta = row(this);
    meta.addView(text(this, "● " + i.status, 10, i.open() ? MUTED : GREEN, true), new LinearLayout.LayoutParams(0, -2, 1));
    meta.addView(text(this, i.occurrences + " lượt  ·  " + relative(i.lastSeen), 10, MUTED, false)); c.addView(meta);
    c.setOnClickListener(v -> openIncident(i.id)); c.setFocusable(true);
    c.setContentDescription(i.id + ", " + ProjectCatalog.display(i) + ", " + i.service + ", " + i.analysis.exception + ", " + i.status); addCard(parent, c);
  }
  private void openIncident(String id) { hideKeyboard();
    if (!id.equals(detailId)) { noteDraft = ""; noteId = java.util.UUID.randomUUID().toString(); }
    detailId = id; rawExpanded = false; renderBody(); scroll.scrollTo(0, 0); }

  private void detail() {
    Incident i = store.incident(detailId); if (i == null) { detailId = null; renderBody(); return; }
    LogAnalyzer.Analysis a = i.analysis;
    TextView back = text(this, "←  Quay lại", 13, BRAND, true); back.setMinHeight(dp(this, 45));
    back.setOnClickListener(v -> { detailId = null; renderBody(); scroll.scrollTo(0, 0); }); content.addView(back);
    content.addView(label(this, i.id + " / " + i.source.toUpperCase(Locale.ROOT))); gap(content, 9);
    content.addView(text(this, shortException(a.exception), 26, INK, true)); gap(content, 12);
    LinearLayout badges = row(this); badges.addView(pill(this, a.severity, severityColor(a.severity), severityFill(a.severity)));
    TextView env = pill(this, i.environment, BRAND, SOFT); LinearLayout.LayoutParams ep = lp(this, -2, -2); ep.leftMargin = dp(this, 7);
    badges.addView(env, ep); content.addView(badges); gap(content, 15);
    LinearLayout service = card(this); service.addView(text(this, i.service, 17, INK, true)); gap(service, 6);
    service.addView(pill(this, "DỰ ÁN · " + ProjectCatalog.display(i), BRAND, SOFT)); gap(service, 10);
    service.addView(text(this, "Người code: " + ProjectCatalog.author(i), 14, INK, true)); gap(service, 5);
    service.addView(muted(this, "DEMO".equals(i.codeAuthorSource) ? "Tên minh họa trong dữ liệu mẫu / thử."
        : "PRODUCER".equals(i.codeAuthorSource) ? "Tên do hệ thống gửi log cung cấp; chưa đối chiếu Git."
        : "MANUAL".equals(i.codeAuthorSource) ? "Tên do người nhập log cung cấp; chưa đối chiếu Git."
        : "Chưa có metadata tác giả; không suy đoán người code từ exception.")); gap(service, 9);
    service.addView(muted(this, "Máy nguồn: " + (i.sourceHost.isEmpty() ? ProjectCatalog.UNKNOWN : i.sourceHost)
        + "\nPhiên bản: " + (i.release.isEmpty() ? ProjectCatalog.UNKNOWN : i.release)
        + "\nThông tin trên thuộc mẫu log nhận gần nhất của nhóm lỗi.")); gap(service, 12);
    service.addView(muted(this, i.occurrences + " lượt ghi nhận  ·  " + i.status)); gap(service, 14);
    service.addView(button(this, "Nhóm phụ trách: " + i.owner + "  ▾", false, () ->
        new AlertDialog.Builder(this).setTitle("Phân công nhóm Dev").setItems(DemoData.TEAMS, (d, n) -> {
          updateIncident(i, i.status, DemoData.TEAMS[n]);
        }).show())); addCard(content, service);
    LinearLayout interpretation = card(this); interpretation.addView(pill(this, "✦  DIỄN GIẢI TIẾNG VIỆT", BRAND, SOFT)); gap(interpretation, 13);
    interpretation.addView(text(this, a.summary, 15, INK, true)); gap(interpretation, 12);
    interpretation.addView(muted(this, i.diagnosisEngine + "\n" + (i.diagnosisNote.isEmpty() ? "Gợi ý cần được Dev xác minh" : i.diagnosisNote))); addCard(content, interpretation);
    analysisCards(a);
    LinearLayout log = card(this); log.addView(text(this, "Stack trace", 16, INK, true)); gap(log, 7);
    log.addView(muted(this, "Đã che một số mẫu token, mật khẩu và email. Kiểm tra lại trước khi chia sẻ.")); gap(log, 10);
    String shown = a.log; if (!rawExpanded && shown.length() > 420) shown = shown.substring(0, 420) + "\n…";
    log.addView(code(shown)); gap(log, 10);
    log.addView(button(this, rawExpanded ? "Thu gọn log" : "Xem toàn bộ log", false, () -> { rawExpanded = !rawExpanded; renderBody(); })); addCard(content, log);
    LinearLayout timeline = card(this); timeline.addView(text(this, "Dấu thời gian ghi nhận", 16, INK, true)); gap(timeline, 12);
    timeline.addView(muted(this, "Phát sinh tại nguồn (log nhận gần nhất): " + (i.lastOccurredAt > 0 ? date(i.lastOccurredAt) : "Nguồn chưa gửi timestamp")
        + "\nServer / máy nhận log gần nhất: " + date(i.lastReceivedAt > 0 ? i.lastReceivedAt : i.lastSeen)
        + "\nThời gian chẩn đoán: " + (!i.remoteId.isEmpty() && i.lastReceivedAt > 0 ? i.analysisDurationMs + " ms" : "Chưa ghi nhận")
        + "\nGhi nhận đầu: " + date(i.firstSeen) + "\nGhi nhận gần nhất: " + date(i.lastSeen)
        + "\nCập nhật gần nhất: " + date(i.updatedAt))); addCard(content, timeline);
    if (i.open()) {
      if (i.status.equals("Mới")) {
        content.addView(button(this, "Nhận xử lý", true, () -> updateIncident(i, "Đang xử lý", i.owner))); gap(content, 10);
      }
      content.addView(button(this, "✓  Đánh dấu đã xử lý", false, () -> {
        updateIncident(i, "Đã xử lý", i.owner);
      }));
    } else content.addView(button(this, "Mở lại sự cố", false, () -> updateIncident(i, "Mới", i.owner)));
    gap(content, 16); notes(i);
    gap(content, 10); content.addView(button(this, "Tạo cảnh báo demo cho nhóm Dev", true, () -> {
      MonitorStore.Alert notice = store.createAlert(i); buildNav(); showAlert(notice);
    })); gap(content, 10); content.addView(button(this, "Chia sẻ bản phân tích…", false, () -> {
      Intent send = new Intent(Intent.ACTION_SEND); send.setType("text/plain");
      send.putExtra(Intent.EXTRA_TEXT, store.report(i)); startActivity(Intent.createChooser(send, "Chia sẻ bản phân tích"));
    }));
  }

  private void analysisCards(LogAnalyzer.Analysis a) {
    LinearLayout location = card(this); location.addView(label(this, "VỊ TRÍ CODE LIÊN QUAN")); gap(location, 12);
    location.addView(code(a.location())); gap(location, 10); location.addView(muted(this, a.evidence));
    if (!a.className.isEmpty()) {
      gap(location, 10); location.addView(button(this, "Sao chép vị trí", false, () -> {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Code location", a.location()));
        toast("Đã sao chép vị trí code");
      }));
    }
    addCard(content, location);
    LinearLayout cause = card(this); cause.addView(text(this, "Nguyên nhân cần kiểm tra", 16, INK, true)); gap(cause, 10);
    cause.addView(text(this, a.cause, 13, MUTED, false)); gap(cause, 18); cause.addView(label(this, "GỢI Ý CHO NHÓM DEV"));
    for (int n = 0; n < a.steps.size(); n++) {
      gap(cause, 12); LinearLayout r = row(this); r.setGravity(Gravity.TOP); r.addView(pill(this, Integer.toString(n + 1), BRAND, SOFT));
      TextView step = text(this, a.steps.get(n), 13, INK, false); step.setPadding(dp(this, 10), dp(this, 2), 0, 0);
      r.addView(step, new LinearLayout.LayoutParams(0, -2, 1)); cause.addView(r);
    }
    addCard(content, cause);
  }
  private TextView code(String value) {
    TextView c = text(this, value, 11, 0xFFE3EAFB, false); c.setTypeface(Typeface.MONOSPACE);
    pad(c, 13); round(c, 0xFF202B43, 11, false); c.setTextIsSelectable(true); return c;
  }

  private void analyzeScreen() {
    title("LOG WORKBENCH", "Hiểu lỗi, bớt mò mẫm.", "Dán exception hoặc nhập file .log / .txt để bắt đầu.");
    LinearLayout note = card(this); note.addView(pill(this, "✦  CHẾ ĐỘ DEMO", BRAND, SOFT)); gap(note, 10);
    note.addView(muted(this, "Công cụ phân tích thủ công bằng quy tắc. Luồng tự nhận exception → chẩn đoán server → noti được bật tại tab Cảnh báo.")); addCard(content, note);
    LinearLayout form = card(this); form.addView(label(this, "NGỮ CẢNH SỰ CỐ")); gap(form, 12);
    LinearLayout project = row(this); picker(project, "Dự án của log", inputProject.isEmpty() ? ProjectCatalog.UNKNOWN : inputProject, projectChoices(false), v -> {
      inputProject = v.equals(ProjectCatalog.UNKNOWN) ? "" : v; renderBody();
    }); form.addView(project); gap(form, 10);
    EditText author = input(this, "Người code (nếu biết)", inputAuthor, false); author.setContentDescription("Người code log nhập tay");
    author.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)}); author.addTextChangedListener(watcher(v -> inputAuthor = v)); form.addView(author); gap(form, 10);
    EditText service = input(this, "Tên hệ thống / service", inputService, false);
    service.setContentDescription("Tên hệ thống"); service.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
    service.addTextChangedListener(watcher(value -> inputService = value)); form.addView(service, lp(this, -1, 49)); gap(form, 12);
    chips(form, new String[]{"Test", "Production"}, inputEnvironment, value -> { inputEnvironment = value; renderBody(); }); gap(form, 18);
    form.addView(label(this, "EXCEPTION & STACK TRACE")); gap(form, 10);
    EditText input = input(this, "java.lang.NullPointerException: …\n    at vn.ptdv.service.Example.run(Example.java:42)", logInput, true);
    input.setContentDescription("Nội dung log"); input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_LOG_BYTES)});
    input.addTextChangedListener(watcher(value -> {
      logInput = value;
      if (analysis != null) {
        analysis = null;
        int formIndex = content.indexOfChild(form);
        if (formIndex >= 0) while (content.getChildCount() > formIndex + 1) content.removeViewAt(content.getChildCount() - 1);
      }
    })); form.addView(input, lp(this, -1, 220)); gap(form, 12);
    LinearLayout tools = row(this); addHalf(tools, button(this, "Dùng log mẫu", false, this::chooseSample));
    addHalf(tools, button(this, "Nhập file log", false, () -> {
      Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT); pick.addCategory(Intent.CATEGORY_OPENABLE); pick.setType("*/*");
      startActivityForResult(pick, IMPORT_LOG);
    })); form.addView(tools); gap(form, 12);
    form.addView(muted(this, "Một stack trace / lần · Tối đa 64 KB · Lưu cục bộ, có che một số mẫu dữ liệu nhạy cảm")); gap(form, 16);
    form.addView(button(this, "✦  Phân tích log", true, () -> {
      hideKeyboard();
      if (logInput.trim().isEmpty()) { input.setError("Nhập log trước khi phân tích"); return; }
      if (logInput.getBytes(StandardCharsets.UTF_8).length > MAX_LOG_BYTES) { input.setError("Log vượt quá 64 KB"); return; }
      if (inputService.trim().isEmpty()) { service.setError("Nhập tên hệ thống"); return; }
      analysis = LogAnalyzer.analyze(logInput); logInput = analysis.log; inputService = inputService.trim();
      renderBody(); scroll.post(() -> scroll.smoothScrollTo(0, dp(this, 540)));
    })); addCard(content, form);
    if (analysis != null) {
      LogAnalyzer.Analysis result = analysis; section("Kết quả phân tích", null, null);
      LinearLayout summary = card(this); summary.addView(text(this, shortException(result.exception), 19, INK, true)); gap(summary, 8);
      summary.addView(text(this, result.summary, 14, INK, false)); addCard(content, summary); analysisCards(result);
      if (result.recognized) content.addView(button(this, "Lưu vào danh sách sự cố", true, () -> {
        if (analysis != result) { toast("Log đã thay đổi. Phân tích lại trước khi lưu."); return; }
        if (inputService.trim().isEmpty()) { service.setError("Nhập tên hệ thống"); return; }
        if (store.loadFailed) { toast("Cần khôi phục dữ liệu cục bộ trước khi lưu"); return; }
        Incident saved = store.add(inputProject, inputAuthor, inputService.trim(), inputEnvironment, result);
        analysis = null; logInput = ""; tab = 1; detailId = saved.id; render(); scroll.scrollTo(0, 0);
        toast("Đã lưu / gom nhóm lỗi. Cảnh báo chỉ được mô phỏng cục bộ.");
      }));
    }
  }
  private void chooseSample() {
    List<Incident> samples = DemoData.incidents(); String[] labels = new String[samples.size()];
    for (int n = 0; n < labels.length; n++) labels[n] = shortException(samples.get(n).analysis.exception);
    new AlertDialog.Builder(this).setTitle("Chọn exception mẫu").setItems(labels, (d, n) -> {
      Incident selected = samples.get(n); logInput = selected.analysis.log; inputService = selected.service;
      inputProject = selected.project; inputAuthor = selected.codeAuthor;
      inputEnvironment = selected.environment; analysis = null; renderBody();
    }).show();
  }
  @Override protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != IMPORT_LOG || result != RESULT_OK || data == null || data.getData() == null) return;
    Uri uri = data.getData();
    new Thread(() -> {
      try (InputStream in = getContentResolver().openInputStream(uri); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
        if (in == null) throw new IllegalArgumentException("Không đọc được file");
        byte[] buffer = new byte[4096]; int read;
        while ((read = in.read(buffer)) != -1) {
          if (bytes.size() + read > MAX_LOG_BYTES) throw new IllegalArgumentException("File vượt quá 64 KB. Chọn một đoạn log nhỏ hơn.");
          bytes.write(buffer, 0, read);
        }
        String loaded = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        if (loaded.indexOf('\0') >= 0) throw new IllegalArgumentException("Chọn file văn bản UTF-8, không phải file nhị phân.");
        runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) {
          logInput = LogAnalyzer.redact(loaded); analysis = null; tab = 2; detailId = null; render(); toast("Đã nhập file log");
        }});
      } catch (Exception error) {
        runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) toast(error.getMessage() == null ? "Không đọc được file log" : error.getMessage()); });
      }
    }, "loglens-import").start();
  }

  private void alerts() {
    title("DEV NOTIFICATIONS", "Đúng lỗi. Đúng nhóm.", "Hộp thư cảnh báo và quy tắc định tuyến cho Dev.");
    LinearLayout rule = card(this); rule.addView(pill(this, "KÊNH NỘI BỘ · MÔ PHỎNG", BRAND, SOFT)); gap(rule, 12);
    rule.addView(text(this, "Cảnh báo có ngữ cảnh", 19, INK, true)); gap(rule, 6);
    rule.addView(muted(this, "Quy tắc bên dưới dành cho log nhập thủ công. Sự cố mới đồng bộ từ server sẽ có noti Android khi đã cấp quyền và bật phiên nhận.")); gap(rule, 15);
    toggle(rule, "Tự tạo cảnh báo demo", "Áp dụng khi lưu log mới / lỗi tái diễn", store.autoAlerts, value -> { store.autoAlerts = value; store.save(); }); divider(rule);
    toggle(rule, "Mức nghiêm trọng", "Ưu tiên cao nhất", store.criticalAlerts, value -> { store.criticalAlerts = value; store.save(); });
    toggle(rule, "Mức cao", "Lỗi có nguy cơ ảnh hưởng dịch vụ", store.highAlerts, value -> { store.highAlerts = value; store.save(); });
    section("Hộp thư · " + store.unread() + " chưa xem", "Đọc tất cả", () -> { store.markAllRead(); syncReadFlags(); render(); });
    List<MonitorStore.Alert> notices = store.alerts(); if (notices.isEmpty()) empty("Chưa có cảnh báo", "Lưu một log mức cao hoặc mở sự cố và tạo cảnh báo demo.");
    for (MonitorStore.Alert notice : notices) {
      Incident incident = store.incident(notice.incidentId); LinearLayout c = card(this);
      c.addView(pill(this, notice.read ? "Đã xem" : "●  Chưa xem", notice.read ? MUTED : BRAND, notice.read ? CANVAS : SOFT)); gap(c, 12);
      c.addView(text(this, incident == null ? notice.incidentId : shortException(incident.analysis.exception), 17, INK, true)); gap(c, 6);
      c.addView(text(this, "→ " + notice.recipient, 12, BRAND, true)); gap(c, 6);
      c.addView(muted(this, (incident == null ? "" : ProjectCatalog.display(incident) + " · " + incident.service + "\n") + date(notice.createdAt)));
      gap(c, 12); c.addView(button(this, "Mở phân tích lỗi", true, () -> openAlert(notice)));
      gap(c, 8); c.addView(button(this, "Xem nội dung cảnh báo", false, () -> showAlert(notice)));
      c.setOnClickListener(v -> openAlert(notice)); c.setContentDescription("Mở cảnh báo " + notice.incidentId); addCard(content, c);
    }
    section("Kết nối & nhận noti tự động", null, null); serverPanel(); addCard(content, rule);
    section("Định tuyến theo hệ thống", null, null); LinearLayout routes = card(this);
    routes.addView(muted(this, "payment → Dev Payment\nauth, notification → Dev Platform\norder → Dev Order\ncatalog → Dev Catalog"));
    gap(routes, 12); routes.addView(muted(this, "Có thể đổi nhóm trong chi tiết từng sự cố. Cảnh báo đã tạo giữ nguyên nội dung tại thời điểm tạo.")); addCard(content, routes);
    content.addView(button(this, "Về LogLensApp & dữ liệu mẫu", false, this::about));
  }
  private interface Toggle { void change(boolean value); }
  private void toggle(LinearLayout parent, String title, String subtitle, boolean checked, Toggle action) {
    LinearLayout line = row(this); line.setPadding(0, dp(this, 11), 0, dp(this, 11));
    LinearLayout labels = column(this); labels.addView(text(this, title, 13, INK, true)); gap(labels, 3);
    labels.addView(text(this, subtitle, 10, MUTED, false)); line.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
    Switch control = new Switch(this); control.setChecked(checked); control.setContentDescription(title);
    control.setOnCheckedChangeListener((button, value) -> action.change(value)); line.addView(control); parent.addView(line);
  }
  private void showAlert(MonitorStore.Alert notice) {
    store.markRead(notice); syncReadFlags(); buildNav(); TextView body = text(this, notice.body, 13, INK, false); pad(body, 20); body.setTextIsSelectable(true);
    ScrollView sc = new ScrollView(this); sc.addView(body);
    new AlertDialog.Builder(this).setTitle("Bản xem trước · " + notice.recipient).setView(sc)
        .setNegativeButton("Đóng", null)
        .setPositiveButton("Mở sự cố", (d, w) -> openAlert(notice))
        .setOnDismissListener(d -> { if (detailId == null && tab == 3) renderBody(); }).show();
  }
  private void openAlert(MonitorStore.Alert notice) {
    if (!notice.remoteBaseUrl.isEmpty() && !notice.remoteBaseUrl.equals(ServerConfig.url(this))) { toast("Thông báo thuộc server khác"); return; }
    store.markRead(notice); getSystemService(NotificationManager.class).cancel(notice.incidentId, 0);
    syncReadFlags(); buildNav(); if (notice.remoteId.isEmpty()) openIncident(notice.incidentId); else openRemoteIncident(notice.incidentId);
  }
  private void syncReadFlags() {
    if (!ServerConfig.inbox(this)) return;
    new Thread(() -> { try { ServerSync.flushReads(this, new ServerClient(this)); }
      catch (Exception error) { ServerConfig.prefs(this).edit().putString("error", "Chưa đồng bộ trạng thái đã đọc; sẽ thử lại khi đồng bộ").apply(); }
    }, "loglens-read-receipts").start();
  }
  private void updateIncident(Incident incident, String status, String owner) {
    if (incident.remoteId.isEmpty()) { store.update(incident, status, owner); renderBody(); return; }
    if (updating) { toast("Đang cập nhật server…"); return; }
    updating = true; toast("Đang cập nhật server…");
    new Thread(() -> {
      try {
        Incident changed = new ServerClient(this).update(incident, status, owner);
        runOnUiThread(() -> { updating = false; if (isDestroyed()) return;
          store = new MonitorStore(this); store.upsertRemote(changed); renderBody(); toast("Đã cập nhật trạng thái trên server");
        });
      } catch (Exception error) { runOnUiThread(() -> { updating = false; if (!isDestroyed())
          new AlertDialog.Builder(this).setTitle("Chưa cập nhật được server").setMessage("Trạng thái chưa thay đổi. Kiểm tra kết nối / API key rồi thử lại.").setPositiveButton("Đã hiểu", null).show(); }); }
    }, "loglens-status").start();
  }
  private void notes(Incident incident) {
    LinearLayout form = card(this); form.addView(text(this, "Ghi chú & lịch sử xử lý", 17, INK, true)); gap(form, 8);
    form.addView(muted(this, "Ghi kết quả kiểm tra, cách khắc phục hoặc thông tin bàn giao. Tên hiển thị trong bản demo chưa phải tài khoản xác thực.")); gap(form, 12);
    EditText actor = input(this, "Tên người ghi chú", noteActor, false); actor.setContentDescription("Tên người ghi chú");
    actor.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
    actor.addTextChangedListener(watcher(v -> { noteActor = v; noteId = java.util.UUID.randomUUID().toString(); })); form.addView(actor); gap(form, 10);
    EditText note = input(this, "Kết quả kiểm tra / cách xử lý…", noteDraft, true); note.setContentDescription("Nội dung ghi chú");
    note.setMinLines(3); note.setMaxLines(6); note.setTypeface(Typeface.DEFAULT);
    note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});
    note.addTextChangedListener(watcher(v -> { noteDraft = v; noteId = java.util.UUID.randomUUID().toString(); })); form.addView(note); gap(form, 10);
    form.addView(button(this, "Lưu ghi chú", true, () -> saveNote(incident))); gap(form, 16);
    if (incident.activity.isEmpty()) form.addView(muted(this, "Chưa có lịch sử xử lý được ghi lại."));
    for (int n = incident.activity.size() - 1; n >= 0; n--) {
      Incident.ActivityEntry e = incident.activity.get(n);
      form.addView(text(this, ("NOTE".equals(e.type) ? "✎ " : "↻ ") + e.actor + " · " + date(e.at), 11, BRAND, true)); gap(form, 5);
      TextView body = text(this, e.text, 13, INK, false); body.setTextIsSelectable(true); form.addView(body); gap(form, 13);
    }
    form.addView(muted(this, "Giữ 50 mục gần nhất. Ghi chú được che một số mẫu thông tin nhạy cảm trước khi lưu.")); addCard(content, form);
  }
  private void saveNote(Incident incident) {
    String actor = noteActor.trim(), text = noteDraft.trim(), id = noteId;
    if (actor.isEmpty() || text.isEmpty()) { toast("Nhập tên và nội dung ghi chú"); return; }
    hideKeyboard();
    if (incident.remoteId.isEmpty()) { store.addNote(incident, actor, text); noteDraft = ""; noteId = java.util.UUID.randomUUID().toString(); renderBody(); toast("Đã lưu ghi chú"); return; }
    if (updating) { toast("Đang cập nhật server…"); return; }
    updating = true; toast("Đang lưu ghi chú lên server…");
    new Thread(() -> {
      try {
        Incident changed = new ServerClient(this).note(incident, id, actor, LogAnalyzer.redact(text));
        runOnUiThread(() -> { updating = false; if (isDestroyed()) return;
          store = new MonitorStore(this); store.upsertRemote(changed);
          if (id.equals(noteId)) { noteDraft = ""; noteId = java.util.UUID.randomUUID().toString(); }
          renderBody(); toast("Đã lưu ghi chú trên server");
        });
      } catch (Exception error) { runOnUiThread(() -> { updating = false; if (!isDestroyed())
          new AlertDialog.Builder(this).setTitle("Chưa xác nhận lưu ghi chú").setMessage("Kiểm tra kết nối rồi thử lại. Nội dung đang nhập được giữ lại; thử lại cùng ghi chú sẽ không tạo bản trùng trên server.")
              .setPositiveButton("Đã hiểu", null).show(); }); }
    }, "loglens-note").start();
  }
  private void demoException() {
    if (!ServerConfig.active(this)) { toast("Bật nhận noti tự động trước, rồi tạo sự cố thử"); return; }
    new AlertDialog.Builder(this).setTitle("Tạo exception thử trên server")
        .setItems(new String[]{"NullPointerException · thanh toán", "SocketTimeoutException · gọi API", "SQLTransientConnectionException · pool kết nối"}, (d, n) -> {
          if (updating) { toast("Đang gửi yêu cầu…"); return; }
          updating = true;
          new Thread(() -> {
            try {
              new ServerClient(this).demo(new String[]{"null", "timeout", "pool"}[n], java.util.UUID.randomUUID().toString(), demoProject);
              runOnUiThread(() -> { updating = false; if (!isDestroyed()) toast("Server đã nhận sự cố thử. Chờ chẩn đoán và noti trong vài giây."); });
            } catch (Exception error) { runOnUiThread(() -> { updating = false; if (!isDestroyed())
                new AlertDialog.Builder(this).setTitle("Chưa tạo được sự cố thử").setMessage(error.getMessage()).setPositiveButton("Đã hiểu", null).show(); }); }
          }, "loglens-demo-event").start();
        }).setNegativeButton("Hủy", null).show();
  }
  private void serverPanel() {
    LinearLayout c = card(this); c.addView(pill(this, "EXCEPTION → SERVER → CHẨN ĐOÁN → NOTI", BRAND, SOFT)); gap(c, 12);
    c.addView(text(this, ServerConfig.active(this) ? "Đang nhận cảnh báo server" : "Kết nối luồng tự động", 18, INK, true)); gap(c, 8);
    c.addView(muted(this, ServerConfig.url(this)));
    String error = ServerConfig.prefs(this).getString("error", ""); long last = ServerConfig.prefs(this).getLong("lastSync", 0);
    gap(c, 6); c.addView(muted(this, !error.isEmpty() ? "Chưa đồng bộ: " + error : last == 0 ? "Chưa đồng bộ server" : "Đồng bộ gần nhất: " + date(last)));
    gap(c, 12); c.addView(button(this, "Cấu hình server", false, this::serverSettings)); gap(c, 9);
    c.addView(button(this, "Kiểm tra kết nối API", false, this::checkApi)); gap(c, 9);
    c.addView(button(this, ServerConfig.active(this) ? "Dừng nhận noti tự động" : "Bật nhận noti tự động", true, () -> {
      if (ServerConfig.active(this)) { stopService(new Intent(this, ServerSyncService.class)); ServerConfig.prefs(this).edit().putBoolean("running", false).apply(); render(); }
      else startMonitoring();
    })); gap(c, 9); c.addView(button(this, "Đồng bộ ngay", false, this::syncOnce)); gap(c, 12);
    LinearLayout demo = row(this); picker(demo, "Dự án thử", demoProject, ProjectCatalog.PROJECTS, v -> { demoProject = v; renderBody(); }); c.addView(demo); gap(c, 9);
    c.addView(button(this, "Tạo sự cố thử", false, this::demoException)); gap(c, 9);
    c.addView(muted(this, "Sự cố thử chỉ bật với server demo. Polling mỗi " + ServerConfig.pollSeconds(this) + " giây trong phiên nhận. API dự án: "
        + (ServerConfig.projects(this) ? "bật" : "chờ ghép") + " · API hộp thư: " + (ServerConfig.inbox(this) ? "bật" : "chờ ghép"))); gap(c, 14);
    c.addView(text(this, "Push Firebase (FCM)", 15, INK, true)); gap(c, 6);
    c.addView(muted(this, ServerConfig.prefs(this).getString("pushState", PushSupport.available() ? "Đã có SDK; chờ cấu hình Firebase và backend đăng ký thiết bị" : "Bản polling. Code FCM có sẵn; bật bằng -PenableFcm sau khi ghép Firebase."))); gap(c, 9);
    c.addView(button(this, ServerConfig.prefs(this).getBoolean("pushEnabled", false) ? "Tắt push FCM" : "Bật / đăng ký push FCM", false, () -> {
      if (ServerConfig.prefs(this).getBoolean("pushEnabled", false)) PushSupport.disable(this);
      else if (!IncidentNotifications.allowed(this)) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
          requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 56);
        else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        return;
      }
      else PushSupport.enable(this); renderBody();
    })); addCard(content, c);
  }
  private void checkApi() {
    toast("Đang kiểm tra các API đã bật…");
    new Thread(() -> {
      try {
        ServerClient api = new ServerClient(this); api.health(); int incidents = api.fetch().size();
        if (ServerConfig.projects(this)) api.projects(); if (ServerConfig.inbox(this)) api.notifications();
        runOnUiThread(() -> { if (!isDestroyed()) new AlertDialog.Builder(this).setTitle("Kết nối API thành công")
            .setMessage("Health hợp lệ · Đọc được " + incidents + " sự cố. Các API tùy chọn đang bật trả đúng cấu trúc. Chưa thay đổi dữ liệu server.").setPositiveButton("Đóng", null).show(); });
      } catch (Exception error) { runOnUiThread(() -> { if (!isDestroyed()) new AlertDialog.Builder(this).setTitle("API chưa sẵn sàng")
          .setMessage(error.getMessage()).setPositiveButton("Đã hiểu", null).show(); }); }
    }, "loglens-health").start();
  }
  private void serverSettings() {
    LinearLayout form = column(this); pad(form, 20);
    form.addView(muted(this, "Nhập URL gốc, có thể gồm tiền tố như https://host/loglens. Nhập token do backend cấp; không nhập khóa OpenAI hoặc khóa gửi log.")); gap(form, 12);
    EditText url = input(this, "Server URL", ServerConfig.url(this), false); form.addView(url); gap(form, 12);
    EditText key = input(this, "Dev API key", ServerConfig.key(this), false);
    key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD); form.addView(key);
    gap(form, 10); form.addView(label(this, "CHU KỲ ĐỒNG BỘ (GIÂY)")); gap(form, 5);
    EditText interval = input(this, "Chu kỳ polling (5–300 giây)", Integer.toString(ServerConfig.pollSeconds(this)), false);
    interval.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); form.addView(interval); gap(form, 10);
    Switch inbox = new Switch(this); inbox.setText(R.string.use_server_inbox); inbox.setChecked(ServerConfig.inbox(this)); form.addView(inbox);
    Switch projects = new Switch(this); projects.setText(R.string.use_server_projects); projects.setChecked(ServerConfig.projects(this)); form.addView(projects);
    gap(form, 8); form.addView(muted(this, "Chỉ bật khi backend đã có endpoint tương ứng. Endpoint và timeout: assets/backend.json."));
    ScrollView settingsScroll = new ScrollView(this); settingsScroll.addView(form);
    AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Kết nối server LogLensApp").setView(settingsScroll).setNegativeButton("Hủy", null).setPositiveButton("Lưu", null).create();
    dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
      try {
        String validated = ServerConfig.validateUrl(url.getText().toString());
        if (key.getText().toString().trim().isEmpty()) { key.setError("Nhập Dev API key"); return; }
        int seconds; try { seconds = Integer.parseInt(interval.getText().toString()); } catch (NumberFormatException error) { seconds = 0; }
        if (seconds < 5 || seconds > 300) { interval.setError("Nhập từ 5 đến 300 giây"); return; }
        stopService(new Intent(this, ServerSyncService.class));
        ServerConfig.save(this, validated, key.getText().toString());
        ServerConfig.prefs(this).edit().putInt("pollSeconds", seconds).putBoolean("serverInbox", inbox.isChecked()).putBoolean("serverProjects", projects.isChecked()).apply();
        ServerConfig.prefs(this).edit().putBoolean("running", false).putString("error", "").putLong("lastSync", 0).apply();
        dialog.dismiss(); render();
      } catch (IllegalArgumentException error) { url.setError(error.getMessage()); }
    })); dialog.show();
  }
  private void startMonitoring() {
    IncidentNotifications.channels(this);
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 55); return;
    }
    if (!IncidentNotifications.allowed(this)) {
      new AlertDialog.Builder(this).setTitle("Cho phép thông báo LogLensApp")
          .setMessage("Bật quyền thông báo và kênh Chẩn đoán lỗi mới để nhận noti.")
          .setNegativeButton("Để sau", null).setPositiveButton("Mở cài đặt", (d,w) -> startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()))).show(); return;
    }
    ServerConfig.prefs(this).edit().putBoolean("running", true).putLong("lastTick", System.currentTimeMillis()).apply();
    try { startForegroundService(new Intent(this, ServerSyncService.class)); render(); }
    catch (RuntimeException error) { ServerConfig.prefs(this).edit().putBoolean("running", false).apply(); toast("Chưa bật được phiên nhận. Mở app và thử lại."); }
  }
  @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
    super.onRequestPermissionsResult(request, permissions, grants);
    if (request == 55) {
      if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) startMonitoring();
      else toast("Chưa có quyền hiện noti. Vẫn có thể dùng Đồng bộ ngay để xem sự cố trong app.");
    }
    if (request == 56 && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) { PushSupport.enable(this); renderBody(); }
  }
  private void syncOnce() {
    toast("Đang lấy chẩn đoán từ server…");
    new Thread(() -> {
      try {
        ServerSync.Batch batch = ServerSync.fetch(this);
        runOnUiThread(() -> { if (isDestroyed()) return;
          int count = ServerSync.apply(this, batch); store = new MonitorStore(this); render(); toast("Đã đồng bộ " + count + " sự cố server");
        });
      } catch (Exception error) { runOnUiThread(() -> { if (isDestroyed()) return;
          ServerConfig.prefs(this).edit().putString("error", error.getMessage() == null ? "Không kết nối được" : error.getMessage()).apply(); render(); toast("Chưa kết nối được server. Kiểm tra URL và Dev API key.");
        }); }
    }, "loglens-sync-once").start();
  }
  private void about() {
    new AlertDialog.Builder(this).setTitle("LogLensApp · PTDV Demo")
        .setMessage("Ứng dụng minh họa giám sát và phân tích log bằng Java native.\n\n"
            + "Đã có: log mẫu, nhập file / dán log, tách exception và stack trace, gom nhóm, diễn giải tiếng Việt, biểu đồ thời gian / hệ thống, ghi chú và lịch sử xử lý.\n\n"
            + "Luồng server: hệ thống gửi exception qua API → server chẩn đoán → Android nhận noti → mở chi tiết → cập nhật trạng thái lên server.\n\n"
            + "Server mặc định dùng quy tắc demo; AI thật chỉ khi cấu hình AI_MODE=openai và khóa tại server. Nguồn chẩn đoán hiển thị trên từng sự cố.\n\n"
            + "Đã chuẩn bị client API, hộp thư và nhánh FCM tùy chọn. Polling theo chu kỳ cấu hình; FCM cần Firebase / backend thật. Chưa có đăng nhập / phân quyền nhiều tài khoản. Không đặt khóa AI trong APK.")
        .setPositiveButton("Đã hiểu", null).setNeutralButton("Khôi phục dữ liệu mẫu", (d, w) ->
            new AlertDialog.Builder(this).setTitle("Khôi phục dữ liệu LogLensApp?")
                .setMessage("Các log nhập, ghi chú, lịch sử, phân công, trạng thái và cảnh báo LogLensApp trên thiết bị sẽ được thay bằng dữ liệu mẫu. Dữ liệu trên server vẫn được giữ.")
                .setNegativeButton("Giữ lại", null).setPositiveButton("Khôi phục", (dialog, which) -> {
                  store.seed(); analysis = null; logInput = ""; detailId = null; query = "";
                  environment = severity = status = sourceFilter = serviceFilter = projectFilter = "Tất cả"; listWindow = listStart = listEnd = 0;
                  noteDraft = ""; noteId = java.util.UUID.randomUUID().toString(); tab = 0; render(); scroll.scrollTo(0, 0);
                }).show()).show();
  }
  private void empty(String title, String message) {
    LinearLayout c = card(this); c.addView(text(this, title, 17, INK, true)); gap(c, 8); c.addView(muted(this, message)); addCard(content, c);
  }
  private void addHalf(LinearLayout parent, View child) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
    if (parent.getChildCount() == 0) p.rightMargin = dp(this, 8); parent.addView(child, p);
  }
  private void divider(LinearLayout parent) {
    View line = new View(this); line.setBackgroundColor(LINE); parent.addView(line, lp(this, -1, 1));
  }
  private TextWatcher watcher(Choice action) {
    return new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      public void onTextChanged(CharSequence s, int start, int before, int count) { action.select(s.toString()); }
      public void afterTextChanged(Editable editable) {}
    };
  }
  private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
  private String shortException(String full) { return full.substring(full.lastIndexOf('.') + 1); }
  private String date(long value) { return new SimpleDateFormat("HH:mm · dd/MM/yyyy", Locale.getDefault()).format(new Date(value)); }
  private String relative(long timestamp) {
    long minutes = Math.max(0, (System.currentTimeMillis() - timestamp) / 60000);
    return minutes == 0 ? "vừa xong" : minutes < 60 ? minutes + " phút trước" : minutes / 60 + " giờ trước";
  }
  @Override public void onBackPressed() {
    if (detailId != null) { detailId = null; renderBody(); }
    else if (tab != 0) switchTab(0); else super.onBackPressed();
  }
  private static final class TimeChart extends View {
    private final IncidentAnalytics.Result data;
    private final java.util.function.IntConsumer select;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String startLabel, endLabel;
    private final String[] counts;
    private long maximum = 1;
    private int selected = -1;
    TimeChart(Context context, IncidentAnalytics.Result data, java.util.function.IntConsumer select) {
      super(context); this.data = data; this.select = select; setFocusable(true); setClickable(true);
      SimpleDateFormat format = new SimpleDateFormat(data.width >= 24 * IncidentAnalytics.HOUR ? "dd/MM" : "HH:mm", Locale.getDefault());
      startLabel = format.format(new Date(data.start)); endLabel = format.format(new Date(data.end));
      counts = new String[data.buckets.length];
      for (int n = 0; n < counts.length; n++) { counts[n] = Long.toString(data.buckets[n]); maximum = Math.max(maximum, data.buckets[n]); }
      setContentDescription("Biểu đồ thời gian: " + data.total + " lượt. Chạm từng cột để chọn khoảng; nút phía dưới mở danh sách sự cố.");
    }
    @Override protected void onDraw(Canvas c) {
      super.onDraw(c); float left = dp(getContext(), 8), right = getWidth() - left;
      float bottom = getHeight() - dp(getContext(), 28), top = dp(getContext(), 23), step = (right - left) / data.buckets.length;
      paint.setColor(LINE); paint.setStrokeWidth(dp(getContext(), 1)); c.drawLine(left, bottom, right, bottom, paint);
      paint.setTextSize(dp(getContext(), 10)); paint.setTextAlign(Paint.Align.CENTER);
      for (int n = 0; n < data.buckets.length; n++) {
        float x = left + step * n, height = (bottom - top) * data.buckets[n] / maximum;
        paint.setColor(n == selected ? RED : BRAND);
        c.drawRoundRect(x + step * .18f, bottom - Math.max(dp(getContext(), 2), height), x + step * .82f, bottom, dp(getContext(), 3), dp(getContext(), 3), paint);
        if (data.buckets[n] > 0) { paint.setColor(INK); c.drawText(counts[n], x + step / 2, bottom - height - dp(getContext(), 7), paint); }
      }
      paint.setColor(MUTED); paint.setTextAlign(Paint.Align.LEFT);
      c.drawText(startLabel, left, getHeight() - dp(getContext(), 7), paint);
      paint.setTextAlign(Paint.Align.RIGHT); c.drawText(endLabel, right, getHeight() - dp(getContext(), 7), paint);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
      if (e.getAction() == MotionEvent.ACTION_DOWN) return true;
      if (e.getAction() == MotionEvent.ACTION_UP) {
        float left = dp(getContext(), 8), width = Math.max(1, getWidth() - 2 * left);
        selected = Math.max(0, Math.min(data.buckets.length - 1, (int) ((e.getX() - left) * data.buckets.length / width)));
        select.accept(selected); invalidate(); performClick(); return true;
      } return super.onTouchEvent(e);
    }
    @Override public boolean performClick() { super.performClick(); return true; }
  }

  private static final class SeverityChart extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final int[] totals = new int[3];
    private final String[] labels = {"Nghiêm trọng", "Cao", "Trung bình"}; private final int[] colors = {RED, AMBER, BRAND};
    SeverityChart(android.content.Context c, List<Incident> rows) {
      super(c); for (Incident i : rows) for (int n = 0; n < 3; n++) if (i.analysis.severity.equals(labels[n])) totals[n] += i.occurrences;
      setContentDescription("Lượt lỗi: nghiêm trọng " + totals[0] + ", cao " + totals[1] + ", trung bình " + totals[2]);
    }
    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas); float density = getResources().getDisplayMetrics().density;
      int max = Math.max(1, Math.max(totals[0], Math.max(totals[1], totals[2])));
      float left = 91 * density, right = getWidth() - 37 * density;
      for (int n = 0; n < 3; n++) {
        float y = (n * 33 + 12) * density; paint.setTextSize(10 * getResources().getDisplayMetrics().scaledDensity);
        paint.setColor(MUTED); canvas.drawText(labels[n], 0, y + 4 * density, paint);
        paint.setColor(CANVAS); canvas.drawRoundRect(left, y - 5 * density, right, y + 5 * density, 5 * density, 5 * density, paint);
        if (totals[n] > 0) { paint.setColor(colors[n]); canvas.drawRoundRect(left, y - 5 * density,
            left + (right - left) * totals[n] / max, y + 5 * density, 5 * density, 5 * density, paint); }
        paint.setColor(INK); canvas.drawText(Integer.toString(totals[n]), right + 8 * density, y + 4 * density, paint);
      }
    }
  }
}
