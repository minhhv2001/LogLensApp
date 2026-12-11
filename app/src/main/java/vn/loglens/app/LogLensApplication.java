package vn.loglens.app;

public final class LogLensApplication extends android.app.Application {
  @Override public void onCreate() { super.onCreate(); vn.loglens.app.monitor.PushSupport.resume(this); }
}
