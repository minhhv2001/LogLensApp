package vn.loglens.app.monitor;

import android.content.Context;
import android.content.SharedPreferences;
import java.net.URI;

public final class ServerConfig {
  public static SharedPreferences prefs(Context c) { return c.getSharedPreferences("loglens_server_v1", Context.MODE_PRIVATE); }
  public static String url(Context c) { return prefs(c).getString("url", ApiSettings.load(c).baseUrl); }
  public static String key(Context c) { return prefs(c).getString("key", ApiSettings.load(c).demoToken); }
  public static int pollSeconds(Context c) { return prefs(c).getInt("pollSeconds", ApiSettings.load(c).pollSeconds); }
  public static boolean inbox(Context c) { return prefs(c).getBoolean("serverInbox", false); }
  public static boolean projects(Context c) { return prefs(c).getBoolean("serverProjects", false); }
  public static boolean active(Context c) { return prefs(c).getBoolean("running", false)
      && System.currentTimeMillis() - prefs(c).getLong("lastTick", 0) < Math.max(30000, (pollSeconds(c) + 20L) * 1000); }
  public static String validateUrl(String value) {
    URI uri = URI.create(value.trim());
    if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
        || uri.getPort() > 65535 || uri.getPort() == 0 || (uri.getPath() != null && !uri.getPath().isEmpty() && (!uri.getPath().matches("/[A-Za-z0-9_/.\\-]*")
        || uri.getPath().contains(".."))) || uri.getRawAuthority().contains("\\")) throw new IllegalArgumentException("URL không hợp lệ");
    if (!"https".equals(uri.getScheme()) && !("http".equals(uri.getScheme())
        && (uri.getHost().equals("10.0.2.2") || uri.getHost().equals("127.0.0.1") || uri.getHost().equals("localhost"))))
      throw new IllegalArgumentException("Dùng HTTPS; HTTP chỉ dành cho server local demo");
    return value.trim().replaceAll("/+$", "");
  }
  public static synchronized String[] snapshot(Context c) { return new String[]{url(c), key(c)}; }
  public static synchronized void save(Context c, String url, String key) {
    if (key.trim().isEmpty() || key.contains("\n") || key.contains("\r")) throw new IllegalArgumentException("Nhập Bearer token hợp lệ của server");
    if (!url(c).equals(validateUrl(url))) prefs(c).edit().remove("projectsCache").putBoolean("pushEnabled", false).putString("pushState", "Cấu hình server đã đổi; bật lại push để đăng ký với server mới").apply();
    if (!key(c).equals(key.trim())) prefs(c).edit().remove("registeredToken").apply();
    prefs(c).edit().putString("url", validateUrl(url)).putString("key", key.trim()).apply();
  }
}
