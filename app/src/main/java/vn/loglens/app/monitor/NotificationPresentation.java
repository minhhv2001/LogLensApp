package vn.loglens.app.monitor;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Shared FCM/polling presentation fence. Retains existing cache keys across app upgrades.
 */
final class NotificationPresentation {
    enum Event {
        ANALYSIS("notificationPresentation", "rank", 100, false), SPIKE("spikePresentation", "at", 512, true), REMINDER(
                "reminderPresentation", "at", 512, true);
        final String cache;
        final String orderField;
        final int capacity;
        final boolean strict;

        Event(String cache, String orderField, int capacity, boolean strict) {
            this.cache = cache;
            this.orderField = orderField;
            this.capacity = capacity;
            this.strict = strict;
        }
    }

    private NotificationPresentation() {
    }

    static synchronized boolean accept(Context context, Event event, String id, String base, long order) {
        String key = ServerConfig.notificationScope(context) + "|" + (base == null ? "" : base) + "|" + id;
        try {
            JSONArray old = new JSONArray(ServerConfig.prefs(context).getString(event.cache, "[]"));
            JSONArray kept = new JSONArray();
            for (int n = 0; n < old.length(); n++) {
                JSONObject item = old.getJSONObject(n);
                if (key.equals(item.optString("key"))) {
                    long previous = item.optLong(event.orderField);
                    if (previous > order || event.strict && previous == order) {
                        return false;
                    }
                } else {
                    kept.put(item);
                }
            }
            while (kept.length() >= event.capacity) {
                kept.remove(0);
            }
            kept.put(new JSONObject().put("key", key).put(event.orderField, order));
            ServerConfig.prefs(context).edit().putString(event.cache, kept.toString()).apply();
        } catch (JSONException ignored) {/* A corrupt local presentation cache must not hide a new alert. */}
        return true;
    }
}
