package vn.loglens.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.*;
import vn.loglens.app.R;

/** Branded launch screen. Authentication UI is always separate from the application shell. */
public final class SplashActivity extends Activity {
  private final Handler handler=new Handler(Looper.getMainLooper());
  private long startedAt;
  private final Runnable openLogin=()->{
    if(isFinishing()||isDestroyed())return;
    Intent next=new Intent(this,LoginActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra(LoginActivity.EXTRA_REAUTHENTICATE,true);
    LoginActivity.copyNotification(getIntent(),next);
    startActivity(next);finish();overridePendingTransition(android.R.anim.fade_in,android.R.anim.fade_out);
  };
  @Override public void onCreate(Bundle state){
    super.onCreate(state);setContentView(R.layout.activity_splash);
    AuthUi.insets(this,findViewById(R.id.splash_root));
    startedAt=state==null?SystemClock.elapsedRealtime():state.getLong("startedAt",SystemClock.elapsedRealtime());
  }
  @Override protected void onStart(){super.onStart();handler.postDelayed(openLogin,Math.max(0,800-(SystemClock.elapsedRealtime()-startedAt)));}
  @Override protected void onStop(){handler.removeCallbacks(openLogin);super.onStop();}
  @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);super.onDestroy();}
  @Override protected void onSaveInstanceState(Bundle out){out.putLong("startedAt",startedAt);super.onSaveInstanceState(out);}
}
