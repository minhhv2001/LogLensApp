package vn.loglens.app.monitor;

import java.util.Locale;

public final class ProjectCatalog {
    public static final String UNKNOWN = "Chưa xác định";
    public static final String[] PROJECTS = {"HRM", "AOM", "KPI", "EAM", "GPG", "HOLARETAIL", "FINANCE", "ITOPUP"};

    private ProjectCatalog() {
    }

    public static String normalize(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    public static String display(Incident i) {
        String p = normalize(i.project);
        return p.isEmpty() ? UNKNOWN : p;
    }

    public static String author(Incident i) {
        return i.codeAuthor == null || i.codeAuthor.isBlank() ? UNKNOWN : i.codeAuthor;
    }

    public static boolean matches(Incident i, String selected) {
        return "Tất cả".equals(selected) || display(i).equals(selected);
    }

    public static long eventTime(Incident i) {
        if (i.lastEventAt > 0) {
            return i.lastEventAt;
        }
        long latest = 0;
        if (i.occurrenceTimes != null) {
            for (Long t : i.occurrenceTimes) {
                if (t != null) {
                    latest = Math.max(latest, t);
                }
            }
        }
        return latest > 0 ? latest : i.lastSeen;
    }

    public static boolean inRange(Incident i, long start, long end) {
        if (IncidentAnalytics.count(i, start, end) > 0) {
            return true;
        }
        // Legacy records have a known receipt time, but no per-occurrence history.
        return (i.occurrenceTimes == null || i.occurrenceTimes.isEmpty()) && i.lastSeen >= start && i.lastSeen <= end;
    }

    public static void migrateSample(Incident i) {
        if (!"Dữ liệu mẫu".equals(i.source) || !normalize(i.project).isEmpty()) {
            return;
        }
        try {
            int index = 1048 - Integer.parseInt(i.id.replace("LG-", ""));
            if (index >= 0 && index < PROJECTS.length) {
                i.project = PROJECTS[index];
                i.codeAuthor = "Dev mẫu " + i.project;
                i.codeAuthorSource = "DEMO";
            }
        } catch (NumberFormatException ignored) { /* An unknown sample stays unassigned. */ }
    }
}
