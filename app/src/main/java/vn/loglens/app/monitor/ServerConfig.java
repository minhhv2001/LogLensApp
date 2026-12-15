package vn.loglens.app.monitor;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.URI;

public final class ServerConfig {
    private static final String API_PATH = "/loglens/api/v1";

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("loglens_server_v1", Context.MODE_PRIVATE);
    }

    public static boolean configured(Context c) {
        return prefs(c).getBoolean("configured", ApiSettings.load(c).autoConnect);
    }

    /** Move the retired Ubuntu address once; preserve localhost and other user-selected servers. */
    public static synchronized void migrateUbuntuTest(Context c) {
        if (prefs(c).getBoolean("ubuntuHost201v275", false)) {
            return;
        }
        boolean oldHost = false;
        try {
            String saved = prefs(c).getString("url", "");
            oldHost = "192.168.100.200".equals(URI.create(saved).getHost());
        } catch (IllegalArgumentException invalid) {
            // An unrelated invalid setting is left for the user to correct.
        }
        if (oldHost) {
            c.stopService(new android.content.Intent(c, ServerSyncService.class));
            save(c, ApiSettings.load(c).baseUrl, "");
            prefs(c).edit().putBoolean("running", false).putLong("lastSync", 0).putString("error", "").apply();
            c.getSystemService(android.app.NotificationManager.class).cancelAll();
        }
        prefs(c).edit().putBoolean("ubuntuHost201v275", true).apply();
    }

    public static String url(Context c) {
        String value = prefs(c).getString("url", ApiSettings.load(c).baseUrl);
        if (!prefs(c).contains("configured") &&
                ("http://10.0.2.2:8787".equals(value) || "http://localhost:8787".equals(value))) {
            value = ApiSettings.load(c).baseUrl;
        }
        if ("http://10.0.2.2:1703/loglens".equals(value) || "http://localhost:1703/loglens".equals(value)) {
            value = ApiSettings.load(c).baseUrl;
        }
        if (value.endsWith("/loglens/api")) {
            value += "/v1";
        }
        return resolveLocalhost(validateUrl(value));
    }

    public static String address(Context c) {
        String value = url(c);
        return value.endsWith(API_PATH) ? value.substring(0, value.length() - API_PATH.length()) : value;
    }

    /**
     * Android emulator loopback belongs to the emulator; 10.0.2.2 reaches the host PC.
     */
    public static String resolveLocalhost(String value) {
        URI uri = URI.create(value);
        String hardware = android.os.Build.HARDWARE, product = android.os.Build.PRODUCT;
        boolean emulator = "ranchu".equals(hardware) || "goldfish".equals(hardware)
                || (product != null && (product.contains("sdk") || product.contains("emulator")));
        if (emulator && "localhost".equalsIgnoreCase(uri.getHost())) {
            try {
                return new URI(uri.getScheme(), null, "10.0.2.2", uri.getPort(), uri.getPath(), null, null).toString();
            } catch (java.net.URISyntaxException error) {
                throw new IllegalArgumentException("URL localhost không hợp lệ", error);
            }
        }
        return value;
    }

    public static String key(Context c) {
        String key = prefs(c).getString("key", "");
        return "demo-dev-key".equals(key) ? "" : key;
    }

    public static int pollSeconds(Context c) {
        return prefs(c).getInt("pollSeconds", ApiSettings.load(c).pollSeconds);
    }

    public static boolean inbox(Context c) {
        return true;
    }

    /**
     * Stable for this app installation, independent of login and FCM token refresh.
     */
    public static synchronized String installationId(Context c) {
        String id = prefs(c).getString("installationId", "");
        if (!id.matches("[A-Za-z0-9_-]{8,255}")) {
            id = java.util.UUID.randomUUID().toString();
            if (!prefs(c).edit().putString("installationId", id).commit()) {
                throw new IllegalStateException("Chưa lưu được mã thiết bị");
            }
        }
        return id;
    }

    /**
     * Scope notification metadata by both server and personal bearer token.
     */
    public static String notificationScope(String base, String key) {
        try {
            byte[] bytes = java.security.MessageDigest.getInstance("SHA-256")
                    .digest((base + "\n" + key).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder value = new StringBuilder();
            for (byte b : bytes) {
                value.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            }
            return value.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static String notificationScope(String base, String key, String device) {
        return notificationScope(base, key + "\ninstallation:" + device);
    }

    public static String notificationScope(Context c) {
        String[] config = snapshot(c);
        String developer = profile(c).optString("id", "");
        return developer.isEmpty() ? notificationScope(config[0], config[1], installationId(c)) : notificationScope(
                config[0], "developer:" + developer);
    }

    public static long unreadNotifications(Context c) {
        return prefs(c).getLong("notificationUnread:" + notificationScope(c), 0);
    }

    public static void unreadNotifications(Context c, long count) {
        prefs(c).edit().putLong("notificationUnread:" + notificationScope(c), Math.max(0, count)).apply();
    }

    public static boolean projects(Context c) {
        return true;
    }

    public static boolean active(Context c) {
        return prefs(c).getBoolean("running", false)
                && System.currentTimeMillis() - prefs(c).getLong("lastTick", 0) <
                Math.max(30000, (pollSeconds(c) + 20L) * 1000);
    }

    public static String validateUrl(String value) {
        URI uri = URI.create(value.trim());
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || uri.getPort() > 65535 || uri.getPort() == 0 ||
                (uri.getPath() != null && !uri.getPath().isEmpty() && (!uri.getPath().matches("/[A-Za-z0-9_/.\\-]*")
                        || uri.getPath().contains(".."))) || uri.getRawAuthority().contains("\\")) {
            throw new IllegalArgumentException("URL không hợp lệ");
        }
        if (!"https".equals(uri.getScheme()) && !("http".equals(uri.getScheme())
                && (uri.getHost().equals("10.0.2.2") || uri.getHost().equals("127.0.0.1") ||
                uri.getHost().equals("localhost") || uri.getHost().equals("192.168.100.201")))) {
            throw new IllegalArgumentException("Dùng HTTPS; HTTP chỉ dành cho localhost và máy TEST 192.168.100.201");
        }
        String normalized = value.trim().replaceAll("/+$", "");
        return uri.getPath() == null || uri.getPath().isEmpty() || "/".equals(uri.getPath())
                ? normalized + API_PATH : normalized;
    }

    public static boolean hasSession(Context c) {
        return !key(c).isEmpty() && prefs(c).getLong("authExpiresAt", 0) > System.currentTimeMillis() &&
                prefs(c).contains("developerProfile");
    }

    public static org.json.JSONObject profile(Context c) {
        try {
            return new org.json.JSONObject(prefs(c).getString("developerProfile", "{}"));
        } catch (org.json.JSONException invalid) {
            return new org.json.JSONObject();
        }
    }

    public static synchronized void session(Context c, org.json.JSONObject response) throws org.json.JSONException {
        String token = response.getString("accessToken");
        long expires = response.getLong("expiresAt");
        org.json.JSONObject developer = response.getJSONObject("developer");
        if (!installationId(c).equals(response.optString("deviceId")) || token.isEmpty() ||
                expires <= System.currentTimeMillis() || developer.optString("id").isEmpty()) {
            throw new org.json.JSONException("Phiên đăng nhập thiếu dữ liệu");
        }
        String previous = profile(c).optString("id", "");
        if (!previous.isEmpty() && !previous.equals(developer.getString("id"))) {
            c.stopService(new android.content.Intent(c, ServerSyncService.class));
            c.getSystemService(android.app.NotificationManager.class).cancelAll();
            prefs(c).edit().remove("registeredToken").remove("registeredBase").remove("pushSeen")
                    .putBoolean("running", false).apply();
        }
        if (token.contains("\n") || token.contains("\r")) {
            throw new org.json.JSONException("Phiên đăng nhập thiếu dữ liệu");
        }
        // Commit the replacement token and profile together; listeners never see a half-cleared session.
        SharedPreferences.Editor editor = prefs(c).edit();
        if (!key(c).equals(token)) {
            editor.remove("registeredToken");
        }
        editor.putBoolean("configured", true).putString("url", validateUrl(url(c))).putString("key", token)
                .putString("developerProfile", developer.toString()).putLong("authExpiresAt", expires)
                .putBoolean("serverInbox", true).putLong("authRevision", System.nanoTime()).apply();
    }

    public static synchronized void updateProfile(Context c,
            org.json.JSONObject profile) throws org.json.JSONException {
        if (!hasSession(c) || !profile(c).getString("id").equals(profile.getString("id"))) {
            throw new org.json.JSONException("Hồ sơ không khớp tài khoản đăng nhập");
        }
        prefs(c).edit().putString("developerProfile", profile.toString()).apply();
    }

    public static synchronized void expireSession(Context c, String expectedBase, String expectedToken) {
        if (!url(c).equals(expectedBase) || !key(c).equals(expectedToken) ||
                prefs(c).getLong("authExpiresAt", 0) == 0) {
            return;
        }
        c.stopService(new android.content.Intent(c, ServerSyncService.class));
        prefs(c).edit().putLong("authExpiresAt", 0).putBoolean("running", false)
                .putLong("authRevision", System.nanoTime()).apply();
    }

    public static synchronized void clearSession(Context c) {
        c.stopService(new android.content.Intent(c, ServerSyncService.class));
        prefs(c).edit().remove("key").remove("developerProfile").remove("authExpiresAt").putBoolean("running", false)
                .putBoolean("pushEnabled", false).remove("registeredToken").putLong("authRevision", System.nanoTime())
                .apply();
        c.getSystemService(android.app.NotificationManager.class).cancelAll();
    }

    public static synchronized String[] snapshot(Context c) {
        return new String[]{url(c), key(c)};
    }

    public static synchronized void save(Context c, String url, String key) {
        if (key.contains("\n") || key.contains("\r")) {
            throw new IllegalArgumentException("Nhập Bearer token hợp lệ của server");
        }
        String target = validateUrl(url);
        String current;
        try {
            current = url(c);
        } catch (IllegalArgumentException invalid) {
            current = "";
        }
        boolean changed = !current.equals(resolveLocalhost(target));
        if (changed) {
            RememberedLogin.clear(c);
        }
        if (changed) {
            prefs(c).edit().remove("projectsCache").remove("projectsFetchedAt").putBoolean("pushEnabled", false)
                    .putString("pushState", "Cấu hình server đã đổi; bật lại push để đăng ký với server mới").apply();
        }
        if (!key(c).equals(key.trim()) || changed) {
            prefs(c).edit().remove("registeredToken").remove("developerProfile").remove("authExpiresAt").apply();
        }
        prefs(c).edit().putBoolean("configured", true).putString("url", target).putString("key", key.trim())
                .apply();
    }
}
