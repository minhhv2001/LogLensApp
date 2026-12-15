package vn.loglens.app.monitor;

import android.app.Service;
import android.content.Intent;
import android.os.*;

import java.util.concurrent.*;

/**
 * Foreground incremental inbox polling, with FCM registration when the optional Firebase build is enabled.
 */
public final class ServerSyncService extends Service {
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private long nextAttempt;
    private int failures;

    @Override
    public void onCreate() {
        super.onCreate();
        IncidentNotifications.channels(this);
        startForeground(40, IncidentNotifications.monitor(this));
        running = true;
        ServerConfig.prefs(this).edit().putBoolean("running", true).apply();
        worker.scheduleWithFixedDelay(this::sync, 0, ServerConfig.pollSeconds(this), TimeUnit.SECONDS);
    }

    private void sync() {
        if (!ServerConfig.hasSession(this)) {
            main.post(this::stopSelf);
            return;
        }
        ServerConfig.prefs(this).edit().putLong("lastTick", System.currentTimeMillis()).apply();
        if (android.os.SystemClock.elapsedRealtime() < nextAttempt) {
            return;
        }
        try {
            ServerSync.Batch batch = ServerSync.fetch(this);
            failures = 0;
            nextAttempt = 0;
            main.post(() -> {
                if (!running) {
                    return;
                }
                try {
                    ServerSync.apply(this, batch);
                } catch (RuntimeException error) {
                    ServerConfig.prefs(this).edit().putString("error", "Không lưu được dữ liệu đồng bộ").apply();
                }
            });
        } catch (Exception error) {
            if (running) {
                failures = Math.min(6, failures + 1);
                int delay = Math.max(ServerConfig.pollSeconds(this), Math.min(300, 5 << failures));
                if (error instanceof ServerClient.ApiException) {
                    delay = Math.max(delay, ((ServerClient.ApiException) error).retrySeconds);
                }
                nextAttempt = android.os.SystemClock.elapsedRealtime() + delay * 1000L;
                ServerConfig.prefs(this).edit().putString("error",
                        error.getMessage() == null ? "Không kết nối được server" : error.getMessage()).apply();
                if (error instanceof ServerClient.ApiException && (((ServerClient.ApiException) error).status == 401 ||
                        ((ServerClient.ApiException) error).status == 403)) {
                    main.post(this::stopSelf);
                }
            }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        running = false;
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        ServerConfig.prefs(this).edit().putBoolean("running", false).apply();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
