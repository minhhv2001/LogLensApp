package vn.loglens.app.monitor;

import android.content.Context;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** One mapping between the mobile app and the agreed backend contract. No production secrets. */
public final class ApiSettings {
  public String baseUrl = "http://10.0.2.2:8787", demoToken = "demo-dev-key";
  public int connectTimeoutMs = 6000, readTimeoutMs = 12000, pollSeconds = 5, pageSize = 100, maxPages = 50;
  private final Map<String, String> endpoints = new LinkedHashMap<>();
  public ApiSettings() {
    String[] keys = {"health","projects","incidents","incident","status","notes","notifications","notificationRead","devices","device","demoEvents"};
    String[] paths = {"/api/health","/api/projects","/api/incidents","/api/incidents/{id}","/api/incidents/{id}/status","/api/incidents/{id}/notes",
        "/api/notifications","/api/notifications/{id}/read","/api/devices","/api/devices/{id}","/api/demo/events"};
    for (int n = 0; n < keys.length; n++) endpoints.put(keys[n], paths[n]);
  }
  public static ApiSettings load(Context context) {
    try (InputStream in = context.getAssets().open("backend.json")) {
      java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(); byte[] chunk = new byte[4096]; int n;
      while ((n = in.read(chunk)) >= 0) bytes.write(chunk, 0, n);
      JSONObject json = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8)); ApiSettings s = new ApiSettings();
      s.baseUrl = ServerConfig.validateUrl(json.getString("baseUrl")); s.demoToken = json.optString("demoToken", "");
      s.connectTimeoutMs = integer(json, "connectTimeoutMs", 1000, 30000); s.readTimeoutMs = integer(json, "readTimeoutMs", 1000, 60000);
      s.pollSeconds = integer(json, "pollSeconds", 5, 300); s.pageSize = integer(json, "pageSize", 1, 500); s.maxPages = integer(json, "maxPages", 1, 100);
      JSONObject paths = json.getJSONObject("endpoints");
      for (String key : s.endpoints.keySet()) {
        String path = paths.getString(key);
        if (!path.startsWith("/") || path.startsWith("//") || path.contains("..") || path.contains("?") || path.contains("#") || path.contains("\\")
            || !path.matches("/[A-Za-z0-9_/{}/.\\-]*")) throw new IllegalArgumentException("Invalid endpoint: " + key);
        s.endpoints.put(key, path);
      } return s;
    } catch (Exception error) { throw new IllegalStateException("Kiểm tra app/src/main/assets/backend.json", error); }
  }
  private static int integer(JSONObject j, String key, int min, int max) throws JSONException {
    int n = j.getInt(key); if (n < min || n > max) throw new IllegalArgumentException(key); return n;
  }
  public String path(String key) { String path = endpoints.get(key); if (path == null) throw new IllegalArgumentException(key); return path; }
  public String path(String key, String id) { return path(key).replace("{id}", encode(id)); }
  public static String encode(String s) { try { return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (java.io.UnsupportedEncodingException impossible) { throw new IllegalStateException(impossible); } }
}
