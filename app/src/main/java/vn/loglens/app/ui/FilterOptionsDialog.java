package vn.loglens.app.ui;

import android.app.*;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;

import java.util.function.Consumer;

import static vn.loglens.app.ui.MonitorUi.*;

/**
 * Readable choice rows; display labels never replace the raw API values.
 */
final class FilterOptionsDialog {
    private FilterOptionsDialog() {
    }

    static void show(Activity activity, String title, String[] values, String[] labels, String selected,
            Consumer<String> chosen) {
        LinearLayout body = column(activity);
        pad(body, 18);
        body.addView(text(activity, title, 19, INK, true));
        gap(body, 14);
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout options = column(activity);
        scroll.addView(options);
        body.addView(scroll, lp(activity, -1, Math.min(values.length * 58, Math.round(
                activity.getResources().getDisplayMetrics().heightPixels /
                        activity.getResources().getDisplayMetrics().density * .5f))));
        AlertDialog dialog = new UiDialog(activity).setView(body).setNegativeButton("Hủy", null).create();
        for (int i = 0; i < values.length; i++) {
            final String value = values[i];
            boolean active = value.equals(selected);
            LinearLayout row = row(activity);
            row.setMinimumHeight(dp(activity, 51));
            row.setPadding(dp(activity, 13), dp(activity, 10), dp(activity, 12), dp(activity, 10));
            feedback(row, active ? SOFT : CANVAS, 12);
            String caption = labels == null ? UiText.text(activity, value) : labels[i];
            TextView label = text(activity, caption, 14, active ? BRAND : INK, active);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            RadioButton radio = new RadioButton(activity);
            radio.setButtonTintList(ColorStateList.valueOf(BRAND));
            radio.setChecked(active);
            radio.setClickable(false);
            radio.setFocusable(false);
            radio.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(radio, lp(activity, 28, 28));
            row.setFocusable(true);
            row.setContentDescription(caption);
            row.setOnClickListener(view -> {
                chosen.accept(value);
                dialog.dismiss();
            });
            options.addView(row, lp(activity, -1, -2));
            gap(options, 7);
        }
        dialog.show();
    }
}
