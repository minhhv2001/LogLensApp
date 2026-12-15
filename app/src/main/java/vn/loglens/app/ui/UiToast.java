package vn.loglens.app.ui;

import android.content.Context;
import android.widget.Toast;

final class UiToast {
    private UiToast() {
    }

    static Toast makeText(Context context, CharSequence message, int duration) {
        return Toast.makeText(context, UiText.text(context, message), duration);
    }

    static Toast makeText(Context context, int message, int duration) {
        return Toast.makeText(context, message, duration);
    }
}
