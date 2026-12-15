package vn.loglens.app;

import android.content.*;
import android.content.res.*;
import android.os.LocaleList;

import java.util.Locale;

/**
 * Installation preferences, deliberately independent of backend sessions and credentials.
 */
public final class AppPreferences {
    private static final String FILE = "loglens_preferences";

    private AppPreferences() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean notifications(Context context) {
        return prefs(context).getBoolean("notifications", true);
    }

    public static void notifications(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("notifications", enabled).apply();
    }

    public static String language(Context context) {
        String value = prefs(context).getString("language", "vi");
        return value.equals("vi") || value.equals("en") || value.equals("system") ? value : "vi";
    }

    public static void language(Context context, String language) {
        if (!language.equals("vi") && !language.equals("en") && !language.equals("system")) {
            throw new IllegalArgumentException("Unsupported language");
        }
        prefs(context).edit().putString("language", language).apply();
    }

    public static float font(Context context) {
        float value = prefs(context).getFloat("font", 0);
        return value == 0 || value == .9f || value == 1f || value == 1.15f || value == 1.3f ? value : 0;
    }

    public static void font(Context context, float scale) {
        if (scale != 0 && scale != .9f && scale != 1f && scale != 1.15f && scale != 1.3f) {
            throw new IllegalArgumentException("Unsupported font size");
        }
        prefs(context).edit().putFloat("font", scale).apply();
    }

    private static Locale selectedLocale(Context context) {
        String selected = language(context);
        if (!selected.equals("system")) {
            return Locale.forLanguageTag(selected);
        }
        LocaleList system = Resources.getSystem().getConfiguration().getLocales();
        for (int i = 0; i < system.size(); i++) {
            Locale locale = system.get(i);
            if (locale.getLanguage().equals("vi") || locale.getLanguage().equals("en")) {
                return locale;
            }
        }
        return Locale.forLanguageTag("vi");
    }

    public static String effectiveLanguage(Context context) {
        return selectedLocale(context).getLanguage();
    }

    public static String appearance(Context context) {
        Configuration system = Resources.getSystem().getConfiguration();
        return language(context) + "|" + font(context) + "|" + system.getLocales().toLanguageTags() + "|" +
                system.fontScale;
    }

    public static Context wrap(Context context) {
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        LocaleList languages = new LocaleList(selectedLocale(context));
        configuration.setLocales(languages);
        configuration.setLayoutDirection(languages.get(0));
        float scale = font(context);
        configuration.fontScale = scale == 0 ? Resources.getSystem().getConfiguration().fontScale : scale;
        return context.createConfigurationContext(configuration);
    }
}
