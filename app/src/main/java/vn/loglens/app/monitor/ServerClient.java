package vn.loglens.app.monitor;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** HTTP adapter. Field mapping is IncidentJson; paths and limits are ApiSettings. */
public final class ServerClient {
  public static final class ApiException extends IOException {
    public final int status;
    public final int retrySeconds;
    ApiException(int status, String retryAfter) { super(status == 401 ? "Token hết hạn hoặc không hợp lệ (401)" : status == 403 ? "Không có quyền gọi API (403)"
        : status == 404 ? "Không tìm thấy API / dữ liệu (404)" : status == 429 ? "Server giới hạn tần suất (429); thử lại sau" : "Server HTTP " + status);
      this.status = status; int seconds = 0;
      try { seconds = Integer.parseInt(retryAfter); } catch (NumberFormatException ignored) { /* Normal network backoff if absent or an HTTP date. */ }
      retrySeconds = Math.min(3600, Math.max(0, seconds));
    }
  }
  private final String base, key;
  private final ApiSettings settings;
  public String baseUrl() { return base; }
  public ServerClient(Context c) { this(ServerConfig.snapshot(c), ApiSettings.load(c)); }
  private ServerClient(String[] config, ApiSettings settings) { this(config[0], config[1], settings); }
  public boolean isCurrent(Context c) { String[] config = ServerConfig.snapshot(c); return base.equals(config[0]) && key.equals(config[1]); }
  public ServerClient(String base, String key) { this(base, key, new ApiSettings()); }
  public ServerClient(String base, String key, ApiSettings settings) {
    this.base = ServerConfig.validateUrl(base); this.key = key.trim(); this.settings = settings;
    if (this.key.isEmpty() || key.contains("\r") || key.contains("\n")) throw new IllegalArgumentException("Bearer token không hợp lệ");
  }
  private JSONObject request(String method, String path, JSONObject body, int... expected) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
    try {
      c.setConnectTimeout(settings.connectTimeoutMs); c.setReadTimeout(settings.readTimeoutMs); c.setInstanceFollowRedirects(false);
      c.setRequestMethod(method); c.setRequestProperty("Authorization", "Bearer " + key); c.setRequestProperty("Accept", "application/json");
      c.setRequestProperty("X-LogLens-Contract", "1.0");
      if (body != null) {
        c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
      }
      int code = c.getResponseCode(); boolean ok = false; for (int n : expected) ok |= code == n;
      if (!ok) throw new ApiException(code, c.getHeaderField("Retry-After"));
      if (code == 204) return new JSONObject();
      try (InputStream input = c.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
        byte[] buffer = new byte[4096]; int read;
        while ((read = input.read(buffer)) >= 0) {
          if (bytes.size() + read > 4 * 1024 * 1024) throw new IOException("Mỗi trang API vượt 4 MB; giảm pageSize");
          bytes.write(buffer, 0, read);
        }
        try { return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8)); }
        catch (JSONException error) { throw new IOException("API trả JSON khác hợp đồng LogLensApp"); }
      }
    } finally { c.disconnect(); }
  }
  public void health() throws Exception {
    if (!"ok".equals(request("GET", settings.path("health"), null, 200).optString("status"))) throw new IOException("Health API chưa trả status=ok");
  }
  private JSONArray pages(String endpoint, String arrayKey) throws Exception {
    JSONArray all = new JSONArray(); Set<String> seen = new HashSet<>(); String cursor = "";
    for (int page = 0; page < settings.maxPages; page++) {
      JSONObject response = request("GET", settings.path(endpoint) + "?limit=" + settings.pageSize + (cursor.isEmpty() ? "" : "&cursor=" + ApiSettings.encode(cursor)), null, 200);
      JSONArray rows = response.getJSONArray(arrayKey);
      for (int n = 0; n < rows.length(); n++) all.put(rows.get(n));
      if (response.isNull("nextCursor") || response.optString("nextCursor").isEmpty()) return all;
      cursor = response.getString("nextCursor");
      if (!seen.add(cursor)) throw new IOException("API lặp nextCursor; chưa áp dụng kết quả dở dang");
    } throw new IOException("API vượt giới hạn số trang; tăng maxPages sau khi kiểm tra backend");
  }
  private Incident incident(JSONObject row) throws JSONException {
    Incident i = IncidentJson.decode(row); i.remoteId = i.id; i.remoteBaseUrl = base; return i;
  }
  public List<Incident> fetch() throws Exception {
    JSONArray rows = pages("incidents", "incidents"); List<Incident> result = new ArrayList<>(); Set<String> ids = new HashSet<>();
    for (int n = 0; n < rows.length(); n++) { Incident i = incident(rows.getJSONObject(n)); if (!ids.add(i.id)) throw new IOException("API trùng incident ID giữa các trang"); result.add(i); } return result;
  }
  public Incident get(String id) throws Exception { return incident(request("GET", settings.path("incident", id), null, 200)); }
  public List<String> projects() throws Exception {
    JSONArray rows = pages("projects", "projects"); List<String> names = new ArrayList<>();
    for (int n = 0; n < rows.length(); n++) { String p = ProjectCatalog.normalize(rows.getString(n)); if (!p.isEmpty() && !names.contains(p)) names.add(p); } return names;
  }
  private void sameServer(Incident i) throws IOException { if (!base.equals(i.remoteBaseUrl)) throw new IOException("Sự cố thuộc server khác. Đổi lại cấu hình trước khi cập nhật."); }
  public Incident update(Incident i, String status, String owner) throws Exception {
    sameServer(i); return incident(request("POST", settings.path("status", i.remoteId), new JSONObject().put("status", status).put("owner", owner), 200));
  }
  public Incident note(Incident i, String noteId, String actor, String text) throws Exception {
    sameServer(i); return incident(request("POST", settings.path("notes", i.remoteId), new JSONObject().put("noteId", noteId).put("actor", actor).put("text", text), 200, 201));
  }
  public void demo(String kind, String eventId, String project) throws Exception {
    request("POST", settings.path("demoEvents"), new JSONObject().put("kind", kind).put("eventId", eventId).put("project", project), 200, 202);
  }
  public List<MonitorStore.Alert> notifications() throws Exception {
    JSONArray rows = pages("notifications", "notifications"); List<MonitorStore.Alert> result = new ArrayList<>();
    for (int n = 0; n < rows.length(); n++) {
      JSONObject row = rows.getJSONObject(n); MonitorStore.Alert a = new MonitorStore.Alert();
      a.remoteId = row.getString("id"); a.remoteBaseUrl = base; a.id = "API:" + a.remoteId;
      a.incidentId = row.getString("incidentId"); a.recipient = row.getString("recipient"); a.body = row.getString("body");
      a.createdAt = row.getLong("createdAt"); a.read = row.getBoolean("read"); result.add(a);
    } return result;
  }
  public void read(MonitorStore.Alert a) throws Exception {
    if (!base.equals(a.remoteBaseUrl)) throw new IOException("Thông báo thuộc server khác");
    request("POST", settings.path("notificationRead", a.remoteId), new JSONObject().put("read", true), 200, 204);
  }
  public void registerDevice(String id, String token) throws Exception {
    request("POST", settings.path("devices"), new JSONObject().put("installationId", id).put("token", token).put("platform", "android").put("provider", "fcm"), 200, 201, 204);
  }
  public void removeDevice(String id) throws Exception { request("DELETE", settings.path("device", id), null, 200, 204); }
}
