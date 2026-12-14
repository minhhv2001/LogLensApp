package vn.loglens.app.monitor;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import vn.loglens.app.R;
import vn.loglens.app.ui.MainActivity;

public final class IncidentNotifications {
  public static final String EXTRA_INCIDENT = "loglens.incident", EXTRA_SERVER = "loglens.server", ALERTS = "loglens_incidents_v1", MONITOR = "loglens_monitor_v1";
  private IncidentNotifications() {}
  public static void channels(Context c) {
    NotificationManager manager = c.getSystemService(NotificationManager.class);
    manager.createNotificationChannel(new NotificationChannel(ALERTS, "Thông báo lỗi mới", NotificationManager.IMPORTANCE_HIGH));
    manager.createNotificationChannel(new NotificationChannel(MONITOR, "Kết nối server LogLensApp", NotificationManager.IMPORTANCE_LOW));
  }
  public static boolean allowed(Context c) {
    if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false;
    NotificationManager manager = c.getSystemService(NotificationManager.class);
    NotificationChannel channel = manager.getNotificationChannel(ALERTS);
    return manager.areNotificationsEnabled() && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
  }
  public static PendingIntent contentIntent(Context c, String id) {
    return contentIntent(c, id, ServerConfig.url(c));
  }
  public static PendingIntent contentIntent(Context c, String id, String base) {
    Intent open = new Intent(c, MainActivity.class).setData(Uri.parse("loglens://incident/" + Uri.encode(id)).buildUpon().appendQueryParameter("server", base).build())
        .putExtra(EXTRA_INCIDENT, id).putExtra(EXTRA_SERVER, base).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    return PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }
  public static Notification monitor(Context c) {
    return new Notification.Builder(c, MONITOR).setSmallIcon(R.drawable.ic_notification).setContentTitle("PHÂN TÍCH LỖI đang nhận thông báo")
        .setContentText("Kiểm tra server mỗi " + ServerConfig.pollSeconds(c) + " giây · Tắt tại tab Cảnh báo")
        .setContentIntent(PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
        .setOngoing(true).build();
  }
  public static void post(Context c, Incident i) {
    channels(c); if (!allowed(c)) return;
    String title = i.analysis.exception.substring(i.analysis.exception.lastIndexOf('.') + 1);
    Notification notice = new Notification.Builder(c, ALERTS).setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("[" + ProjectCatalog.display(i) + "] " + title).setContentText(i.environment + " · " + i.service + " · " + i.analysis.summary)
        .setStyle(new Notification.BigTextStyle().bigText("Người code: " + ProjectCatalog.author(i) + "\n"
            + new java.text.SimpleDateFormat("HH:mm:ss dd/MM/yyyy", java.util.Locale.getDefault()).format(new java.util.Date(ProjectCatalog.eventTime(i)))
            + "\n" + i.analysis.summary + "\n" + i.analysis.location()))
        .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(false).setOnlyAlertOnce(true).setContentIntent(contentIntent(c, i.id, i.remoteBaseUrl.isEmpty() ? ServerConfig.url(c) : i.remoteBaseUrl)).build();
    c.getSystemService(NotificationManager.class).notify(i.id, 0, notice);
  }
  public static void postAlert(Context c,MonitorStore.Alert alert) {
    channels(c);if(!allowed(c))return;
    Notification notice=new Notification.Builder(c,ALERTS).setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(alert.title.isEmpty()?"LogLens · Có chẩn đoán lỗi mới":alert.title)
        .setContentText(alert.body).setStyle(new Notification.BigTextStyle().bigText(alert.body))
        .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(false).setOnlyAlertOnce(true)
        .setContentIntent(contentIntent(c,alert.incidentId,alert.remoteBaseUrl)).build();
    c.getSystemService(NotificationManager.class).notify(alert.incidentId,0,notice);
  }
  public static void pending(Context c, String id, String base) {
    channels(c); if (!allowed(c)) return;
    Notification notice = new Notification.Builder(c, ALERTS).setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("PHÂN TÍCH LỖI · Có sự cố mới").setContentText("Chạm để tải chi tiết từ server")
        .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(contentIntent(c, id, base)).build();
    c.getSystemService(NotificationManager.class).notify(id, 0, notice);
  }
}
