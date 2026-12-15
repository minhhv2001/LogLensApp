package vn.loglens.app.monitor;

import android.content.Context;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

import org.json.*;

/**
 * One mapping between the mobile app and the agreed backend contract. No production secrets.
 */
public final class ApiSettings {
    public static final String DEFAULT_BASE_URL = "http://192.168.100.200:1702/loglens/api/v1";
    public String baseUrl = ServerConfig.resolveLocalhost(DEFAULT_BASE_URL);
    public boolean autoConnect = true;
    public int connectTimeoutMs = 6000;
    public int readTimeoutMs = 12000;
    public int pollSeconds = 5;
    public int pageSize = 100;
    public int maxPages = 50;
    private final Map<String, String> endpoints = new LinkedHashMap<>();

    public ApiSettings() {
        String[] keys = {"dashboard", "health", "projects", "incidents", "incident", "status", "notes", "notifications", "notificationRead", "notificationReadAll", "notificationReadIncident", "devices", "device", "demoEvents"};
        String[] paths = {"/dashboard", "/", "/projects", "/incidents", "/incidents/{id}", "/incidents/{id}/status", "/incidents/{id}/notes",
                "/notifications", "/notifications/{id}/read", "/notifications/read-all", "/notifications/incident/{id}/read", "/devices", "/devices/{id}", "/demo/events"};
        for (int n = 0; n < keys.length; n++) {
            endpoints.put(keys[n], paths[n]);
        }
        endpoints.put("profile", "/developers/me");
        endpoints.put("profileAvatar", "/developers/me/avatar");
        endpoints.put("statistics", "/statistics");
        endpoints.put("developerTop", "/statistics/developers/top");
        endpoints.put("notificationChanges", "/notifications/changes");
        endpoints.put("noteImages", "/incidents/{id}/note-images");
        String[] authKeys = {"login", "me", "logout", "passwordCode", "passwordChange", "emailCode", "emailVerify", "passwordForgot", "passwordReset"};
        String[] authPaths = {"/auth/login", "/auth/me", "/auth/logout", "/auth/password/send-code", "/auth/password/change", "/auth/email/send-code", "/auth/email/verify", "/auth/password/forgot", "/auth/password/reset"};
        for (int n = 0; n < authKeys.length; n++) {
            endpoints.put(authKeys[n], authPaths[n]);
        }
    }

    public static ApiSettings load(Context context) {
        try (InputStream in = context.getAssets().open("backend.json")) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            while ((n = in.read(chunk)) >= 0) {
                bytes.write(chunk, 0, n);
            }
            JSONObject json = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            ApiSettings s = new ApiSettings();
            s.baseUrl = ServerConfig.resolveLocalhost(ServerConfig.validateUrl(json.getString("baseUrl")));
            s.autoConnect = json.optBoolean("autoConnect", true);
            s.connectTimeoutMs = integer(json, "connectTimeoutMs", 1000, 30000);
            s.readTimeoutMs = integer(json, "readTimeoutMs", 1000, 60000);
            s.pollSeconds = integer(json, "pollSeconds", 5, 300);
            s.pageSize = integer(json, "pageSize", 1, 100);
            s.maxPages = integer(json, "maxPages", 1, 100);
            JSONObject paths = json.getJSONObject("endpoints");
            for (String key : s.endpoints.keySet()) {
                String path = paths.getString(key);
                if (!path.startsWith("/") || path.startsWith("//") || path.contains("..") || path.contains("?") ||
                        path.contains("#") || path.contains("\\")
                        || !path.matches("/[A-Za-z0-9_/{}/.\\-]*")) {
                    throw new IllegalArgumentException("Invalid endpoint: " + key);
                }
                s.endpoints.put(key, path);
            }
            return s;
        } catch (Exception error) {
            throw new IllegalStateException("Kiểm tra app/src/main/assets/backend.json", error);
        }
    }

    private static int integer(JSONObject j, String key, int min, int max) throws JSONException {
        int n = j.getInt(key);
        if (n < min || n > max) {
            throw new IllegalArgumentException(key);
        }
        return n;
    }

    public String path(String key) {
        String path = endpoints.get(key);
        if (path == null) {
            throw new IllegalArgumentException(key);
        }
        return path;
    }

    public String path(String key, String id) {
        return path(key).replace("{id}", encode(id));
    }

    public static String encode(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
