package vn.loglens.app.monitor;

import java.util.*;

import org.json.*;

/**
 * Author counts come from the backend, never inferred from the incident cache.
 */
public final class DeveloperTopData {
    public final String timeZone;
    public final String fromDate;
    public final String toDate;
    public final String metric;
    public final long from;
    public final long toExclusive;
    public final long generatedAt;
    public final long totalIncidents;
    public final long totalOccurrences;
    public final long attributedIncidents;
    public final long attributedOccurrences;
    public final long unknownIncidents;
    public final long unknownOccurrences;
    public final long legacyIncidents;
    public final int developerCount;
    public final int participatingDevelopers;
    public final boolean hasMore;
    public final List<Entry> developers = new ArrayList<>();

    public static final class Entry {
        public final String id, code, name, avatarImage;
        public final int rank;
        public final long incidents, occurrences, value, lastOccurredAt;

        Entry(JSONObject row) throws JSONException {
            id = row.isNull("developerId") ? "email:" + row.getString("code") : row.getString("developerId");
            code = row.getString("code");
            name = row.getString("name");
            avatarImage = row.optString("avatarImage", "");
            rank = row.getInt("rank");
            incidents = DashboardData.count(row, "incidents");
            occurrences = DashboardData.count(row, "occurrences");
            value = DashboardData.count(row, "metricValue");
            lastOccurredAt = row.isNull("lastOccurredAt") ? 0 : DashboardData.count(row, "lastOccurredAt");
            if (id.isEmpty() || name.isEmpty() || rank < 0 || occurrences < incidents ||
                    avatarImage.length() > 140000) {
                throw new JSONException("Invalid developer top entry");
            }
        }
    }

    public DeveloperTopData(JSONObject response) throws JSONException {
        timeZone = response.getString("timeZone");
        fromDate = response.getString("fromDate");
        toDate = response.getString("toDate");
        metric = response.getString("metric");
        from = response.getLong("from");
        toExclusive = response.getLong("toExclusive");
        generatedAt = DashboardData.count(response, "generatedAt");
        totalIncidents = DashboardData.count(response, "totalIncidents");
        totalOccurrences = DashboardData.count(response, "totalOccurrences");
        attributedIncidents = DashboardData.count(response, "attributedIncidents");
        attributedOccurrences = DashboardData.count(response, "attributedOccurrences");
        unknownIncidents = DashboardData.count(response, "unknownIncidents");
        unknownOccurrences = DashboardData.count(response, "unknownOccurrences");
        legacyIncidents = DashboardData.count(response, "legacyIncidents");
        developerCount = response.getInt("developerCount");
        participatingDevelopers = response.getInt("participatingDevelopers");
        hasMore = response.getBoolean("hasMore");
        if (from >= toExclusive || !(metric.equals("INCIDENTS") || metric.equals("OCCURRENCES")) ||
                developerCount < 0 || participatingDevelopers < 0 || participatingDevelopers > developerCount ||
                totalOccurrences < totalIncidents || attributedIncidents > totalIncidents ||
                unknownIncidents != totalIncidents - attributedIncidents || attributedOccurrences > totalOccurrences ||
                unknownOccurrences != totalOccurrences - attributedOccurrences || legacyIncidents > totalIncidents) {
            throw new JSONException("Invalid developer top totals");
        }
        JSONArray rows = response.getJSONArray("developers");
        if (rows.length() > 20 || rows.length() > developerCount || hasMore != (rows.length() < developerCount)) {
            throw new JSONException("Invalid developer top length");
        }
        long previous = Long.MAX_VALUE, sumIncidents = 0, sumOccurrences = 0;
        Set<String> ids = new HashSet<>();
        for (int n = 0; n < rows.length(); n++) {
            Entry row = new Entry(rows.getJSONObject(n));
            if (!ids.add(row.id) || row.value > previous ||
                    row.value != (metric.equals("INCIDENTS") ? row.incidents : row.occurrences) ||
                    ((row.value == 0) != (row.rank == 0)) || (row.value > 0 && row.rank > n + 1)) {
                throw new JSONException("Invalid developer top order");
            }
            previous = row.value;
            sumIncidents += row.incidents;
            sumOccurrences += row.occurrences;
            developers.add(row);
        }
        if (sumIncidents > attributedIncidents || sumOccurrences > attributedOccurrences ||
                (!hasMore && (sumIncidents != attributedIncidents || sumOccurrences != attributedOccurrences))) {
            throw new JSONException("Inconsistent developer top counts");
        }
    }
}
