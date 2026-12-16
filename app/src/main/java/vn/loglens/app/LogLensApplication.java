package vn.loglens.app;

public final class LogLensApplication extends android.app.Application {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(AppPreferences.wrap(base));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        vn.loglens.app.monitor.ServerConfig.migrateUbuntuTest(this);
        vn.loglens.app.monitor.PushSupport.resume(this);
        new Thread(() -> {
            java.io.File folder = new java.io.File(getCacheDir(), "note-images");
            java.io.File[] files = folder.listFiles();
            if (files == null) return;
            long cutoff = System.currentTimeMillis() - java.util.concurrent.TimeUnit.DAYS.toMillis(1);
            for (java.io.File file : files) {
                if (file.isFile() && file.getName().matches("[a-fA-F0-9-]{36}\\.jpg") &&
                        file.lastModified() > 0 && file.lastModified() < cutoff) file.delete();
            }
        }, "loglens-cache-cleanup").start();
    }
}
