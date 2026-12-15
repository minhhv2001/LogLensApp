package vn.loglens.app.ui;

import android.content.Intent;
import android.os.*;
import vn.loglens.app.R;

/**
 * Branded launch screen resumes a valid saved session; expired or missing sessions go to sign-in.
 */
public final class SplashActivity extends PreferenceActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long startedAt;
    private final Runnable openApp = () -> {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Class<?> destination = vn.loglens.app.monitor.ServerConfig.hasSession(
                this) ? MainActivity.class : LoginActivity.class;
        Intent next = new Intent(this, destination).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        LoginActivity.copyNotification(getIntent(), next);
        startActivity(next);
        finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_splash);
        AuthUi.insets(this, findViewById(R.id.splash_root));
        startedAt = state == null ? SystemClock.elapsedRealtime() : state.getLong("startedAt",
                SystemClock.elapsedRealtime());
    }

    @Override
    protected void onStart() {
        super.onStart();
        handler.postDelayed(openApp, Math.max(0, 800 - (SystemClock.elapsedRealtime() - startedAt)));
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(openApp);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putLong("startedAt", startedAt);
        super.onSaveInstanceState(out);
    }
}
