package vn.loglens.app.ui;

import android.app.*;
import android.widget.*;

import java.util.*;
import java.util.function.Consumer;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;

/**
 * Staged inbox filters; opening or cancelling never changes the active query.
 */
final class NotificationFiltersDialog {
    interface Apply {
        void accept(String project, String environment, String read);
    }

    private static final String ALL = "Tất cả";
    private final Activity activity;
    private final Collection<String> projects;
    private final Apply apply;
    private String project;
    private String environment;
    private String read;

    NotificationFiltersDialog(Activity activity, String project, String environment, String read,
            Collection<String> projects, Apply apply) {
        this.activity = activity;
        this.project = project;
        this.environment = environment;
        this.read = read;
        this.projects = projects;
        this.apply = apply;
    }

    void show() {
        LinearLayout form = column(activity);
        pad(form, 20);
        LinearLayout intro = row(activity);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_filter);
        icon.setColorFilter(BRAND);
        intro.addView(icon, lp(activity, 22, 22));
        TextView hint = text(activity, activity.getString(R.string.notifications_filter_hint), 12, MUTED, false);
        hint.setPadding(dp(activity, 11), 0, 0, 0);
        intro.addView(hint, new LinearLayout.LayoutParams(0, -2, 1));
        form.addView(intro);
        gap(form, 22);
        section(form, R.string.notifications_read_section);
        field(form, R.string.notifications_read_state, read, new String[]{ALL, "Chưa xem", "Đã xem"},
                new String[]{activity.getString(R.string.notifications_all_states), activity.getString(
                        R.string.notifications_unread), activity.getString(R.string.notifications_read)},
                value -> read = value);
        gap(form, 5);
        section(form, R.string.incidents_scope);
        TreeSet<String> sorted = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String code : projects) {
            if (code.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}")) {
                sorted.add(code);
            }
        }
        List<String> values = new ArrayList<>();
        values.add(ALL);
        values.addAll(sorted);
        field(form, R.string.incidents_project, project, values.toArray(new String[0]), null, value -> project = value);
        field(form, R.string.incidents_environment, environment, new String[]{ALL, "TEST", "STAGING", "PRODUCTION"},
                new String[]{activity.getString(R.string.statistics_all_environments), "TEST", "STAGING", "PRODUCTION"},
                value -> environment = value);
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(form);
        AlertDialog dialog = new UiDialog(activity).setTitle(R.string.notifications_filter_title).setView(scroll)
                .setNegativeButton("Hủy", null).setNeutralButton(R.string.incidents_reset, null)
                .setPositiveButton("Áp dụng", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            dialog.dismiss();
            project = environment = read = ALL;
            show();
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            dialog.dismiss();
            apply.accept(project, environment, read);
        });
    }

    private void section(LinearLayout parent, int title) {
        parent.addView(label(activity, activity.getString(title)));
        gap(parent, 10);
    }

    private void field(LinearLayout parent, int title, String selected, String[] values, String[] labels,
            Consumer<String> chosen) {
        String heading = activity.getString(title);
        parent.addView(text(activity, heading, 11, MUTED, false));
        gap(parent, 5);
        final String[] selection = {selected};
        LinearLayout field = row(activity);
        field.setMinimumHeight(dp(activity, 52));
        field.setPadding(dp(activity, 14), dp(activity, 11), dp(activity, 13), dp(activity, 11));
        feedback(field, CANVAS, 12);
        field.setFocusable(true);
        TextView caption = text(activity, display(selected, values, labels), 13, INK, true);
        caption.setMaxLines(2);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        field.addView(caption, new LinearLayout.LayoutParams(0, -2, 1));
        TextView arrow = text(activity, "⌄", 18, BRAND, true);
        arrow.setPadding(dp(activity, 9), 0, 0, 0);
        field.addView(arrow);
        field.setContentDescription(heading + ": " + display(selected, values, labels));
        field.setOnClickListener(
                v -> FilterOptionsDialog.show(activity, heading, values, labels, selection[0], value -> {
                    selection[0] = value;
                    chosen.accept(value);
                    caption.setText(display(value, values, labels));
                    field.setContentDescription(heading + ": " + display(value, values, labels));
                }));
        parent.addView(field, lp(activity, -1, -2));
        gap(parent, 14);
    }

    private String display(String value, String[] values, String[] labels) {
        for (int n = 0; n < values.length; n++) {
            if (values[n].equals(value)) {
                return labels == null ? (value.equals(ALL) ? activity.getString(
                        R.string.statistics_all_projects) : UiText.text(activity, value)) : labels[n];
            }
        }
        return value;
    }
}
