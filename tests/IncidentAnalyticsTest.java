import vn.loglens.app.monitor.*;

import java.util.*;

public final class IncidentAnalyticsTest {
    private static int checks;

    private static void check(boolean ok, String why) {
        checks++;
        if (!ok) {
            throw new AssertionError(why);
        }
    }

    public static void main(String[] args) {
        long now = 1800000000000L, hour = IncidentAnalytics.HOUR;
        Incident real = DemoData.incidents().get(0);
        real.simulated = false;
        real.source = "Server nhận exception";
        real.remoteId = "srv";
        real.occurrenceTimes.clear();
        real.occurrences = 8;
        IncidentTracking.occurrence(real, now - hour - 1);
        IncidentTracking.occurrence(real, now - hour);
        IncidentTracking.occurrence(real, now);
        IncidentTracking.occurrence(real, now + 1);
        var r = IncidentAnalytics.calculate(List.of(real), now, hour, "Tất cả", "Tất cả", "Tất cả",
                IncidentAnalytics.REAL);
        check(r.total == 2 && r.groups == 1, "rolling boundary excludes old/future events");
        check(r.buckets[0] == 1 && r.buckets[11] == 1, "both boundary events have buckets");
        check(r.missing == 4, "unlocated historical totals not assigned to newest bucket");
        check(IncidentAnalytics.count(real, now - hour, now) == r.total, "drilldown uses same event boundaries");
        check(ProjectCatalog.matches(real, "HRM") && !ProjectCatalog.matches(real, "KPI"),
                "project identity independent of service");
        check(ProjectCatalog.normalize(" hola   food ").equals("HOLA FOOD"), "project normalization");
        check(IncidentAnalytics.calculate(List.of(real), now, hour, "Tất cả", "Tất cả", "Tất cả", "Tất cả",
                "KPI").total == 0, "project filter applies to charts");
        check(IncidentAnalytics.calculate(List.of(real), now, hour, "Test", "Tất cả", "Tất cả", "Tất cả").total == 0,
                "environment filter");
        check(IncidentAnalytics.calculate(List.of(real), now, hour, "Tất cả", "Tất cả", "other", "Tất cả").total == 0,
                "service filter");
        check(IncidentAnalytics.calculate(List.of(real), now, hour, "Tất cả", "Trung bình", "Tất cả", "Tất cả").total ==
                0, "severity filter");
        check(IncidentAnalytics.calculate(List.of(real), now, hour, "Tất cả", "Tất cả", "Tất cả",
                IncidentAnalytics.DEMO).total == 0, "simulated data separated");
        Incident legacy = DemoData.incidents().get(1);
        legacy.source = "Server nhận exception";
        legacy.remoteId = "legacy";
        legacy.simulated = false;
        legacy.occurrenceTimes.clear();
        r = IncidentAnalytics.calculate(List.of(legacy), now, hour, "Tất cả", "Tất cả", "Tất cả", "Tất cả");
        check(r.total == 0 && r.missing == legacy.occurrences, "legacy aggregate remains unknown");
        legacy.lastSeen = now;
        legacy.project = "";
        check(ProjectCatalog.matches(legacy, ProjectCatalog.UNKNOWN) &&
                        ProjectCatalog.author(new Incident()).equals(ProjectCatalog.UNKNOWN),
                "unknown project/author remain explicit");
        check(ProjectCatalog.inRange(legacy, now - hour, now),
                "legacy group can be found by known receipt time without inventing occurrence count");
        r = IncidentAnalytics.calculate(List.of(real), now, 7 * 24 * hour, "Tất cả", "Tất cả", "Tất cả", "Tất cả");
        check(r.buckets.length == 7 && r.total == 3, "seven rolling daily buckets");
        for (int n = 0; n < 300; n++) {
            IncidentTracking.occurrence(legacy, now + n);
        }
        check(legacy.occurrenceTimes.size() == 256 && legacy.occurrenceTimes.get(0) == now + 44,
                "bounded timestamps retain most recent");
        long version = real.updatedAt;
        IncidentTracking.entry(real, "note-1", "NOTE", "Dev", "password=private-check", now);
        check(!IncidentTracking.entry(real, "note-1", "NOTE", "Dev", "retry", now), "notes retry idempotent");
        check(!real.activity.get(0).text.contains("private-check"), "notes redact before storage");
        check(real.updatedAt > version, "note invalidates synced version");
        IncidentTracking.update(real, "Đã xử lý", "Dev Order", "Dev", now);
        int size = real.activity.size();
        IncidentTracking.update(real, "Đã xử lý", "Dev Order", "Dev", now);
        check(size == real.activity.size(), "no fake history for unchanged state");
        check(real.activity.get(size - 1).text.contains("Dev Order"), "owner and status history");
        for (int n = 0; n < 60; n++) {
            IncidentTracking.entry(real, "entry-" + n, "NOTE", "Dev", "checked", now + n);
        }
        check(real.activity.size() == 50, "bounded activity history");
        for (Incident sample : DemoData.incidents()) {
            check(sample.simulated && sample.occurrenceTimes.size() == sample.occurrences,
                    "samples explicitly have mock times");
        }
        System.out.println("PASS: " + checks + " analytics/tracking assertions.");
    }
}
