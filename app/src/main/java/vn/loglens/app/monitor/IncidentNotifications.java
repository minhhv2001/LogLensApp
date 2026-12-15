package vn.loglens.app.monitor;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import vn.loglens.app.R;
import vn.loglens.app.ui.MainActivity;
import vn.loglens.app.ui.UiText;

public final class IncidentNotifications {
    public static final String EXTRA_INCIDENT = "loglens.incident";
    public static final String EXTRA_SERVER = "loglens.server";
    public static final String ALERTS = "loglens_incidents_v1";
    public static final String MONITOR = "loglens_monitor_v1";

    private IncidentNotifications() {
    }

    public static void channels(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(ALERTS, UiText.text(c, "Thông báo lỗi mới"),
                NotificationManager.IMPORTANCE_HIGH));
        manager.createNotificationChannel(new NotificationChannel(MONITOR, UiText.text(c, "Kết nối server LogLens"),
                NotificationManager.IMPORTANCE_LOW));
    }

    public static boolean allowed(Context c) {
        return vn.loglens.app.AppPreferences.notifications(c) && systemAllowed(c);
    }

    public static boolean systemAllowed(Context c) {
        if (Build.VERSION.SDK_INT >= 33 &&
                c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(ALERTS);
        return manager.areNotificationsEnabled() &&
                (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    public static PendingIntent contentIntent(Context c, String id) {
        return contentIntent(c, id, ServerConfig.url(c));
    }

    public static PendingIntent contentIntent(Context c, String id, String base) {
        Intent open = new Intent(c, MainActivity.class).setData(
                        Uri.parse("loglens://incident/" + Uri.encode(id)).buildUpon().appendQueryParameter("server", base)
                                .build())
                .putExtra(EXTRA_INCIDENT, id).putExtra(EXTRA_SERVER, base)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static Notification monitor(Context c) {
        return new Notification.Builder(c, MONITOR).setSmallIcon(R.drawable.ic_notification).setColor(0xFF5658E8)
                .setContentTitle(UiText.text(c, "LogLens đang nhận thông báo"))
                .setContentText(UiText.text(c, "Đang kết nối máy chủ"))
                .setContentIntent(PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).setOngoing(true).build();
    }

    public static void post(Context c, Incident incident) {
        show(c, incident.id, incident.remoteBaseUrl.isEmpty() ? ServerConfig.url(c) : incident.remoteBaseUrl,
                incident.project, incident.environment, incident.codeAuthor,
                incident.analysis == null ? "UNKNOWN" : incident.analysis.severity, incident.analysisStatus,
                incident.previousIncidentId);
    }

    public static void postAlert(Context c, MonitorStore.Alert alert) {
        if ("REMINDER".equals(alert.notificationType)) {
            ReminderNotifications.post(c, alert);
            return;
        }
        if ("SPIKE".equals(alert.notificationType)) {
            SpikeNotifications.post(c, alert.incidentId, alert.remoteBaseUrl, alert.project, alert.environment,
                    alert.codeAuthor, alert.severity, alert.analysisStatus, alert.previousIncidentId, alert.spikeCount,
                    alert.spikeWindowSeconds, alert.spikeAt);
            return;
        }
        // Do not expose the AI summary, exception text or code location on the phone banner.
        show(c, alert.incidentId, alert.remoteBaseUrl, alert.project, alert.environment, alert.codeAuthor,
                alert.severity, alert.analysisStatus, alert.previousIncidentId);
    }

    public static void pending(Context c, String id, String base) {
        pending(c, id, base, "", "", "");
    }

    public static void pending(Context c, String id, String base, String project, String environment,
            String codeAuthor) {
        pending(c, id, base, project, environment, codeAuthor, "UNKNOWN", "PENDING");
    }

    public static void pending(Context c, String id, String base, String project, String environment, String codeAuthor,
            String severity, String analysisStatus) {
        pending(c, id, base, project, environment, codeAuthor, severity, analysisStatus, "");
    }

    public static void pending(Context c, String id, String base, String project, String environment, String codeAuthor,
            String severity, String analysisStatus, String previousIncidentId) {
        show(c, id, base, project, environment, codeAuthor, severity,
                analysisStatus == null ? "PENDING" : analysisStatus, previousIncidentId);
    }

    private static synchronized void show(Context c, String id, String base, String project, String environment,
            String author, String severity, String analysisStatus, String previousIncidentId) {
        channels(c);
        if (!allowed(c)) {
            return;
        }
        String system = compact(project, 35), env = compact(environment, 15).toUpperCase(
                java.util.Locale.ROOT), dev = compact(author, 55);
        if (env.equals("PRO") || env.equals("PROD")) {
            env = "PRODUCTION";
        }
        if (!(env.equals("TEST") || env.equals("STAGING") || env.equals("PRODUCTION"))) {
            env = "";
        }
        String level = level(severity);
        int rank = !level.equals("UNKNOWN") || "SUCCEEDED".equals(analysisStatus) ? 2 : "DEAD".equals(
                analysisStatus) ? 1 : 0;
        if (!NotificationPresentation.accept(c, NotificationPresentation.Event.ANALYSIS, id, base, rank)) {
            return;
        }
        Context localized = vn.loglens.app.AppPreferences.wrap(c);
        String title =
                localized.getString(R.string.notification_banner_title, severityLabel(localized, level, analysisStatus),
                        system.isEmpty() ? localized.getString(R.string.notification_banner_system) : system) +
                        (env.isEmpty() ? "" : " · " + env);
        if (previousIncidentId != null && previousIncidentId.matches("[1-9][0-9]{0,18}") &&
                !previousIncidentId.equals(id)) {
            title = localized.getString(R.string.incident_recurrence_banner, title);
        }
        String developer = dev.isEmpty() || dev.equalsIgnoreCase(ProjectCatalog.UNKNOWN) ? localized.getString(
                R.string.notification_banner_unknown_dev) : localized.getString(R.string.notification_banner_dev, dev);
        String body = localized.getString(R.string.notification_banner_body, developer);
        Notification notice = new Notification.Builder(c, ALERTS).setSmallIcon(R.drawable.ic_notification)
                .setLargeIcon(Icon.createWithResource(c, R.drawable.ic_loglens)).setColor(
                        level.equals("CRITICAL") ? 0xFFD74A60 : level.equals("HIGH") ? 0xFFB66C1F : level.equals(
                                "LOW") ? 0xFF0A947C : 0xFF5658E8)
                .setContentTitle(UiText.text(c, title)).setContentText(UiText.text(c, body))
                .setCategory(Notification.CATEGORY_ERROR)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setOnlyAlertOnce(true)
                .setContentIntent(contentIntent(c, id, base == null || base.isEmpty() ? ServerConfig.url(c) : base))
                .build();
        c.getSystemService(NotificationManager.class).notify(id, 0, notice);
    }

    private static String level(String value) {
        String raw = value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT);
        switch (raw) {
            case "CRITICAL":
            case "NGHIÊM TRỌNG":
                return "CRITICAL";
            case "HIGH":
            case "CAO":
                return "HIGH";
            case "MEDIUM":
            case "TRUNG BÌNH":
                return "MEDIUM";
            case "LOW":
            case "THẤP":
            case "NHẸ":
                return "LOW";
            default:
                return "UNKNOWN";
        }
    }

    public static String severityLabel(Context c, String severity, String status) {
        switch (level(severity)) {
            case "CRITICAL":
                return c.getString(R.string.notification_level_critical);
            case "HIGH":
                return c.getString(R.string.notification_level_high);
            case "MEDIUM":
                return c.getString(R.string.notification_level_medium);
            case "LOW":
                return c.getString(R.string.notification_level_low);
            default:
                return c.getString("DEAD".equals(status) ? R.string.notification_level_unavailable :
                        "SUCCEEDED".equals(status) || status == null ||
                                status.isEmpty() ? R.string.notification_level_unknown : R.string.notification_level_pending);
        }
    }

    static String compact(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.replaceAll("\\s+", " ").trim();
        int count = text.codePointCount(0, text.length());
        return count <= max ? text : text.substring(0, text.offsetByCodePoints(0, max - 1)) + "…";
    }
}
