package vn.loglens.app.push;

import com.google.firebase.messaging.*;
import vn.loglens.app.monitor.PushSupport;

public final class LogLensMessagingService extends FirebaseMessagingService {
    @Override
    public void onNewToken(String token) {
        PushSupport.token(this, token);
    }

    @Override
    public void onMessageReceived(RemoteMessage message) {
        PushSupport.receive(this, message.getData());
    }
}
