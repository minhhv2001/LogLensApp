package vn.loglens.app.push;

import android.content.Context;
import com.google.firebase.*;
import com.google.firebase.messaging.FirebaseMessaging;
import org.json.JSONObject;
import vn.loglens.app.monitor.*;

/**
 * Explicit FirebaseOptions avoids requiring google-services plugin in the normal offline build.
 */
public final class FcmBridge {
    public static void enable(Context c) throws Exception {
        if (FirebaseApp.getApps(c).isEmpty()) {
            JSONObject j;
            try (java.io.InputStream in = c.getAssets().open("firebase-client.json")) {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[2048];
                int n;
                while ((n = in.read(b)) >= 0) {
                    out.write(b, 0, n);
                }
                j = new JSONObject(new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8));
            }
            FirebaseApp.initializeApp(c, new FirebaseOptions.Builder().setApplicationId(j.getString("applicationId"))
                    .setApiKey(j.getString("apiKey")).setGcmSenderId(j.getString("senderId"))
                    .setProjectId(j.getString("projectId")).build());
        }
        ServerConfig.prefs(c).edit().putBoolean("pushEnabled", true).putString("pushState", "Đang lấy token FCM…")
                .apply();
        FirebaseMessaging.getInstance().setAutoInitEnabled(true);
        FirebaseMessaging.getInstance().getToken().addOnSuccessListener(token -> PushSupport.token(c, token))
                .addOnFailureListener(error -> PushSupport.state(c,
                        "Chưa lấy được token FCM; kiểm tra Firebase và Google Play services"));
    }

    public static void disable(Context c) {
        if (!FirebaseApp.getApps(c).isEmpty()) {
            FirebaseMessaging.getInstance().setAutoInitEnabled(false);
        }
    }
}
