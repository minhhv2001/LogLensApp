package vn.loglens.app.monitor;

import android.content.Context;

import java.util.*;
import java.util.concurrent.Executors;

/**
 * Transport-independent push entry point; FCM implementation is an optional build source set.
 */
public final class PushSupport {
    private static final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();

    private PushSupport() {
    }

    public static boolean available() {
        try {
            Class.forName("vn.loglens.app.push.FcmBridge");
            return true;
        } catch (ClassNotFoundException error) {
            return false;
        }
    }

    public static void resume(Context c) {
        if (ServerConfig.prefs(c).getBoolean("pushEnabled", false)) {
            enable(c);
        }
    }

    public static void enable(Context c) {
        try {
            Class<?> bridge = Class.forName("vn.loglens.app.push.FcmBridge");
            bridge.getMethod("enable", Context.class).invoke(null, c.getApplicationContext());
        } catch (Exception error) {
            ServerConfig.prefs(c).edit().putBoolean("pushEnabled", false).putString("pushState",
                            available() ? "Thiếu hoặc sai cấu hình Firebase; kiểm tra file cấu hình rồi cài lại app" : "APK này chưa có Firebase. Cần cài bản app đã cấu hình Firebase.")
                    .apply();
        }
    }

    public static void token(Context c, String token) {
        if (!ServerConfig.prefs(c).getBoolean("pushEnabled", false)) {
            return;
        }
        ServerConfig.prefs(c).edit().putString("pushToken", token).remove("registeredToken")
                .putString("pushState", "Đã có token; đang đăng ký với backend").apply();
        worker.execute(() -> {
            try {
                registerIfNeeded(c, new ServerClient(c));
            } catch (Exception error) {
                state(c, "Chưa đăng ký được thiết bị; mở Đồng bộ ngay để thử lại");
            }
        });
    }

    public static synchronized void registerIfNeeded(Context c, ServerClient api) throws Exception {
        android.content.SharedPreferences p = ServerConfig.prefs(c);
        if (!ServerConfig.hasSession(c) || !p.getBoolean("pushEnabled", false) || !api.isCurrent(c)) {
            return;
        }
        String token = p.getString("pushToken", "");
        if (token.isEmpty()) {
            return;
        }
        if (token.equals(p.getString("registeredToken", "")) &&
                api.baseUrl().equals(p.getString("registeredBase", ""))) {
            return;
        }
        String id = ServerConfig.installationId(c);
        api.registerDevice(id, token);
        if (p.getBoolean("pushEnabled", false) && api.isCurrent(c) && token.equals(p.getString("pushToken", ""))) {
            p.edit().putString("registeredToken", token).putString("registeredBase", api.baseUrl())
                    .putString("pushState", "Đã đăng ký thiết bị với backend; chờ thông báo FCM").apply();
        }
    }

    public static void disable(Context c) {
        android.content.SharedPreferences p = ServerConfig.prefs(c);
        String id = p.getString("installationId", "");
        String base = p.getString("registeredBase", "");
        ServerClient api = new ServerClient(c);
        p.edit().putBoolean("pushEnabled", false).remove("registeredToken")
                .putString("pushState", "Push đã tắt trên thiết bị").apply();
        try {
            Class.forName("vn.loglens.app.push.FcmBridge").getMethod("disable", Context.class).invoke(null, c);
        } catch (Exception ignored) { /* Firebase is optional in builds without push support. */ }
        if (!id.isEmpty() && base.equals(api.baseUrl())) {
            worker.execute(() -> {
                try {
                    api.removeDevice(id);
                } catch (Exception error) {
                    state(c, "Push đã tắt cục bộ; backend chưa xác nhận hủy thiết bị, cần gọi DELETE /devices/{id}");
                }
            });
        }
    }

    public static void state(Context c, String state) {
        ServerConfig.prefs(c).edit().putString("pushState", state).apply();
    }

    public static synchronized boolean receive(Context c, Map<String, String> data) {
        android.content.SharedPreferences p = ServerConfig.prefs(c);
        String id = data.get("incidentId"), event = data.get("eventId"), type = data.get("type");
        if (!ServerConfig.hasSession(c) || !p.getBoolean("pushEnabled", false) ||
                !ServerConfig.url(c).equals(p.getString("registeredBase", ""))
                || id == null || !id.matches("[A-Za-z0-9_.:-]{1,200}") || event == null ||
                !event.matches("[A-Za-z0-9_.:-]{1,200}")
                ||
                !("incident.created".equals(type) || "incident.updated".equals(type) || "incident.spike".equals(type) ||
                        "incident.reminder".equals(type))) {
            return false;
        }
        boolean spike = "incident.spike".equals(type), reminder = "incident.reminder".equals(type);
        long count = 0, at = 0, since = 0;
        int seconds = 0;
        if (reminder) {
            try {
                at = Long.parseLong(data.get("reminderAt"));
                since = Long.parseLong(data.get("reminderSince"));
                if (at <= 0 || since <= 0 || at < since || !("UNCLAIMED".equals(data.get("reminderReason")) ||
                        "IN_PROGRESS".equals(data.get("reminderReason"))) || data.get("notificationId") == null ||
                        !data.get("notificationId").matches("[1-9][0-9]{0,18}")) {
                    return false;
                }
            } catch (RuntimeException invalid) {
                return false;
            }
        }
        if (spike) {
            try {
                count = Long.parseLong(data.get("spikeCount"));
                at = Long.parseLong(data.get("spikeAt"));
                seconds = Integer.parseInt(data.get("spikeWindowSeconds"));
                if (count < 2 || at <= 0 || seconds < 1 || seconds > 86400 || data.get("notificationId") == null ||
                        !data.get("notificationId").matches("[1-9][0-9]{0,18}")) {
                    return false;
                }
            } catch (RuntimeException invalid) {
                return false;
            }
        }
        if (!ServerConfig.profile(c).optString("id").equals(data.get("recipientId"))) return false;
        boolean viewed = (spike || reminder ? NotificationReadQueue.notificationViewed(c, ServerConfig.notificationScope(c), id,
                        data.get("notificationId")) : NotificationReadQueue.wasViewed(c,
                        ServerConfig.notificationScope(c), id));
        // Payload cannot select a URL, token or run a command; only navigate by incident ID.
        String key = ServerConfig.notificationScope(c) + "|" + event;
        List<String> seen = new ArrayList<>(Arrays.asList(p.getString("pushSeen", "").split("\n")));
        if (seen.contains(key)) {
            return false;
        }
        seen.add(key);
        while (seen.size() > 100) {
            seen.remove(0);
        }
        p.edit().putString("pushSeen", String.join("\n", seen)).putLong("pushRevision", System.nanoTime()).apply();
        // Already-viewed banners stay silent, but open screens still receive the data change.
        if (viewed) return false;
        if (reminder) {
            MonitorStore.Alert notice = new MonitorStore.Alert();
            notice.notificationType = "REMINDER";
            notice.remoteId = data.get("notificationId");
            notice.incidentId = id;
            notice.remoteBaseUrl = ServerConfig.url(c);
            notice.project = data.get("project");
            notice.environment = data.get("environment");
            notice.severity = data.get("severity");
            notice.analysisStatus = data.get("analysisStatus");
            notice.reminderReason = data.get("reminderReason");
            notice.reminderAt = at;
            notice.reminderSince = since;
            notice.assignedDeveloper = data.get("assignedDeveloper");
            ReminderNotifications.post(c, notice);
            return true;
        }
        if (spike) {
            SpikeNotifications.post(c, id, ServerConfig.url(c), data.get("project"), data.get("environment"),
                    data.get("codeAuthor"), data.get("severity"), data.get("analysisStatus"),
                    data.get("previousIncidentId"), count, seconds, at);
            return true;
        }
        IncidentNotifications.pending(c, id, ServerConfig.url(c), data.get("project"), data.get("environment"),
                data.get("codeAuthor"), data.get("severity"), data.get("analysisStatus"),
                data.get("previousIncidentId"));
        return true;
    }
}
