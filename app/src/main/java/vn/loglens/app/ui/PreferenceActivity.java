package vn.loglens.app.ui;

import android.app.Activity;
import android.content.Context;
import vn.loglens.app.AppPreferences;

/**
 * Applies language and font selection without clearing auth, filters or navigation.
 */
public abstract class PreferenceActivity extends Activity {
    private String appearance;

    @Override
    protected void attachBaseContext(Context base) {
        appearance = AppPreferences.appearance(base);
        super.attachBaseContext(AppPreferences.wrap(base));
    }

    protected final boolean refreshAppearance() {
        if (!AppPreferences.appearance(this).equals(appearance)) {
            recreate();
            return true;
        }
        return false;
    }
}
