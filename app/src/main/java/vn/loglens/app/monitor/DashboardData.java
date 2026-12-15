package vn.loglens.app.monitor;

import java.util.ArrayList;
import java.util.List;

import org.json.*;

/**
 * Dashboard aggregates supplied by the backend, never derived from the local incident cache.
 */
public final class DashboardData {
    public final long total;
    public final long analyzed;
    public final long fresh;
    public final long processing;
    public final long resolved;
    public final long[] levels;
    public final Long duplicateEvents;
    public final Long totalOccurrences;
    public final Long priorityTotal;
    public final List<Bucket> trend;
    public final List<Bucket> projects;
    public final List<Priority> priority = new ArrayList<>();

    public static final class Bucket {
        public final String label;
        public final long count;

        Bucket(String label, long count) {
            this.label = label;
            this.count = count;
        }
    }

    public static final class Priority {
        public final String id, project, environment, summary, severity, status, location, assignee;
        public final long occurredAt;

        Priority(JSONObject j) throws JSONException {
            id = j.getString("id");
            if (id.trim().isEmpty()) {
                throw new JSONException("Missing priority id");
            }
            project = j.getString("project");
            environment = j.getString("environment");
            summary = j.getString("summary");
            severity = j.getString("severity");
            status = j.getString("status");
            if (!java.util.Arrays.asList("CRITICAL", "HIGH", "MEDIUM", "LOW", "UNKNOWN").contains(severity)
                    || !("NEW".equals(status) || "IN_PROGRESS".equals(status))) {
                throw new JSONException("Invalid priority classification");
            }
            assignee = j.isNull("assignedDeveloper") ? "" : j.optString("assignedDeveloper", "");
            occurredAt = count(j, "occurredAt");
            String cls = j.isNull("className") ? "" : j.optString("className", ""), method = j.isNull(
                    "methodName") ? "" : j.optString("methodName", "");
            long line = j.optLong("lineNumber", 0);
            location = cls + (method.isEmpty() ? "" : "#" + method) + (line > 0 ? ":" + line : "");
        }
    }

    public DashboardData(JSONObject j) throws JSONException {
        JSONObject s = j.getJSONObject("summary");
        total = count(s, "totalErrors");
        analyzed = count(s, "analyzedErrors");
        fresh = count(s, "newErrors");
        processing = count(s, "inProgressErrors");
        resolved = count(s, "resolvedErrors");
        levels = new long[]{count(s, "criticalErrors"), count(s, "highErrors"), count(s, "mediumErrors"), count(s,
                "lowErrors"), count(s, "unclassifiedErrors")};
        long sum = 0;
        for (long n : levels) {
            if (n > total - sum) {
                throw new JSONException("Invalid severity totals");
            }
            sum += n;
        }
        if (fresh > total || processing > total - fresh || resolved != total - fresh - processing || sum != total ||
                analyzed > total) {
            throw new JSONException("Inconsistent dashboard totals");
        }
        duplicateEvents = s.has("duplicateEvents") && !s.isNull("duplicateEvents") ? count(s, "duplicateEvents") : null;
        totalOccurrences = s.isNull("totalOccurrences") ? null : count(s, "totalOccurrences");
        priorityTotal = j.isNull("priorityTotal") ? null : count(j, "priorityTotal");
        if (totalOccurrences != null &&
                (totalOccurrences < total ||
                        (duplicateEvents != null && duplicateEvents != totalOccurrences - total))) {
            throw new JSONException("Invalid dashboard occurrences");
        }
        trend = buckets(j.optJSONArray("trend"), "label");
        projects = buckets(j.optJSONArray("byProject"), "project");
        JSONArray rows = j.getJSONArray("priority");
        if (rows.length() > 5) {
            throw new JSONException("Too many priority rows");
        }
        for (int n = 0; n < rows.length(); n++) {
            priority.add(new Priority(rows.getJSONObject(n)));
        }
        if (priorityTotal != null && (priorityTotal < priority.size() || priorityTotal > fresh + processing ||
                priorityTotal > levels[0] + levels[1])) {
            throw new JSONException("Invalid priority total");
        }
        if (total == 0 && !priority.isEmpty()) {
            throw new JSONException("Priority without errors");
        }
    }

    private static List<Bucket> buckets(JSONArray rows, String key) throws JSONException {
        if (rows == null) {
            return null;
        }
        List<Bucket> result = new ArrayList<>();
        if (rows.length() > 100) {
            throw new JSONException("Too many chart buckets");
        }
        for (int n = 0; n < rows.length(); n++) {
            JSONObject r = rows.getJSONObject(n);
            result.add(new Bucket(r.getString(key), count(r, "count")));
        }
        return result;
    }

    static long count(JSONObject j, String key) throws JSONException {
        Object raw = j.get(key);
        if (!(raw instanceof Number) || !Double.isFinite(((Number) raw).doubleValue()) ||
                ((Number) raw).doubleValue() < 0
                || ((Number) raw).doubleValue() != ((Number) raw).longValue()) {
            throw new JSONException("Invalid count: " + key);
        }
        return ((Number) raw).longValue();
    }
}
