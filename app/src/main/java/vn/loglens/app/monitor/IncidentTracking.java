package vn.loglens.app.monitor;

import java.util.*;

/**
 * Shared event tracking. Never infer real event times from an aggregate count.
 */
public final class IncidentTracking {
    public static final int MAX_TIMES = 256;
    public static final int MAX_ACTIVITY = 50;

    private IncidentTracking() {
    }

    public static void occurrence(Incident i, long at) {
        if (i.occurrenceTimes == null) {
            i.occurrenceTimes = new ArrayList<>();
        }
        if (at <= 0) {
            return;
        }
        i.occurrenceTimes.add(at);
        Collections.sort(i.occurrenceTimes);
        while (i.occurrenceTimes.size() > MAX_TIMES) {
            i.occurrenceTimes.remove(0);
        }
    }

    public static boolean entry(Incident i, String id, String type, String actor, String text, long at) {
        if (i.activity == null) {
            i.activity = new ArrayList<>();
        }
        for (Incident.ActivityEntry old : i.activity) {
            if (old.id.equals(id)) {
                return false;
            }
        }
        Incident.ActivityEntry e = new Incident.ActivityEntry();
        e.id = id;
        e.type = type;
        e.actor = LogAnalyzer.redact(actor);
        e.text = LogAnalyzer.redact(text);
        e.at = at;
        i.activity.add(e);
        while (i.activity.size() > MAX_ACTIVITY) {
            i.activity.remove(0);
        }
        i.updatedAt = Math.max(at, i.updatedAt + 1);
        return true;
    }

    public static void update(Incident i, String status, String owner, String actor, long now) {
        String change = "";
        if (!i.status.equals(status)) {
            change = "Trạng thái: " + i.status + " → " + status;
        }
        if (!i.owner.equals(owner)) {
            change += (change.isEmpty() ? "" : "\n") + "Phụ trách: " + i.owner + " → " + owner;
        }
        i.status = status;
        i.owner = owner;
        if (!change.isEmpty()) {
            entry(i, UUID.randomUUID().toString(), "STATUS", actor, change, now);
        }
    }

    public static void sampleTimes(Incident i) {
        i.simulated = true;
        if (i.occurrenceTimes == null) {
            i.occurrenceTimes = new ArrayList<>();
        }
        if (!i.occurrenceTimes.isEmpty()) {
            return;
        }
        int count = (int) Math.min(MAX_TIMES, i.occurrences);
        for (int n = 0; n < count; n++) {
            occurrence(i, count == 1 ? i.lastSeen : i.firstSeen + (i.lastSeen - i.firstSeen) * n / (count - 1));
        }
    }
}
