package vn.loglens.app.monitor;

import android.content.Context;
import java.util.*;
import java.util.concurrent.Executors;

/** Transport-independent push entry point; FCM implementation is an optional build source set. */
public final class PushSupport {
  private static final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
  private PushSupport() {}
  public static boolean available() {
    try { Class.forName("vn.loglens.app.push.FcmBridge"); return true; } catch (ClassNotFoundException error) { return false; }
  }
  public static void resume(Context c) { if (ServerConfig.prefs(c).getBoolean("pushEnabled", false)) enable(c); }
  public static void enable(Context c) {
    try {
      Class<?> bridge = Class.forName("vn.loglens.app.push.FcmBridge");
      bridge.getMethod("enable", Context.class).invoke(null, c.getApplicationContext());
    } catch (Exception error) {
      ServerConfig.prefs(c).edit().putBoolean("pushEnabled", false).putString("pushState", available() ? "Thiếu hoặc sai cấu hình Firebase; kiểm tra file cấu hình rồi cài lại app" : "APK này chưa có Firebase. Cần cài bản app đã cấu hình Firebase.").apply();
    }
  }
  public static void token(Context c, String token) {
    if (!ServerConfig.prefs(c).getBoolean("pushEnabled", false)) return;
    ServerConfig.prefs(c).edit().putString("pushToken", token).remove("registeredToken").putString("pushState", "Đã có token; đang đăng ký với backend").apply();
    worker.execute(() -> { try { registerIfNeeded(c, new ServerClient(c)); } catch (Exception error) { state(c, "Chưa đăng ký được thiết bị; mở Đồng bộ ngay để thử lại"); } });
  }
  public static synchronized void registerIfNeeded(Context c, ServerClient api) throws Exception {
    android.content.SharedPreferences p = ServerConfig.prefs(c);
    if (!ServerConfig.hasSession(c) || !p.getBoolean("pushEnabled", false) || !api.isCurrent(c)) return;
    String token = p.getString("pushToken", ""); if (token.isEmpty()) return;
    if (token.equals(p.getString("registeredToken", "")) && api.baseUrl().equals(p.getString("registeredBase", ""))) return;
    String id = ServerConfig.installationId(c);
    api.registerDevice(id, token);
    if (p.getBoolean("pushEnabled", false) && api.isCurrent(c) && token.equals(p.getString("pushToken", "")))
      p.edit().putString("registeredToken", token).putString("registeredBase", api.baseUrl()).putString("pushState", "Đã đăng ký thiết bị với backend; chờ thông báo FCM").apply();
  }
  public static void disable(Context c) {
    android.content.SharedPreferences p = ServerConfig.prefs(c); String id = p.getString("installationId", "");
    String base = p.getString("registeredBase", ""); ServerClient api = new ServerClient(c);
    p.edit().putBoolean("pushEnabled", false).remove("registeredToken").putString("pushState", "Push đã tắt trên thiết bị").apply();
    try { Class.forName("vn.loglens.app.push.FcmBridge").getMethod("disable", Context.class).invoke(null, c); } catch (Exception ignored) { /* No push SDK in the polling build. */ }
    if (!id.isEmpty() && base.equals(api.baseUrl())) worker.execute(() -> {
      try { api.removeDevice(id); } catch (Exception error) { state(c, "Push đã tắt cục bộ; backend chưa xác nhận hủy thiết bị, cần gọi DELETE /devices/{id}"); }
    });
  }
  public static void state(Context c, String state) { ServerConfig.prefs(c).edit().putString("pushState", state).apply(); }
  public static synchronized boolean receive(Context c, Map<String, String> data) {
    android.content.SharedPreferences p = ServerConfig.prefs(c);
    String id = data.get("incidentId"), event = data.get("eventId"), type = data.get("type");
    if (!ServerConfig.hasSession(c) || !p.getBoolean("pushEnabled", false) || !ServerConfig.url(c).equals(p.getString("registeredBase", ""))
        || id == null || !id.matches("[A-Za-z0-9_.:-]{1,200}") || event == null || !event.matches("[A-Za-z0-9_.:-]{1,200}")
        || !("incident.created".equals(type) || "incident.updated".equals(type))) return false;
    if(!ServerConfig.profile(c).optString("id").equals(data.get("recipientId")) || NotificationReadQueue.wasViewed(c,ServerConfig.notificationScope(c),id))return false;
    // Payload cannot select a URL, token or run a command; only navigate by incident ID.
    String key = ServerConfig.notificationScope(c) + "|" + event;
    List<String> seen = new ArrayList<>(Arrays.asList(p.getString("pushSeen", "").split("\n")));
    if (seen.contains(key)) return false;
    seen.add(key); while (seen.size() > 100) seen.remove(0);
    p.edit().putString("pushSeen", String.join("\n", seen)).apply();
    IncidentNotifications.pending(c,id,ServerConfig.url(c),data.get("project"),data.get("environment"),data.get("codeAuthor"),data.get("severity"),data.get("analysisStatus")); return true;
  }
}
