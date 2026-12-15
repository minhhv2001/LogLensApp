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
    }
}
