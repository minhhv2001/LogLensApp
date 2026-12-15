package vn.loglens.app.monitor;

import java.util.*;

public final class IncidentAnalytics {
    public static final long HOUR = 3600000L;
    public static final String ALL = "T\u1ea5t c\u1ea3";
    public static final String REAL = "Server th\u1ef1c";
    public static final String DEMO = "M\u1eabu / th\u1eed";
    public static final String MANUAL = "Nh\u1eadp tay";

    private IncidentAnalytics() {
    }

    public static String source(Incident i) {
        if (i.simulated || "Dữ liệu mẫu".equals(i.source)) {
            return DEMO;
        }
        return i.remoteId != null && !i.remoteId.isEmpty() ? REAL : MANUAL;
    }

    public static boolean matches(Incident i, String env, String severity, String service, String source) {
        return (ALL.equals(env) || env.equals(i.environment)) &&
                (ALL.equals(severity) || severity.equals(i.analysis.severity))
                && (ALL.equals(service) || service.equals(i.service)) &&
                (ALL.equals(source) || source.equals(source(i)));
    }

    public static long count(Incident i, long start, long end) {
        long n = 0;
        if (i.occurrenceTimes != null) {
            for (Long t : i.occurrenceTimes) {
                if (t != null && t >= start && t <= end) {
                    n++;
                }
            }
        }
        return n;
    }

    public static final class Result {
        public long start, end, width, total, missing;
        public int groups;
        public long[] buckets;
        public Map<String, Long> services = new LinkedHashMap<>();
    }

    public static Result calculate(List<Incident> rows, long now, long window, String env, String severity,
            String service, String source) {
        return calculate(rows, now, window, env, severity, service, source, ALL);
    }

    public static Result calculate(List<Incident> rows, long now, long window, String env, String severity,
            String service, String source, String project) {
        if (window <= 0) {
            throw new IllegalArgumentException("window");
        }
        Result r = new Result();
        r.end = now;
        r.start = now - window;
        r.buckets = new long[window == 7 * 24 * HOUR ? 7 : 12];
        r.width = window / r.buckets.length;
        Map<String, Long> sums = new HashMap<>();
        for (Incident i : rows) {
            if (!matches(i, env, severity, service, source) || !ProjectCatalog.matches(i, project)) {
                continue;
            }
            int known = 0;
            long hits = 0;
            if (i.occurrenceTimes != null) {
                for (Long time : i.occurrenceTimes) {
                    if (time == null || time <= 0) {
                        continue;
                    }
                    known++;
                    if (time < r.start || time > now) {
                        continue;
                    }
                    int bucket = (int) Math.min(r.buckets.length - 1, (time - r.start) / r.width);
                    r.buckets[bucket]++;
                    hits++;
                }
            }
            r.missing += Math.max(0, i.occurrences - known);
            if (hits > 0) {
                r.groups++;
                r.total += hits;
                sums.put(i.service, sums.getOrDefault(i.service, 0L) + hits);
            }
        }
        sums.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> r.services.put(e.getKey(), e.getValue()));
        return r;
    }
}
