package vn.loglens.app.monitor;

import android.content.Context;
import org.json.*;

/**
 * Durable personal acknowledgements, fenced to the exact notification snapshot that was opened.
 */
public final class NotificationReadQueue {
    private static final String KEY = "pendingNotificationReads";

    private NotificationReadQueue() {
    }

    private static JSONArray rows(Context c) throws JSONException {
        return new JSONArray(ServerConfig.prefs(c).getString(KEY, "[]"));
    }

    public static void incident(Context c, String id) throws JSONException {
        incident(c, id, null);
    }

    public static synchronized void incident(Context c, String id, String boundary) throws JSONException {
        Long through = null;
        if (boundary != null && !boundary.isEmpty()) {
            try {
                if (!boundary.matches("0|[1-9][0-9]{0,18}")) {
                    throw new NumberFormatException();
                }
                through = Long.valueOf(boundary);
            } catch (NumberFormatException bad) {
                throw new JSONException("Mốc đọc thông báo không hợp lệ");
            }
        }
        String scope = ServerConfig.notificationScope(c);
        JSONArray queue = rows(c);
        JSONObject found = null;
        for (int n = 0; n < queue.length(); n++) {
            JSONObject row = queue.getJSONObject(n);
            if (scope.equals(row.getString("scope")) && id.equals(row.getString("incidentId"))) {
                found = row;
                break;
            }
        }
        if (found == null) {
            if (queue.length() >= 1000) {
                throw new JSONException("Quá nhiều xác nhận chưa đồng bộ");
            }
            found = new JSONObject().put("scope", scope).put("incidentId", id);
            queue.put(found);
        }
        if (through != null && !found.isNull("upToId")) {
            through = Math.max(through, found.getLong("upToId"));
        }
        if (through == null) {
            found.remove("upToId");
        } else {
            found.put("upToId", through);
        }
        found.put("generation", java.util.UUID.randomUUID().toString());
        save(c, queue);
        JSONArray seen = new JSONArray(
                ServerConfig.prefs(c).getString("viewedIncidents:" + scope, "[]")), recent = new JSONArray();
        for (int n = Math.max(0, seen.length() - 511); n < seen.length(); n++) {
            if (!id.equals(seen.getString(n))) {
                recent.put(seen.getString(n));
            }
        }
        recent.put(id);
        JSONObject old = new JSONObject(
                ServerConfig.prefs(c).getString("viewedNotificationBounds:" + scope, "{}")), bounds = new JSONObject();
        for (int n = 0; n < recent.length(); n++) {
            String item = recent.getString(n);
            if (old.has(item)) {
                bounds.put(item, old.getLong(item));
            }
        }
        if (through != null) {
            bounds.put(id, Math.max(through, old.optLong(id, 0)));
        }
        if (!ServerConfig.prefs(c).edit().putString("viewedIncidents:" + scope, recent.toString())
                .putString("viewedNotificationBounds:" + scope, bounds.toString()).commit()) {
            throw new JSONException("Chưa lưu được trạng thái đã xem");
        }
    }

    public static synchronized boolean wasViewed(Context c, String scope, String id) {
        try {
            JSONArray seen = new JSONArray(ServerConfig.prefs(c).getString("viewedIncidents:" + scope, "[]"));
            for (int n = 0; n < seen.length(); n++) {
                if (id.equals(seen.getString(n))) {
                    return true;
                }
            }
            JSONArray pending = rows(c);
            for (int n = 0; n < pending.length(); n++) {
                JSONObject row = pending.getJSONObject(n);
                if (scope.equals(row.getString("scope")) && id.equals(row.getString("incidentId"))) {
                    return true;
                }
            }
        } catch (JSONException ignored) {
        }
        return false;
    }

    public static boolean wasViewed(Context c, String scope, MonitorStore.Alert alert) {
        return ("SPIKE".equals(alert.notificationType) ||
                "REMINDER".equals(alert.notificationType)) ? notificationViewed(c, scope, alert.incidentId,
                alert.remoteId) : wasViewed(c, scope, alert.incidentId);
    }

    public static synchronized boolean notificationViewed(Context c, String scope, String incidentId,
            String notificationId) {
        try {
            if (notificationId == null || !notificationId.matches("[1-9][0-9]{0,18}")) {
                return false;
            }
            long id = Long.parseLong(notificationId);
            JSONObject bounds = new JSONObject(
                    ServerConfig.prefs(c).getString("viewedNotificationBounds:" + scope, "{}"));
            long read = Math.max(bounds.optLong(incidentId, 0),
                    ServerConfig.prefs(c).getLong("allReadThrough:" + scope, 0));
            return id <= read;
        } catch (JSONException | NumberFormatException invalid) {
            return false;
        }
    }

    private static void save(Context c, JSONArray rows) throws JSONException {
        if (!ServerConfig.prefs(c).edit().putString(KEY, rows.toString()).commit()) {
            throw new JSONException("Chưa lưu được trạng thái đã xem trên máy");
        }
    }

    private static synchronized void confirmed(Context c, String scope, String id,
            String generation) throws JSONException {
        JSONArray current = rows(c), kept = new JSONArray();
        for (int n = 0; n < current.length(); n++) {
            JSONObject row = current.getJSONObject(n);
            if (!scope.equals(row.getString("scope")) || !id.equals(row.getString("incidentId")) ||
                    !generation.equals(row.optString("generation", ""))) {
                kept.put(row);
            }
        }
        save(c, kept);
    }

    public static void flush(Context c, ServerClient api) throws Exception {
        if (!ServerConfig.hasSession(c) || !api.isCurrent(c)) {
            return;
        }
        final String scope = ServerConfig.notificationScope(c);
        JSONArray pending;
        synchronized (NotificationReadQueue.class) {
            pending = rows(c);
        }
        int sent = 0;
        for (int n = 0; n < pending.length() && sent < 20; n++) {
            JSONObject row = pending.getJSONObject(n);
            if (!scope.equals(row.getString("scope"))) {
                continue;
            }
            if (!api.isCurrent(c)) {
                return;
            }
            JSONObject response = api.readIncidentNotifications(row.getString("incidentId"),
                    row.isNull("upToId") ? null : row.getLong("upToId"));
            if (!api.isCurrent(c)) {
                return;
            }
            confirmed(c, scope, row.getString("incidentId"), row.optString("generation", ""));
            sent++;
            final long unread = response.getLong("unreadCount");
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (api.isCurrent(c)) {
                    ServerConfig.unreadNotifications(c, unread);
                }
            });
        }
    }
}
