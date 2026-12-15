package vn.loglens.app.monitor;

import java.util.*;

import org.json.*;

/**
 * Statistics from the server's year/project/environment cohort; never estimated from the local cache.
 */
public final class StatisticsData {
    public final int year;
    public final String timeZone;
    public final String projectOrder;
    public final long from;
    public final long toExclusive;
    public final long generatedAt;
    public final long total;
    public final long errorTypeCount;
    public final long affectedProjects;
    public final List<DashboardData.Bucket> monthly = new ArrayList<>();
    public final List<DashboardData.Bucket> projectChart = new ArrayList<>();
    public final List<Type> types = new ArrayList<>();
    public final List<Project> projects = new ArrayList<>();
    public final List<Frequent> frequent = new ArrayList<>();

    public static final class Type {
        public final String exceptionType;
        public final long count;
        public final boolean other;

        Type(JSONObject row) throws JSONException {
            exceptionType = row.getString("exceptionType");
            count = DashboardData.count(row, "count");
            other = row.getBoolean("other");
        }
    }

    public static final class Project {
        public final String project;
        public final long count;
        public final boolean other;

        Project(JSONObject row) throws JSONException {
            project = row.getString("project");
            count = DashboardData.count(row, "count");
            other = row.getBoolean("other");
        }
    }

    public static final class Frequent {
        public final String id, project, environment, exceptionType, location;
        public final long count, lastOccurredAt;

        Frequent(JSONObject row) throws JSONException {
            id = row.getString("incidentId");
            project = row.getString("project");
            environment = row.getString("environment");
            exceptionType = row.getString("exceptionType");
            count = DashboardData.count(row, "count");
            lastOccurredAt = row.getLong("lastOccurredAt");
            String cls = row.optString("className"), method = row.optString("methodName");
            long line = row.optLong("lineNumber", 0);
            location = cls + (method.isEmpty() ? "" : "#" + method) + (line > 0 ? ":" + line : "");
            if (id.isEmpty() || count < 2) {
                throw new JSONException("Invalid frequent error");
            }
        }
    }

    public StatisticsData(JSONObject response) throws JSONException {
        year = response.getInt("year");
        timeZone = response.getString("timeZone");
        projectOrder = response.getString("projectOrder");
        from = response.getLong("from");
        toExclusive = response.getLong("toExclusive");
        generatedAt = DashboardData.count(response, "generatedAt");
        total = DashboardData.count(response, "totalErrors");
        errorTypeCount = DashboardData.count(response, "errorTypeCount");
        affectedProjects = DashboardData.count(response, "affectedProjects");
        if (year < 1970 || year > 2100 || from >= toExclusive || errorTypeCount > total || affectedProjects > total ||
                !(projectOrder.equals("ASC") || projectOrder.equals("DESC"))) {
            throw new JSONException("Invalid statistics metadata");
        }
        JSONArray months = response.getJSONArray("monthly"), typeRows = response.getJSONArray(
                "byType"), projectRows = response.getJSONArray("byProject"), frequentRows = response.getJSONArray(
                "frequentErrors");
        if (months.length() != 12 || typeRows.length() > 21 || projectRows.length() > 51 ||
                frequentRows.length() > 10) {
            throw new JSONException("Invalid statistics bucket count");
        }
        long sum = 0;
        for (int n = 0; n < 12; n++) {
            JSONObject row = months.getJSONObject(n);
            if (row.getInt("month") != n + 1) {
                throw new JSONException("Invalid month order");
            }
            long count = DashboardData.count(row, "count");
            sum = add(sum, count, total);
            monthly.add(new DashboardData.Bucket(row.getString("label"), count));
        }
        equal(sum, total);
        sum = 0;
        for (int n = 0; n < typeRows.length(); n++) {
            Type type = new Type(typeRows.getJSONObject(n));
            types.add(type);
            sum = add(sum, type.count, total);
        }
        equal(sum, total);
        sum = 0;
        for (int n = 0; n < projectRows.length(); n++) {
            Project project = new Project(projectRows.getJSONObject(n));
            projects.add(project);
            projectChart.add(new DashboardData.Bucket(project.project, project.count));
            sum = add(sum, project.count, total);
        }
        equal(sum, total);
        for (int n = 0; n < frequentRows.length(); n++) {
            Frequent error = new Frequent(frequentRows.getJSONObject(n));
            if (error.count > total) {
                throw new JSONException("Invalid repeat count");
            }
            frequent.add(error);
        }
    }

    private static long add(long sum, long count, long total) throws JSONException {
        if (count > total - sum) {
            throw new JSONException("Inconsistent statistics totals");
        }
        return sum + count;
    }

    private static void equal(long sum, long total) throws JSONException {
        if (sum != total) {
            throw new JSONException("Inconsistent statistics totals");
        }
    }
}
