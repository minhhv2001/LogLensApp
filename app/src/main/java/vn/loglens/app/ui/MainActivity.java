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
import vn.loglens.app.monitor.NotificationReadQueue;
import vn.loglens.app.monitor.IncidentAnalytics;
import vn.loglens.app.monitor.ProjectCatalog;
import vn.loglens.app.monitor.ServerSync;
import vn.loglens.app.monitor.PushSupport;
import vn.loglens.app.monitor.SpikeNotifications;
import vn.loglens.app.monitor.ReminderNotifications;
import static vn.loglens.app.ui.MonitorUi.*;

/** Native Android client for LogLens. */
public final class MainActivity extends PreferenceActivity {
  private static final int IMPORT_LOG = 40, MAX_LOG_BYTES = 64 * 1024;
  private static final String[] TABS = {"Tổng quan", "Sự cố", "Phân tích", "Thông báo", "Thống kê", "Cá nhân", "Top"};
  private static final int[] ICONS = {R.drawable.ic_dashboard, R.drawable.ic_incident,
      R.drawable.ic_analyze, R.drawable.ic_bell, R.drawable.ic_chart, R.drawable.ic_auth_user, R.drawable.ic_top};
  private MonitorStore store;
  private DashboardPanel dashboard;
  private StatisticsPanel statistics;
  private DeveloperTopPanel developerTop;
  private String listExceptionType="";
  private IncidentListPanel incidentList;
  private NotificationListPanel notificationList;
  private AccountDialogs accounts;
  private ProfilePanel profilePanel;
  private NoteImagesPanel noteImagesPanel;
  private ProfileDrawer drawerMenu;
  private AccountAvatarView accountAvatar;
  private String pendingNotificationId, pendingNotificationBase;
  private volatile int detailRequestVersion;
  private String loadingDetailId;
  private final java.util.ArrayDeque<String> detailTrail=new java.util.ArrayDeque<>();
  private LinearLayout header, content, nav;
  private ScrollView scroll;
  private int tab;
  private String environment = "Tất cả", severity = "Tất cả", status = "Tất cả", query = "";
  private String detailId, logInput = "", inputService = DemoData.SERVICES[0], inputEnvironment = "Test";
  private boolean rawExpanded;
  private String updateOperation="",updatingIncidentId="";
  private String noteDraftFor;
  private LogAnalyzer.Analysis analysis;
  private boolean updating, activityVisible, authenticationRedirecting;
  private String sourceFilter = "Tất cả", serviceFilter = "Tất cả", noteActor = "Dev", noteDraft = "", noteId = java.util.UUID.randomUUID().toString();
  private long chartWindow = 24 * IncidentAnalytics.HOUR, listStart, listEnd;
  private String projectFilter = "Tất cả", inputProject = "", inputAuthor = "", demoProject = "HRM";
  private long listWindow;
  private boolean inboxSyncing;
  private String displayedAccountScope;
  private final android.os.Handler inboxHandler=new android.os.Handler(android.os.Looper.getMainLooper());
  private final Runnable inboxTick=new Runnable(){@Override public void run(){
    if(!activityVisible||isDestroyed())return;
    if(!ServerConfig.hasSession(MainActivity.this)){showLogin();return;}
    if(!ServerConfig.active(MainActivity.this))refreshInboxQuietly();
    inboxHandler.postDelayed(this,Math.max(15,ServerConfig.pollSeconds(MainActivity.this))*1000L);
  }};
  private final SharedPreferences.OnSharedPreferenceChangeListener syncListener = (preferences, key) -> {
    if ("lastSync".equals(key) || "error".equals(key) || "pushState".equals(key) || "authRevision".equals(key) || "developerProfile".equals(key)) runOnUiThread(() -> {
      if (isDestroyed() || store == null) return;
      if ("authRevision".equals(key)) {
        String scope=ServerConfig.notificationScope(MainActivity.this);
        if(!scope.equals(displayedAccountScope)){noteDraftFor=null;noteDraft="";detailId=null;loadingDetailId=null;detailTrail.clear();detailRequestVersion++;displayedAccountScope=scope;}
        if (!ServerConfig.hasSession(MainActivity.this)) { detailRequestVersion++; detailId = null; }
        dashboard.invalidate(); statistics.invalidate(); if(developerTop!=null)developerTop.invalidate(); incidentList.invalidate(); notificationList.invalidate(); if(profilePanel!=null)profilePanel.invalidate();
        render(); if(ServerConfig.hasSession(MainActivity.this))refreshInboxQuietly(); return;
      }
      if(drawerMenu!=null)drawerMenu.refreshIfOpen();
      buildHeader(); buildNav();
      if (tab == 3 && detailId == null) { if("lastSync".equals(key))notificationList.invalidate(); renderBody(); }
    });
  };

  private void refreshInboxQuietly(){
    if(inboxSyncing||!activityVisible||!ServerConfig.hasSession(this))return;
    inboxSyncing=true;
    new Thread(()->{
      try{ServerSync.Batch batch=ServerSync.fetch(this);runOnUiThread(()->{inboxSyncing=false;if(!isDestroyed()&&activityVisible){ServerSync.apply(this,batch);buildNav();}});}
      catch(Exception failure){runOnUiThread(()->{inboxSyncing=false;if(!isDestroyed()&&ServerConfig.hasSession(this))ServerConfig.prefs(this).edit().putString("error",failure instanceof ServerClient.ApiException?failure.getMessage():"Chưa cập nhật được hộp thư; sẽ tự thử lại.").apply();});}
    },"loglens-inbox-refresh").start();
  }

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    if(!ServerConfig.hasSession(this)){if(state!=null){pendingNotificationId=state.getString("pendingNotificationId");pendingNotificationBase=state.getString("pendingNotificationBase");}showLogin();return;}
    store = new MonitorStore(this); displayedAccountScope=ServerConfig.notificationScope(this);
    if (state != null) {
      tab = state.getInt("tab"); environment = state.getString("environment", "Tất cả");
      severity = state.getString("severity", "Tất cả"); status = state.getString("status", "Tất cả");
      query = state.getString("query", ""); detailId = state.getString("detailId");
      ArrayList<String> trail=state.getStringArrayList("detailTrail");if(trail!=null)for(String parent:trail)if(parent.matches("[1-9][0-9]{0,18}")&&detailTrail.size()<50)detailTrail.addLast(parent);
      listExceptionType = state.getString("listExceptionType", "");
      pendingNotificationId = state.getString("pendingNotificationId"); pendingNotificationBase = state.getString("pendingNotificationBase");
      sourceFilter = state.getString("sourceFilter", "Tất cả"); serviceFilter = state.getString("serviceFilter", "Tất cả");
      chartWindow = state.getLong("chartWindow", 24 * IncidentAnalytics.HOUR); listStart = state.getLong("listStart"); listEnd = state.getLong("listEnd");
      projectFilter = state.getString("projectFilter", "Tất cả"); inputProject = state.getString("inputProject", "");
      inputAuthor = state.getString("inputAuthor", ""); demoProject = state.getString("demoProject", "HRM"); listWindow = state.getLong("listWindow", listStart > 0 ? -1 : 0);
      noteDraftFor = state.getString("noteDraftFor");
      noteActor = state.getString("noteActor", "Dev"); noteDraft = state.getString("noteDraft", ""); noteId = state.getString("noteId", noteId);
      logInput = state.getString("logInput", ""); inputService = state.getString("inputService", DemoData.SERVICES[0]);
      inputEnvironment = state.getString("inputEnvironment", "Test");
      if (state.getBoolean("analyzed")) analysis = LogAnalyzer.analyze(logInput);
    }
    if (tab == 2) tab = 0;
    dashboard = new DashboardPanel(this, () -> {
      if (activityVisible && tab == 0 && detailId == null && content != null) renderBody();
    }, new DashboardPanel.Actions() {
      @Override public void detail(String id) { openRemoteIncident(id, false); }
      @Override public void list(String project, String env, long from, long to, String state, String level) {
        projectFilter = project; environment = env.equals("PRODUCTION") ? "Production" : env.equals("TEST") ? "Test" : env.equals("STAGING") ? "Staging" : env;
        listStart = from; listEnd = to; listWindow = -1; status = state; severity = level;
        serviceFilter = sourceFilter = "Tất cả"; query = ""; listExceptionType = ""; switchTab(1);
      }
    });
    dashboard.restore(state);
    statistics = new StatisticsPanel(this, new StatisticsPanel.Actions() {
      @Override public void detail(String id) { openRemoteIncident(id, false); }
      @Override public void list(String project, String env, long from, long toExclusive, String exceptionType) {
        projectFilter = project; environment = env.equals("PRODUCTION") ? "Production" : env.equals("TEST") ? "Test" : env.equals("STAGING") ? "Staging" : env;
        listStart = from; listEnd = toExclusive - 1; listWindow = -1; listExceptionType = exceptionType;
        severity = status = serviceFilter = sourceFilter = "Tất cả"; query = ""; switchTab(1);
      }
    });
    statistics.restore(state);
    developerTop=new DeveloperTopPanel(this);developerTop.restore(state);
    incidentList = new IncidentListPanel(this, this::resetListFilters, this::incidentCard);
    notificationList = new NotificationListPanel(this, () -> { incidentList.invalidate(); buildNav(); }, id -> { hideKeyboard(); openRemoteIncident(id, true); });
    accounts = new AccountDialogs(this, () -> {
      if (isDestroyed()) return;
      render();
      if (pendingNotificationId != null && ServerConfig.hasSession(this)) {
        String id = pendingNotificationId, base = pendingNotificationBase; pendingNotificationId = pendingNotificationBase = null;
        if (ServerConfig.url(this).equals(base)) openRemoteIncident(id, true);
        else toast("Thông báo thuộc server khác. Chọn lại server trước khi mở.");
      }
    });
    profilePanel=new ProfilePanel(this,()->{if(activityVisible&&tab==5&&detailId==null&&content!=null)renderBody();},new ProfilePanel.Actions(){
      public void password(){accounts.changePassword();}public void verifyEmail(){accounts.verifyEmail();}public void logout(){accounts.logout();}public void settings(){appSettings();}
    });
    noteImagesPanel=new NoteImagesPanel(this);
    setContentView(R.layout.activity_main);
    drawerMenu=new ProfileDrawer(this,findViewById(R.id.drawer_host),new ProfileDrawer.Actions(){
      public int selectedTab(){return tab;}public void tab(int next){switchTab(next);}public void password(){accounts.changePassword();}public void settings(){appSettings();}public void logout(){accounts.logout();}
    });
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
    if (store.loadFailed) new UiDialog(this).setTitle("Chưa đọc được dữ liệu cục bộ")
        .setMessage("Dữ liệu cũ được giữ nguyên. Kiểm tra kết nối server để tải lại dữ liệu.")
        .setPositiveButton("Đã hiểu", null).show();
  }

  @Override protected void onStart() {
    super.onStart(); if(authenticationRedirecting||store==null)return; activityVisible = true; ServerConfig.prefs(this).registerOnSharedPreferenceChangeListener(syncListener);
    inboxHandler.removeCallbacks(inboxTick);inboxHandler.post(inboxTick);
  }
  @Override protected void onDestroy() { inboxHandler.removeCallbacks(inboxTick); detailRequestVersion++; if (statistics != null) statistics.close(); if(developerTop!=null)developerTop.close(); if (dashboard != null) dashboard.close(); if (incidentList != null) incidentList.close(); if (notificationList != null) notificationList.close(); if(profilePanel!=null)profilePanel.close(); if(noteImagesPanel!=null)noteImagesPanel.close(); super.onDestroy(); }
  @Override protected void onStop() { activityVisible = false; inboxHandler.removeCallbacks(inboxTick); if (statistics != null) statistics.pause(); if(developerTop!=null)developerTop.pause(); if (notificationList != null) notificationList.pause(); if (incidentList != null) incidentList.pause(); if (dashboard != null) dashboard.pause(); if(profilePanel!=null)profilePanel.pause(); ServerConfig.prefs(this).unregisterOnSharedPreferenceChangeListener(syncListener); super.onStop(); }
  @Override protected void onResume() {
    super.onResume(); if(refreshAppearance())return; if(authenticationRedirecting||store==null)return; if(!ServerConfig.hasSession(this)){showLogin();return;} if (dashboard != null) dashboard.resume(); if (content != null) { store = new MonitorStore(this); render(); }
  }
  @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); if(!ServerConfig.hasSession(this)){showLogin();return;} consumeNotification(intent); }
  private void consumeNotification(Intent intent) {
    String id = intent.getStringExtra(IncidentNotifications.EXTRA_INCIDENT); if (id == null) return;
    String base = intent.getStringExtra(IncidentNotifications.EXTRA_SERVER);
    intent.removeExtra(IncidentNotifications.EXTRA_INCIDENT); intent.removeExtra(IncidentNotifications.EXTRA_SERVER);
    if (base != null && !base.equals(ServerConfig.url(this))) { toast("Thông báo thuộc server khác; chọn lại cấu hình server trước khi mở"); return; }
    openRemoteIncident(id);
  }
  private void openRemoteIncident(String id) { openRemoteIncident(id, true); }
  private void openRemoteIncident(String id, boolean notification) {openRemoteIncident(id,notification,0);}
  private void openRemoteIncident(String id, boolean notification,int navigation) {
    if(id!=null&&id.equals(loadingDetailId))return;
    hideKeyboard(); final int requestVersion = ++detailRequestVersion;
    final int returnTab=notification?3:(tab==0||tab==3||tab==4||tab==6?tab:1);
    if (id == null || !id.matches("[A-Za-z0-9_.:-]{1,200}")) { toast("Thông báo thiếu mã lỗi hợp lệ"); return; }
    if (notification) { pendingNotificationId = id; pendingNotificationBase = ServerConfig.url(this); }
    if (notification && !ServerConfig.hasSession(this)) {
      pendingNotificationId = id; pendingNotificationBase = ServerConfig.url(this); showLogin(); return;
    }
    final String parentIncident=navigation==1?detailId:null;
    if(navigation==0)detailTrail.clear();
    final ServerClient api = new ServerClient(this);
    loadingDetailId=id;tab=returnTab;render();scroll.scrollTo(0,0);
    // Always load the exact server incident, even if another server/local row has the same cached ID.
    new Thread(() -> {
      try {
        Incident incident = api.get(id);
        if (!id.equals(incident.id) || incident.previewOnly) throw new java.io.IOException("API chưa trả đầy đủ chi tiết đúng lỗi đã chọn");
        if(isDestroyed()||requestVersion!=detailRequestVersion||!api.isCurrent(this))return;
        // Decode and persist the cache off the main thread; it may contain multiple large log CLOBs.
        MonitorStore loadedStore=new MonitorStore(this);
        if(isDestroyed()||requestVersion!=detailRequestVersion||!api.isCurrent(this))return;
        loadedStore.upsertRemote(incident,false);
        runOnUiThread(() -> {
          if (isDestroyed() || requestVersion != detailRequestVersion || !api.isCurrent(this)) return;
          loadingDetailId=null;store=loadedStore;
          if(navigation==1&&parentIncident!=null&&!parentIncident.equals(id)){if(detailTrail.size()>=50)detailTrail.removeFirst();detailTrail.addLast(parentIncident);}
          else if(navigation==2&&!detailTrail.isEmpty()&&id.equals(detailTrail.peekLast()))detailTrail.removeLast();
          rawExpanded = false; showNotificationIncident(id, returnTab);
          if (notification) { pendingNotificationId = pendingNotificationBase = null; }
          confirmNotificationRead(id, api,incident.readThroughId);
        });
      } catch (Exception failure) {
        runOnUiThread(() -> {
          if (isDestroyed() || requestVersion != detailRequestVersion || !api.isCurrent(this)) return;
          loadingDetailId=null;renderBody();
          String message = failure instanceof ServerClient.ApiException && ((ServerClient.ApiException)failure).status == 404
              ? "Lỗi này không còn tồn tại hoặc bạn không có quyền xem. Thông báo vẫn chưa được đánh dấu đã xem."
              : "Chưa tải được chi tiết lỗi. Kiểm tra kết nối rồi thử lại; thông báo vẫn chưa được đánh dấu đã xem.";
          new UiDialog(this).setTitle("Chưa mở được chi tiết lỗi").setMessage(message)
              .setNegativeButton("Đóng", null).setPositiveButton("Thử lại", (dialog, which) -> openRemoteIncident(id, notification,navigation)).show();
        });
      }
    }, "loglens-incident-detail").start();
  }
  private void confirmNotificationRead(String incidentId, ServerClient api,String readThroughId) {
    try { NotificationReadQueue.incident(this, incidentId,readThroughId); }
    catch (Exception failure) { toast("Chưa lưu được xác nhận đã xem trên thiết bị; mở lại thông báo để thử lại."); return; }
    incidentList.invalidate();notificationList.invalidate();
    getSystemService(NotificationManager.class).cancel(incidentId, 0);
    getSystemService(NotificationManager.class).cancel(incidentId+":spike",0);
    getSystemService(NotificationManager.class).cancel(incidentId+":reminder",0);
    new Thread(() -> {
      try { NotificationReadQueue.flush(this, api); runOnUiThread(() -> { if (!isDestroyed() && api.isCurrent(this)) { notificationList.invalidate();incidentList.invalidate(); buildNav(); } }); }
      catch (Exception failure) { runOnUiThread(() -> { if (!isDestroyed() && api.isCurrent(this)) toast("Đã mở lỗi. Trạng thái đã xem sẽ tự gửi lại khi đồng bộ."); }); }
    }, "loglens-notification-read").start();
  }
  private void showNotificationIncident(String id, int returnTab) {
    if (!id.equals(detailId)) { noteDraftFor = null; noteDraft = ""; noteId = java.util.UUID.randomUUID().toString(); }
    tab = returnTab; detailId = id; render(); scroll.scrollTo(0, 0);
  }

  @Override protected void onSaveInstanceState(Bundle out) {
    out.putString("noteDraftFor", noteDraftFor);
    out.putStringArrayList("detailTrail",new ArrayList<>(detailTrail));
    if(dashboard!=null)dashboard.save(out);
    if(developerTop!=null)developerTop.save(out);
    if (statistics != null) statistics.save(out); out.putString("listExceptionType", listExceptionType);
    out.putString("pendingNotificationId", pendingNotificationId); out.putString("pendingNotificationBase", pendingNotificationBase);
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
    if(drawerMenu!=null)drawerMenu.closeIfOpen();
    pendingNotificationId = pendingNotificationBase = null; detailRequestVersion++;loadingDetailId=null;detailTrail.clear(); hideKeyboard(); if (dashboard != null) dashboard.pause(); tab = next; detailId = null; rawExpanded = false; render(); scroll.scrollTo(0, 0);
    if (next != 1 && incidentList != null) incidentList.pause();
  }

  private void showLogin(){
    if(authenticationRedirecting||isFinishing())return;
    authenticationRedirecting=true;detailRequestVersion++;loadingDetailId=null;
    if(drawerMenu!=null)drawerMenu.hideForLogin();
    View root=findViewById(R.id.root);if(root!=null)root.setVisibility(View.INVISIBLE);
    Intent login=new Intent(this,LoginActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);LoginActivity.copyNotification(getIntent(),login);
    if(pendingNotificationId!=null){login.putExtra(IncidentNotifications.EXTRA_INCIDENT,pendingNotificationId);if(pendingNotificationBase!=null)login.putExtra(IncidentNotifications.EXTRA_SERVER,pendingNotificationBase);}
    startActivity(login);finish();overridePendingTransition(android.R.anim.fade_in,android.R.anim.fade_out);
  }
  private void render() { if(!ServerConfig.hasSession(this)){showLogin();return;} if(authenticationRedirecting)return; buildHeader(); buildNav(); renderBody(); }

  private void buildHeader() {
    if(authenticationRedirecting||header==null)return;
    header.setVisibility(View.VISIBLE);
    if(header.getChildCount()==0){
      LinearLayout top=row(this);top.setPadding(dp(this,12),dp(this,6),dp(this,12),dp(this,6));
      ImageView menu=new ImageView(this);menu.setImageResource(R.drawable.ic_menu);menu.setColorFilter(INK);
      menu.setPadding(dp(this,12),dp(this,12),dp(this,12),dp(this,12));menu.setContentDescription("Mở menu cá nhân");menu.setFocusable(true);
      menu.setOnClickListener(v->{hideKeyboard();if(drawerMenu!=null)drawerMenu.open();});top.addView(menu,lp(this,48,48));
      TextView brand=text(this,"LOGLENS",22,BRAND,true);brand.setGravity(Gravity.CENTER);brand.setSingleLine(true);brand.setLetterSpacing(.08f);
      top.addView(brand,new LinearLayout.LayoutParams(0,dp(this,48),1));
      accountAvatar=new AccountAvatarView(this);accountAvatar.setFocusable(true);accountAvatar.setOnClickListener(this::showAccountMenu);
      top.addView(accountAvatar,lp(this,48,48));header.addView(top);
      View line=new View(this);line.setBackgroundColor(LINE);header.addView(line,lp(this,-1,1));
    }
    accountAvatar.update(ServerConfig.profile(this));
  }

  private void showAccountMenu(View anchor){
    hideKeyboard();if(!ServerConfig.hasSession(this)){showLogin();return;}
    android.widget.PopupMenu popup=new android.widget.PopupMenu(this,anchor,Gravity.END);
    popup.getMenu().add(0,1,0,UiText.text(this,"Đổi mật khẩu")).setIcon(R.drawable.ic_auth_lock);
    popup.getMenu().add(0,2,1,UiText.text(this,"Cài đặt")).setIcon(R.drawable.ic_profile_settings);
    popup.getMenu().add(0,3,2,UiText.text(this,"Đăng xuất")).setIcon(R.drawable.ic_drawer_logout);
    for(int i=0;i<popup.getMenu().size();i++){
      android.view.MenuItem item=popup.getMenu().getItem(i);android.graphics.drawable.Drawable icon=item.getIcon();
      if(icon!=null){icon=icon.mutate();icon.setTint(item.getItemId()==3?RED:BRAND);item.setIcon(icon);}
    }
    if(Build.VERSION.SDK_INT>=29)popup.setForceShowIcon(true);
    popup.setOnMenuItemClickListener(item->{
      if(!ServerConfig.hasSession(this)){showLogin();return true;}
      switch(item.getItemId()){
        case 1:accounts.changePassword();return true;
        case 2:appSettings();return true;
        case 3:accounts.logout();return true;
        default:return false;
      }
    });
    popup.show();
  }

  private void buildNav() {
    if(authenticationRedirecting||nav==null)return;
    nav.removeAllViews();nav.setClipChildren(false);nav.setClipToPadding(false);
    for (int n : new int[]{0, 1, 4, 6, 3, 5}) {
      final int next=n;LinearLayout item=column(this);item.setGravity(Gravity.CENTER);item.setClipChildren(false);item.setClipToPadding(false);item.setOnClickListener(v->switchTab(next));item.setFocusable(true);
      long unread=n==3&&ServerConfig.hasSession(this)?ServerConfig.unreadNotifications(this):0;
      item.setContentDescription(TABS[n]+(unread>0?", "+unread+" thông báo chưa đọc":""));
      android.widget.FrameLayout picture=new android.widget.FrameLayout(this);picture.setClipChildren(false);picture.setClipToPadding(false);
      ImageView icon=new ImageView(this);icon.setImageResource(ICONS[n]);icon.setColorFilter(tab==n?BRAND:MUTED);
      picture.addView(icon,new android.widget.FrameLayout.LayoutParams(dp(this,23),dp(this,23),Gravity.CENTER));
      if(unread>0){TextView badge=UnreadBadge.create(this,unread);android.widget.FrameLayout.LayoutParams count=new android.widget.FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);picture.addView(badge,count);}
      item.addView(picture,lp(this,44,32));gap(item,4);
      TextView caption=text(this,TABS[n],10,tab==n?BRAND:MUTED,tab==n);caption.setGravity(Gravity.CENTER);caption.setSingleLine(true);item.addView(caption);
      nav.addView(item,new LinearLayout.LayoutParams(0,-1,1));
    }
  }

  private void renderBody() {
    if(noteImagesPanel!=null&&(detailId==null||loadingDetailId!=null))noteImagesPanel.pause();
    if(developerTop!=null&&(tab!=6||detailId!=null||loadingDetailId!=null))developerTop.pause();
    if(profilePanel!=null&&(tab!=5||detailId!=null||loadingDetailId!=null))profilePanel.pause();
    if (statistics != null && (tab != 4 || detailId != null || loadingDetailId!=null)) statistics.pause();
    if (notificationList != null && (tab != 3 || detailId != null || loadingDetailId!=null)) notificationList.pause();
    content.removeAllViews(); content.setPadding(dp(this, 18), dp(this, 20), dp(this, 18), dp(this, 26));
    if (!ServerConfig.hasSession(this)) { showLogin(); return; }
    if(loadingDetailId!=null){if(incidentList!=null)incidentList.pause();if(dashboard!=null)dashboard.pause();detailLoading();return;}
    if (detailId != null) { if(incidentList!=null)incidentList.pause();detail(); return; }
    switch (tab) {
      case 0: overview(); break;
      case 1: incidents(); break;
      case 2: analyzeScreen(); break;
      case 4: insights(); break;
      case 5: profilePanel.render(content); break;
      case 6: developerTop.render(content); break;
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
    chips(content, new String[]{"Tất cả", "Production", "Staging", "Test"}, environment, value -> {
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

  private void overview() { dashboard.render(content); }

  private void picker(LinearLayout parent, String title, String current, String[] values, Choice action) {
    TextView b = button(this, title + ": " + current + " ▾", false, () -> new UiDialog(this)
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
    new UiDialog(this).setTitle("Lọc thời gian phát sinh / ghi nhận")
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
    query = ""; listExceptionType = ""; environment = severity = status = sourceFilter = serviceFilter = projectFilter = "Tất cả";
    listWindow = listStart = listEnd = 0; renderBody();
  }

  private void insights() { statistics.render(content); }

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

  private void incidents(){
    LinearLayout heading=column(this);content.addView(heading);gap(content,15);
    LinearLayout searchBar=row(this);searchBar.setPadding(dp(this,12),0,dp(this,5),0);round(searchBar,WHITE,14,true);ImageView magnifier=new ImageView(this);magnifier.setImageResource(R.drawable.ic_search);magnifier.setColorFilter(MUTED);searchBar.addView(magnifier,lp(this,20,20));
    EditText search=input(this,getString(R.string.incidents_search_hint),query,false);search.setBackgroundColor(android.graphics.Color.TRANSPARENT);search.setPadding(dp(this,10),dp(this,12),dp(this,5),dp(this,12));search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});search.setContentDescription(getString(R.string.incidents_search));search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);searchBar.addView(search,new LinearLayout.LayoutParams(0,-2,1));
    android.widget.FrameLayout clear=new android.widget.FrameLayout(this);ImageView close=new ImageView(this);close.setImageResource(R.drawable.ic_drawer_close);close.setColorFilter(MUTED);clear.addView(close,new android.widget.FrameLayout.LayoutParams(dp(this,17),dp(this,17),Gravity.CENTER));feedback(clear,android.graphics.Color.TRANSPARENT,12);clear.setContentDescription(getString(R.string.incidents_clear_search));clear.setFocusable(true);clear.setVisibility(query.isEmpty()?View.INVISIBLE:View.VISIBLE);clear.setOnClickListener(view->search.setText(""));searchBar.addView(clear,lp(this,38,44));content.addView(searchBar,lp(this,-1,-2));gap(content,11);
    LinearLayout filters=row(this);LinearLayout filter=row(this);filter.setGravity(Gravity.CENTER);filter.setMinimumHeight(dp(this,44));filter.setPadding(dp(this,12),dp(this,10),dp(this,12),dp(this,10));feedback(filter,SOFT,12);ImageView filterIcon=new ImageView(this);filterIcon.setImageResource(R.drawable.ic_filter);filterIcon.setColorFilter(BRAND);filter.addView(filterIcon,lp(this,19,19));TextView label=text(this,getString(R.string.incidents_filter),12,BRAND,true);label.setPadding(dp(this,7),0,0,0);filter.addView(label);
    int active=IncidentFiltersDialog.activeCount(incidentFilters());if(active>0){TextView badge=text(this,String.valueOf(active),10,WHITE,true);badge.setGravity(Gravity.CENTER);round(badge,BRAND,9,false);LinearLayout.LayoutParams position=lp(this,18,18);position.leftMargin=dp(this,7);filter.addView(badge,position);}filter.setFocusable(true);filter.setContentDescription(getString(R.string.incidents_advanced));filter.setOnClickListener(view->advancedIncidentFilters());filters.addView(filter);
    TextView selected=text(this,IncidentFiltersDialog.summary(this,incidentFilters()),11,MUTED,false);selected.setPadding(dp(this,12),0,0,0);selected.setMaxLines(2);selected.setEllipsize(android.text.TextUtils.TruncateAt.END);filters.addView(selected,new LinearLayout.LayoutParams(0,-2,1));content.addView(filters);gap(content,13);
    LinearLayout results=column(this);content.addView(results);search.addTextChangedListener(watcher(value->{query=value;clear.setVisibility(value.isEmpty()?View.INVISIBLE:View.VISIBLE);incidentList.render(results,incidentFilters(),true,heading);}));search.setOnEditorActionListener((view,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){hideKeyboard();return true;}return false;});incidentList.render(results,incidentFilters(),false,heading);
  }
  private void advancedIncidentFilters(){
    hideKeyboard();new IncidentFiltersDialog(this,incidentFilters(),filters->{projectFilter=filters.project;environment=filters.environment;severity=filters.severity;status=filters.status;query=filters.query;serviceFilter=IncidentFiltersDialog.all(filters.function)?"Tất cả":filters.function;sourceFilter=IncidentFiltersDialog.all(filters.source)?"Tất cả":filters.source;listExceptionType=filters.exceptionType;listWindow=filters.window;listStart=filters.from;listEnd=filters.to;renderBody();},this::resetListFilters).show(projectChoices(true));
  }
  private IncidentListPanel.Filters incidentFilters() {
    return new IncidentListPanel.Filters(projectFilter, environment, severity, status, query,
        serviceFilter, sourceFilter, listWindow, listStart, listEnd, listExceptionType);
  }
  private void drawIncidents(LinearLayout target) {
    incidentList.render(target, incidentFilters(), false);
  }
  private void incidentCard(Incident i) { incidentCard(content, i); }
  private void incidentCard(LinearLayout parent,Incident incident){
    IncidentCardView.add(this,parent,incident,()->{hideKeyboard();if(!incident.remoteId.isEmpty())openRemoteIncident(incident.remoteId,false);else openIncident(incident.id);});
  }
  private void openIncident(String id) { detailRequestVersion++; hideKeyboard();
    Incident cached = store.incident(id); if (cached != null && !cached.remoteId.isEmpty()) { openRemoteIncident(id, false); return; }
    if (!id.equals(detailId)) { noteDraftFor = null; noteDraft = ""; noteId = java.util.UUID.randomUUID().toString(); }
    detailId = id; rawExpanded = false; renderBody(); scroll.scrollTo(0, 0); }

  private void cancelDetailLoading(){
    detailRequestVersion++;loadingDetailId=null;pendingNotificationId=pendingNotificationBase=null;renderBody();scroll.scrollTo(0,0);
  }
  private void detailLoading(){
    TextView back=text(this,"←  Quay lại",13,BRAND,true);back.setMinHeight(dp(this,45));feedback(back,0,10);back.setOnClickListener(v->cancelDetailLoading());content.addView(back);gap(content,14);
    content.addView(text(this,getString(R.string.detail_loading_title),24,INK,true));gap(content,16);
    LinearLayout state=card(this),line=row(this);android.widget.ProgressBar spinner=new android.widget.ProgressBar(this);spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(BRAND));line.addView(spinner,lp(this,24,24));TextView caption=text(this,getString(R.string.detail_loading_message),14,BRAND,true);caption.setPadding(dp(this,12),0,0,0);line.addView(caption,new LinearLayout.LayoutParams(0,-2,1));state.addView(line);gap(state,13);state.addView(muted(this,getString(R.string.detail_loading_hint)));addCard(content,state);
    for(int n=0;n<2;n++){LinearLayout skeleton=card(this);for(int i=0;i<3;i++){View placeholder=new View(this);round(placeholder,LINE,5,false);skeleton.addView(placeholder,lp(this,i==2?160:-1,i==0?17:11));if(i<2)gap(skeleton,12);}addCard(content,skeleton);}
  }
  private void backFromDetail(){
    if(!detailTrail.isEmpty()){openRemoteIncident(detailTrail.peekLast(),false,2);return;}
    detailRequestVersion++;detailId=null;renderBody();scroll.scrollTo(0,0);
  }
  private void reminderSnapshot(Incident incident){
    if(incident.lastReminderAt<=0||incident.statusChangedAt<=0||!incident.open())return;
    LinearLayout panel=card(this);panel.addView(pill(this,getString(R.string.reminder_latest),BRAND,SOFT),lp(this,-2,-2));gap(panel,10);panel.addView(text(this,ReminderNotifications.summary(this,"Mới".equals(incident.status)?"UNCLAIMED":"IN_PROGRESS",incident.statusChangedAt,incident.lastReminderAt,incident.owner),14,INK,true));gap(panel,6);panel.addView(muted(this,date(incident.lastReminderAt)));addCard(content,panel);
  }
  private void spikeSnapshot(Incident incident){
    if(incident.latestSpikeAt<=0||incident.latestSpikeCount<2||incident.spikeWindowSeconds<1)return;
    LinearLayout panel=card(this);round(panel,0xFFFFF7EA,17,true);panel.addView(pill(this,getString(R.string.spike_latest),AMBER,0xFFFFE9C5),lp(this,-2,-2));gap(panel,10);panel.addView(text(this,SpikeNotifications.summary(this,incident.latestSpikeCount,incident.spikeWindowSeconds),18,INK,true));gap(panel,6);panel.addView(muted(this,date(incident.latestSpikeAt)));addCard(content,panel);
  }
  private void recurrence(Incident incident){
    if(incident.previousIncidentId.isEmpty())return;
    LinearLayout panel=card(this);round(panel,0xFFFFF7EA,17,true);panel.addView(pill(this,getString(R.string.incident_recurrence_badge),AMBER,0xFFFFE9C5),lp(this,-2,-2));gap(panel,10);
    panel.addView(text(this,getString(R.string.incident_recurrence_explanation,incident.previousIncidentId),14,INK,true));gap(panel,7);panel.addView(muted(this,getString(R.string.incident_recurrence_hint)));gap(panel,12);
    panel.addView(button(this,getString(R.string.incident_recurrence_link,incident.previousIncidentId),false,()->openRemoteIncident(incident.previousIncidentId,false,1)));addCard(content,panel);
  }
  private void detail() {
    Incident i = store.incident(detailId); if (i == null) { detailId = null; renderBody(); return; }
    LogAnalyzer.Analysis a = i.analysis;
    TextView back = text(this, "←  Quay lại", 13, BRAND, true); back.setMinHeight(dp(this, 45));
    back.setOnClickListener(v -> backFromDetail()); content.addView(back);
    content.addView(label(this, i.id + " / " + i.source.toUpperCase(Locale.ROOT))); gap(content, 9);
    content.addView(text(this, shortException(a.exception), 26, INK, true)); gap(content, 12);
    LinearLayout badges = row(this); badges.addView(pill(this, a.severity, severityColor(a.severity), severityFill(a.severity)));
    TextView env = pill(this, i.environment, BRAND, SOFT); LinearLayout.LayoutParams ep = lp(this, -2, -2); ep.leftMargin = dp(this, 7);
    badges.addView(env, ep); content.addView(badges); gap(content, 10);content.addView(StatusBadge.create(this,i.status),lp(this,-2,-2));gap(content,15);recurrence(i);spikeSnapshot(i);reminderSnapshot(i);
    LinearLayout service = card(this); service.addView(text(this, i.service, 17, INK, true)); gap(service, 6);
    service.addView(pill(this, "DỰ ÁN · " + ProjectCatalog.display(i), BRAND, SOFT)); gap(service, 10);
    service.addView(text(this, "Người code: " + ProjectCatalog.author(i), 14, INK, true)); gap(service, 5);
    service.addView(muted(this, "DEMO".equals(i.codeAuthorSource) ? "Tên minh họa trong dữ liệu mẫu / thử."
        : "PRODUCER".equals(i.codeAuthorSource) ? "Tên do hệ thống gửi log cung cấp; chưa đối chiếu Git."
        : "MANUAL".equals(i.codeAuthorSource) ? "Tên do người nhập log cung cấp; chưa đối chiếu Git."
        : "Chưa có metadata tác giả; không suy đoán người code từ exception.")); gap(service, 9);
    service.addView(muted(this, "Máy nguồn: " + (i.sourceHost.isEmpty() ? ProjectCatalog.UNKNOWN : i.sourceHost)
        + "\nPhiên bản: " + (i.release.isEmpty() ? ProjectCatalog.UNKNOWN : i.release)
        + "\nLog và thông tin nguồn là mẫu đầu tiên được giữ để đối chiếu; bộ đếm và thời gian gần nhất vẫn được cập nhật khi lỗi lặp.")); gap(service, 12);
    service.addView(muted(this, i.occurrences + " lượt ghi nhận"));
    if (i.occurrences > 1 && i.sampleOccurredAt > 0) { gap(service, 6); service.addView(muted(this, "Thời gian mẫu log đang xem: " + date(i.sampleOccurredAt))); } gap(service, 14);
    service.addView(muted(this, "Người tiếp nhận: " + (i.owner.isEmpty() ? "Chưa có" : i.owner))); addCard(content, service);
    if (!i.status.equals("Mới") && canEdit(i)) {
      if (i.open()) content.addView(incidentAction(i,"✓ Đánh dấu đã xử lý",true,()->updateIncident(i,"Đã xử lý","")));
      else content.addView(incidentAction(i,"Mở lại sự cố",false,()->updateIncident(i,"Mới","")));
    } else if (!i.status.equals("Mới")) content.addView(muted(this, "Sự cố được cập nhật bởi Dev tiếp nhận: " + i.owner));
    if (i.resolvedAt > 0) { gap(content, 8); content.addView(muted(this, "Hoàn thành lúc: " + date(i.resolvedAt))); }
    gap(content, 16); notes(i);
    content.addView(button(this, "Làm mới chi tiết / phân tích", false, () -> openRemoteIncident(i.id, false,3))); gap(content, 12);
    LinearLayout interpretation = card(this); interpretation.addView(pill(this, "✦  DIỄN GIẢI TIẾNG VIỆT", BRAND, SOFT)); gap(interpretation, 13);
    if (!i.analysisStatus.isEmpty()) {
      String state = "SUCCEEDED".equals(i.analysisStatus) ? "Đã phân tích" : "DEAD".equals(i.analysisStatus) ? "Phân tích thất bại"
          : "PROCESSING".equals(i.analysisStatus) ? "Đang phân tích" : "RETRY_WAIT".equals(i.analysisStatus) ? "Chờ phân tích lại" : "Chờ AI phân tích";
      interpretation.addView(pill(this,state,"SUCCEEDED".equals(i.analysisStatus)?GREEN:"DEAD".equals(i.analysisStatus)?RED:AMBER,CANVAS)); gap(interpretation,10);
    }
    interpretation.addView(text(this, a.summary, 15, INK, true)); gap(interpretation, 12);
    if (!i.analysisProvider.isEmpty() || !i.analysisModel.isEmpty()) {
      interpretation.addView(text(this,"AI phân tích: " + i.analysisProvider + (i.analysisModel.isEmpty() ? "" : " · " + i.analysisModel),12,BRAND,true)); gap(interpretation,6);
    }
    if (i.analyzedAt > 0) { interpretation.addView(muted(this,"Phân tích lúc: " + date(i.analyzedAt))); gap(interpretation,8); }
    interpretation.addView(muted(this, i.diagnosisEngine + "\n" + (i.diagnosisNote.isEmpty() ? "Gợi ý cần được Dev xác minh" : i.diagnosisNote))); addCard(content, interpretation);
    if (i.hasAnalysisResult()) analysisCards(a);
    else { LinearLayout raw = card(this); raw.addView(text(this, "Chưa có phân tích AI", 17, INK, true)); gap(raw, 8); raw.addView(muted(this, "Bạn vẫn có thể xem đầy đủ log, nhận xử lý và ghi chú. Vị trí code lấy từ stack trace: " + a.location())); addCard(content, raw); }
    LinearLayout log = card(this); log.addView(text(this, "Stack trace", 16, INK, true)); gap(log, 7);
    log.addView(muted(this, "Đã che một số mẫu token, mật khẩu và email. Kiểm tra lại trước khi chia sẻ.")); gap(log, 10);
    String shown = a.log; if (!rawExpanded && shown.length() > 420) shown = shown.substring(0, 420) + "\n…";
    log.addView(code(shown)); gap(log, 10);
    log.addView(button(this, rawExpanded ? "Thu gọn log" : "Xem toàn bộ log", false, () -> { rawExpanded = !rawExpanded; renderBody(); })); addCard(content, log);
    LinearLayout timeline = card(this); timeline.addView(text(this, "Dấu thời gian ghi nhận", 16, INK, true)); gap(timeline, 12);
    timeline.addView(muted(this, "Phát sinh tại nguồn (log nhận gần nhất): " + (i.lastOccurredAt > 0 ? date(i.lastOccurredAt) : "Nguồn chưa gửi timestamp")
        + "\nServer / máy nhận log gần nhất: " + date(i.lastReceivedAt > 0 ? i.lastReceivedAt : i.lastSeen)
        + "\nThời gian chẩn đoán: " + (i.analyzedAt > 0 || i.analysisDurationMs > 0 ? i.analysisDurationMs + " ms" : "Chưa ghi nhận")
        + "\nGhi nhận đầu: " + date(i.firstSeen) + "\nGhi nhận gần nhất: " + date(i.lastSeen)
        + "\nCập nhật gần nhất: " + date(i.updatedAt))); addCard(content, timeline);
    gap(content, 10); content.addView(button(this, "Chia sẻ bản phân tích…", false, () -> {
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
    new UiDialog(this).setTitle("Chọn exception mẫu").setItems(labels, (d, n) -> {
      Incident selected = samples.get(n); logInput = selected.analysis.log; inputService = selected.service;
      inputProject = selected.project; inputAuthor = selected.codeAuthor;
      inputEnvironment = selected.environment; analysis = null; renderBody();
    }).show();
  }
  @Override protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if(noteImagesPanel!=null&&noteImagesPanel.onActivityResult(request,result,data))return;
    if(profilePanel!=null&&profilePanel.onActivityResult(request,result,data))return;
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
    title("DEV NOTIFICATIONS", "Thông báo", "Danh sách lỗi gửi đến bạn, có log gốc và kết quả AI khi sẵn sàng.");
    if (ServerConfig.hasSession(this)) {
      LinearLayout inbox = column(this); content.addView(inbox); notificationList.render(inbox);
    } else {
      notificationList.pause(); empty("Đăng nhập để xem thông báo", "Dùng tài khoản được cấp để xem danh sách noti, trạng thái đã đọc và mở đúng chẩn đoán AI. Có Quên mật khẩu trên form đăng nhập.");
    }
    section("Kết nối & nhận noti tự động", null, null); serverPanel();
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
    new UiDialog(this).setTitle("Bản xem trước · " + notice.recipient).setView(sc)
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
  private boolean canEdit(Incident incident) {
    org.json.JSONObject profile = ServerConfig.profile(this);
    return "ADMIN".equals(profile.optString("role")) || !incident.assignedDeveloperId.isEmpty() && incident.assignedDeveloperId.equals(profile.optString("id"));
  }
  private void invalidateIncidentViews() { incidentList.invalidate(); dashboard.invalidate(); statistics.invalidate(); if(developerTop!=null)developerTop.invalidate(); if(profilePanel!=null)profilePanel.invalidate(); }
  private TextView incidentAction(Incident incident,String title,boolean primary,Runnable click){
    TextView action=button(this,title,primary,click);action.setEnabled(!updating);
    if(updating&&incident.id.equals(updatingIncidentId)&&"status".equals(updateOperation))UiBusy.show(action,"Đang cập nhật server…");
    return action;
  }
  private void updateIncident(Incident incident, String status, String owner) {
    if (updating) { toast("Đang cập nhật server…"); return; }
    final ServerClient api = new ServerClient(this); updating = true;updateOperation="status";updatingIncidentId=incident.id; hideKeyboard();if(incident.id.equals(detailId))renderBody();
    new Thread(() -> {
      try { Incident changed = api.update(incident, status, "");
        runOnUiThread(() -> { updating = false; if (isDestroyed() || !api.isCurrent(this)) return;
          store = new MonitorStore(this); store.upsertRemote(changed, false); getSystemService(NotificationManager.class).cancel(incident.id+":reminder",0); invalidateIncidentViews(); confirmNotificationRead(incident.id,api,changed.readThroughId);
          if (incident.id.equals(detailId)) renderBody(); toast("Đã cập nhật trạng thái trên server");
        });
      } catch (Exception failure) { runOnUiThread(() -> { updating = false; if (isDestroyed() || !api.isCurrent(this)) return;
        if(incident.id.equals(detailId))renderBody();
        new UiDialog(this).setTitle("Chưa xác nhận cập nhật")
            .setMessage(failure instanceof ServerClient.ApiException ? failure.getMessage() : "Kiểm tra kết nối. Tải lại chi tiết hoặc thử lại để xác nhận trạng thái.")
            .setNegativeButton("Đóng", null).setPositiveButton("Tải lại chi tiết", (dialog, which) -> openRemoteIncident(incident.id, false)).show();
      }); }
    }, "loglens-status").start();
  }
  private void notes(Incident incident) {
    boolean editable = canEdit(incident);
    boolean awaitingClaim = "Mới".equals(incident.status) && incident.assignedDeveloperId.isEmpty();
    LinearLayout form = card(this);
    form.addView(text(this, getString(R.string.incident_note_title), 17, INK, true)); gap(form, 8);
    form.addView(muted(this, getString(R.string.incident_note_explanation))); gap(form, 12);
    if (editable || awaitingClaim) {
      if (!incident.id.equals(noteDraftFor)) { noteDraftFor = incident.id; noteDraft = incident.resolutionNote; }
    }
    form.addView(label(this, getString(R.string.incident_note_label))); gap(form, 7);
    EditText note = input(this, getString(R.string.incident_note_hint), editable || awaitingClaim ? noteDraft : incident.resolutionNote, true);
    note.setContentDescription(getString(R.string.incident_note_label));
    note.setMinLines(4); note.setMaxLines(10); note.setTypeface(Typeface.DEFAULT);
    note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(50000)});
    if (editable || awaitingClaim) {
      note.addTextChangedListener(watcher(value -> noteDraft = value));
      note.setEnabled(!updating);
    } else {
      note.setKeyListener(null); note.setTextIsSelectable(true);
      note.setHint(getString(R.string.incident_note_empty));
    }
    form.addView(note); gap(form, 10);
    if (!editable) {
      form.addView(muted(this, awaitingClaim ? getString(R.string.incident_note_claim_hint)
          : getString(R.string.incident_note_read_only, incident.owner.isEmpty() ? getString(R.string.incident_note_assignee) : incident.owner)));
      gap(form, 10);
    }
    if ("Mới".equals(incident.status)) {
      form.addView(incidentAction(incident, "Nhận xử lý", true, () -> updateIncident(incident, "Đang xử lý", "")));
      if (editable) gap(form, 10);
    }
    if (editable) {
      TextView save = button(this, getString(R.string.incident_note_save), true, () -> saveNote(incident));
      save.setEnabled(!updating);
      if (updating && incident.id.equals(updatingIncidentId) && "note".equals(updateOperation)) UiBusy.show(save, "Đang lưu…");
      form.addView(save);
    }
    if(noteImagesPanel!=null)noteImagesPanel.render(form,incident,editable);
    addCard(content, form);
  }
  private void saveNote(Incident incident) {
    if (!canEdit(incident)) { toast(getString(R.string.incident_note_claim_hint)); return; }
    if (updating) { toast("Đang cập nhật server…"); return; }
    final String text = noteDraft.trim(); final ServerClient api = new ServerClient(this); hideKeyboard(); updating = true;updateOperation="note";updatingIncidentId=incident.id;if(incident.id.equals(detailId))renderBody();
    new Thread(() -> {
      try { Incident changed = api.note(incident, "", "", text);
        runOnUiThread(() -> { updating = false; if (isDestroyed() || !api.isCurrent(this)) return;
          store = new MonitorStore(this); store.upsertRemote(changed, false); invalidateIncidentViews();
          if (incident.id.equals(noteDraftFor) && text.equals(noteDraft.trim())) noteDraft = changed.resolutionNote;
          if (incident.id.equals(detailId)) renderBody(); toast("Đã lưu ghi chú trên server");
        });
      } catch (Exception failure) { runOnUiThread(() -> { updating = false; if (isDestroyed() || !api.isCurrent(this)) return;
        if(incident.id.equals(detailId))renderBody();
        new UiDialog(this).setTitle("Chưa xác nhận lưu ghi chú")
            .setMessage(failure instanceof ServerClient.ApiException ? failure.getMessage() : "Chưa xác nhận lưu. Bản đang nhập được giữ lại để thử lại.")
            .setPositiveButton("Đã hiểu", null).show();
      }); }
    }, "loglens-note").start();
  }
  private void serverPanel() {
    LinearLayout c = card(this); c.addView(pill(this, "EXCEPTION → SERVER → CHẨN ĐOÁN → NOTI", BRAND, SOFT)); gap(c, 12);
    c.addView(text(this, ServerConfig.active(this) ? "Đang nhận cảnh báo server" : "Kết nối luồng tự động", 18, INK, true)); gap(c, 8);
    c.addView(muted(this, ServerConfig.url(this)));
    String error = ServerConfig.prefs(this).getString("error", ""); long last = ServerConfig.prefs(this).getLong("lastSync", 0);
    gap(c, 6); c.addView(muted(this, !error.isEmpty() ? "Chưa đồng bộ: " + error : last == 0 ? "Chưa đồng bộ server" : "Đồng bộ gần nhất: " + date(last)));
    gap(c, 12);
    c.addView(button(this, "Kiểm tra kết nối API", false, this::checkApi)); gap(c, 9);
    c.addView(button(this, ServerConfig.active(this) ? "Dừng nhận noti tự động" : "Bật nhận noti tự động", true, () -> {
      if (ServerConfig.active(this)) { stopService(new Intent(this, ServerSyncService.class)); ServerConfig.prefs(this).edit().putBoolean("running", false).apply(); render(); }
      else startMonitoring();
    })); gap(c, 9); c.addView(button(this, "Đồng bộ ngay", false, this::syncOnce)); gap(c, 12);
    c.addView(text(this, "Push Firebase (FCM)", 15, INK, true)); gap(c, 6);
    c.addView(muted(this, ServerConfig.prefs(this).getString("pushState", PushSupport.available() ? "Đã có SDK; chờ cấu hình Firebase và backend đăng ký thiết bị" : "Bản app này chưa có Firebase; cần cài bản đã cấu hình để nhận push."))); gap(c, 9);
    c.addView(button(this, ServerConfig.prefs(this).getBoolean("pushEnabled", false) ? "Tắt push FCM" : "Bật / đăng ký push FCM", false, () -> {
      if (ServerConfig.prefs(this).getBoolean("pushEnabled", false)) PushSupport.disable(this);
      else if (!IncidentNotifications.systemAllowed(this)) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
          requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 56);
        else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        return;
      }
      else PushSupport.enable(this); renderBody();
    })); addCard(content, c);
  }
  private void checkApi() {
    toast("Đang kiểm tra kết nối server…");
    final ServerClient api;
    try { api = new ServerClient(this); } catch (IllegalArgumentException error) { toast(error.getMessage()); return; }
    new Thread(() -> {
      try {
        org.json.JSONObject info = api.connectionInfo();
        String name = info.optString("application", "LogLensBE"), version = info.optString("version", "");
        runOnUiThread(() -> { if (!isDestroyed() && api.isCurrent(this)) new UiDialog(this)
            .setTitle("Đã kết nối server")
            .setMessage(name + (version.isEmpty() ? "" : " · " + version) + "\n" + api.baseUrl()
                + "\n\nBackend đã phản hồi. Đăng nhập Dev để tải dữ liệu ứng dụng.")
            .setPositiveButton("Đóng", null).show(); });
      } catch (Exception error) { runOnUiThread(() -> { if (!isDestroyed() && api.isCurrent(this)) new UiDialog(this)
          .setTitle("Chưa kết nối được server").setMessage(error.getMessage()).setPositiveButton("Đã hiểu", null).show(); }); }
    }, "loglens-connection").start();
  }
  private void appSettings(){hideKeyboard();startActivity(new Intent(this,SettingsActivity.class));}

  private void startMonitoring() {
    if (!ServerConfig.hasSession(this)) { accounts.show(); return; }
    IncidentNotifications.channels(this);
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 55); return;
    }
    if (!IncidentNotifications.systemAllowed(this)) {
      new UiDialog(this).setTitle("Cho phép thông báo LogLensApp")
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
    if (!ServerConfig.hasSession(this)) { accounts.show(); return; }
    toast("Đang cập nhật hộp thư server…");
    new Thread(() -> {
      try {
        ServerSync.Batch batch = ServerSync.fetch(this);
        runOnUiThread(() -> { if (isDestroyed()) return;
          int count = ServerSync.apply(this, batch); store = new MonitorStore(this); render(); toast("Đã cập nhật hộp thư · " + count + " thông báo");
        });
      } catch (Exception error) { runOnUiThread(() -> { if (isDestroyed()) return;
          ServerConfig.prefs(this).edit().putString("error", error.getMessage() == null ? "Không kết nối được" : error.getMessage()).apply(); render(); toast("Chưa đồng bộ được. Kiểm tra kết nối và phiên đăng nhập Dev.");
        }); }
    }, "loglens-sync-once").start();
  }
  private void about() {
    new UiDialog(this).setTitle("LogLensApp")
        .setMessage("Ứng dụng giám sát exception tập trung. Dữ liệu tổng quan và chẩn đoán được cung cấp bởi backend LogLens.")
        .setPositiveButton("Đóng", null).show();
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
  private void toast(String s) { UiToast.makeText(this, s, Toast.LENGTH_LONG).show(); }
  private String shortException(String full) { return full.substring(full.lastIndexOf('.') + 1); }
  private String date(long value) { return new SimpleDateFormat("HH:mm · dd/MM/yyyy", Locale.getDefault()).format(new Date(value)); }
  private String relative(long timestamp) {
    long minutes = Math.max(0, (System.currentTimeMillis() - timestamp) / 60000);
    return minutes == 0 ? "vừa xong" : minutes < 60 ? minutes + " phút trước" : minutes / 60 + " giờ trước";
  }
  @Override public void onBackPressed() {
    if(drawerMenu!=null&&drawerMenu.closeIfOpen())return;
    if(loadingDetailId!=null){cancelDetailLoading();return;}
    detailRequestVersion++;
    if (detailId != null) { backFromDetail(); }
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
      paint.setTextSize(sp(getContext(),10)); paint.setTextAlign(Paint.Align.CENTER);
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
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final long[] totals = new long[3];
    private final String[] labels = {"Nghiêm trọng", "Cao", "Trung bình"}; private final int[] colors = {RED, AMBER, BRAND};
    SeverityChart(android.content.Context c, List<Incident> rows) {
      super(c); for (Incident i : rows) for (int n = 0; n < 3; n++) if (i.analysis.severity.equals(labels[n])) totals[n] += i.occurrences;
      setContentDescription("Lượt lỗi: nghiêm trọng " + totals[0] + ", cao " + totals[1] + ", trung bình " + totals[2]);
    }
    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas); float density = getResources().getDisplayMetrics().density;
      long max = Math.max(1, Math.max(totals[0], Math.max(totals[1], totals[2])));
      float left = 91 * density, right = getWidth() - 37 * density;
      for (int n = 0; n < 3; n++) {
        float y = (n * 33 + 12) * density; paint.setTextSize(10 * getResources().getDisplayMetrics().scaledDensity);
        paint.setColor(MUTED); canvas.drawText(labels[n], 0, y + 4 * density, paint);
        paint.setColor(CANVAS); canvas.drawRoundRect(left, y - 5 * density, right, y + 5 * density, 5 * density, 5 * density, paint);
        if (totals[n] > 0) { paint.setColor(colors[n]); canvas.drawRoundRect(left, y - 5 * density,
            left + (right - left) * totals[n] / max, y + 5 * density, 5 * density, 5 * density, paint); }
        paint.setColor(INK); canvas.drawText(Long.toString(totals[n]), right + 8 * density, y + 4 * density, paint);
      }
    }
  }
}
