package vn.loglens.app.ui;

import android.content.Context;

import java.util.*;
import java.util.regex.*;

import vn.loglens.app.AppPreferences;
import vn.loglens.app.R;

/**
 * Resource-backed gettext adapter for existing native UI copy; internal filter values stay stable.
 */
public final class UiText {
    private static volatile Dictionary english;

    private UiText() {
    }

    public static String text(Context context, CharSequence value) {
        if (value == null) {
            return "";
        }
        String raw = value.toString();
        if (!AppPreferences.effectiveLanguage(context).equals("en")) {
            return raw;
        }
        Dictionary dictionary = english;
        if (dictionary == null) {
            synchronized (UiText.class) {
                dictionary = english;
                if (dictionary == null) {
                    english = dictionary = new Dictionary(AppPreferences.wrap(context));
                }
            }
        }
        String exact = dictionary.exact.get(raw);
        if (exact != null) {
            return exact;
        }
        for (Rule rule : dictionary.rules) {
            Matcher match = rule.pattern.matcher(raw);
            if (!match.matches()) {
                continue;
            }
            String result = rule.target;
            for (int i = 0; i < rule.tokens.size(); i++) {
                String capture = match.group(i + 1);
                capture = dictionary.exact.getOrDefault(capture, capture);
                result = result.replace(rule.tokens.get(i), capture);
            }
            return result;
        }
        return raw;
    }

    static CharSequence[] items(Context context, CharSequence[] source) {
        if (source == null) {
            return null;
        }
        CharSequence[] result = new CharSequence[source.length];
        for (int i = 0; i < source.length; i++) {
            result[i] = text(context, source[i]);
        }
        return result;
    }

    private static final class Dictionary {
        final Map<String, String> exact = new HashMap<>();
        final List<Rule> rules = new ArrayList<>();

        Dictionary(Context context) {
            String[] source = context.getResources()
                    .getStringArray(R.array.ui_text_source), target = context.getResources()
                    .getStringArray(R.array.ui_text_target);
            for (int i = 0; i < Math.min(source.length, target.length); i++) {
                if (source[i].contains("{0}")) {
                    rules.add(new Rule(source[i], target[i]));
                } else {
                    exact.put(source[i], target[i]);
                }
            }
            rules.sort(Comparator.comparingInt((Rule value) -> value.sourceLength).reversed());
        }
    }

    private static final class Rule {
        final Pattern pattern;
        final String target;
        final int sourceLength;
        final List<String> tokens = new ArrayList<>();

        Rule(String source, String target) {
            this.target = target;
            sourceLength = source.length();
            StringBuilder regex = new StringBuilder("^");
            Matcher placeholders = Pattern.compile("\\{[0-9]\\}").matcher(source);
            int end = 0;
            while (placeholders.find()) {
                regex.append(Pattern.quote(source.substring(end, placeholders.start())))
                        .append(placeholders.start() == 0 ? "([0-9.,+%\\s]+)" : "(.*?)");
                tokens.add(placeholders.group());
                end = placeholders.end();
            }
            regex.append(Pattern.quote(source.substring(end))).append('$');
            pattern = Pattern.compile(regex.toString(), Pattern.DOTALL);
        }
    }
}
