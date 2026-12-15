package vn.loglens.app.monitor;

import android.app.*;
import android.content.Context;
import android.graphics.drawable.Icon;
import org.json.*;
import vn.loglens.app.AppPreferences;
import vn.loglens.app.R;

/**
 * Reminder notifications share the inbox read boundary but are distinct from the original error banner.
 */
public final class ReminderNotifications {
    private ReminderNotifications() {
    }

    public static String elapsed(Context context, long seconds) {
        Context localized = AppPreferences.wrap(context);
        long minutes = Math.max(1, seconds / 60);
        if (minutes >= 60) {
            long hours = minutes / 60, remainder = minutes % 60;
            return remainder == 0 ? localized.getString(R.string.reminder_hours, hours) : localized.getString(
                    R.string.reminder_hours_minutes, hours, remainder);
        }
        return localized.getString(R.string.reminder_minutes, minutes);
    }

    public static String summary(Context context, String reason, long since, long at, String owner) {
        Context localized = AppPreferences.wrap(context);
        String age = elapsed(localized, Math.max(0, (at - since) / 1000));
        if ("UNCLAIMED".equals(reason)) {
            return localized.getString(R.string.reminder_unclaimed_body, age);
        }
        String developer = owner == null || owner.trim().isEmpty() ? localized.getString(
                R.string.reminder_unknown_owner) : localized.getString(R.string.reminder_owner,
                IncidentNotifications.compact(owner, 55));
        return localized.getString(R.string.reminder_processing_body, age, developer);
    }

    public static synchronized void post(Context c, MonitorStore.Alert alert) {
        IncidentNotifications.channels(c);
        if (!IncidentNotifications.allowed(c) || !alert.reminderActive || alert.reminderAt <= 0 ||
                alert.reminderSince <= 0 || alert.reminderAt < alert.reminderSince ||
                !("UNCLAIMED".equals(alert.reminderReason) || "IN_PROGRESS".equals(alert.reminderReason))) {
            return;
        }
        if (!NotificationPresentation.accept(c, NotificationPresentation.Event.REMINDER, alert.incidentId,
                String.valueOf(alert.remoteBaseUrl), alert.reminderAt)) {
            return;
        }
        Context localized = AppPreferences.wrap(c);
        String project = IncidentNotifications.compact(alert.project, 35), env = IncidentNotifications.compact(
                alert.environment, 15).toUpperCase(java.util.Locale.ROOT);
        if (env.equals("PRO") || env.equals("PROD")) {
            env = "PRODUCTION";
        }
        if (!(env.equals("TEST") || env.equals("STAGING") || env.equals("PRODUCTION"))) {
            env = "";
        }
        String normal = localized.getString(R.string.notification_banner_title,
                IncidentNotifications.severityLabel(localized, alert.severity, alert.analysisStatus),
                project.isEmpty() ? localized.getString(R.string.notification_banner_system) : project) +
                (env.isEmpty() ? "" : " · " + env);
        String title = localized.getString("UNCLAIMED".equals(
                alert.reminderReason) ? R.string.reminder_unclaimed_title : R.string.reminder_processing_title, normal);
        String body = summary(localized, alert.reminderReason, alert.reminderSince, alert.reminderAt,
                alert.assignedDeveloper);
        Notification notice = new Notification.Builder(c, IncidentNotifications.ALERTS).setSmallIcon(
                        R.drawable.ic_notification).setLargeIcon(Icon.createWithResource(c, R.drawable.ic_loglens))
                .setColor(0xFF5658E8).setContentTitle(title).setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body)).setWhen(alert.reminderAt).setShowWhen(true)
                .setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setAutoCancel(true).setOnlyAlertOnce(false).setContentIntent(
                        IncidentNotifications.contentIntent(c, alert.incidentId,
                                alert.remoteBaseUrl == null || alert.remoteBaseUrl.isEmpty() ? ServerConfig.url(
                                        c) : alert.remoteBaseUrl)).build();
        c.getSystemService(NotificationManager.class).notify(alert.incidentId + ":reminder", 0, notice);
    }

}
