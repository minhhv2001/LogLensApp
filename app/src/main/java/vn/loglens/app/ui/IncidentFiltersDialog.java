package vn.loglens.app.ui;

import android.app.*;
import android.content.Context;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;

import java.util.*;
import java.util.function.*;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;

/**
 * Staged filters for the real paginated incident API; no requests before Apply.
 */
final class IncidentFiltersDialog {
    private static final String ALL = "Tất cả";
    private static final long HOUR = 3600000L;
    private static final long DAY = 24 * HOUR;
    private final Activity activity;
    private final IncidentListPanel.Filters original;
    private final Consumer<IncidentListPanel.Filters> apply;
    private final Runnable reset;
    private String project;
    private String environment;
    private String severity;
    private String status;
    private String source;
    private long window;
    private long from;
    private long to;

    IncidentFiltersDialog(Activity activity, IncidentListPanel.Filters filters,
            Consumer<IncidentListPanel.Filters> apply, Runnable reset) {
        this.activity = activity;
        original = filters;
        this.apply = apply;
        this.reset = reset;
        project = filters.project.equals(ALL) ||
                filters.project.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}") ? filters.project : ALL;
        environment = filters.environment;
        severity = filters.severity;
        status = filters.status;
        source = filters.source.equals("Server nhận exception") ? filters.source : ALL;
        window = filters.window;
        from = filters.from;
        to = filters.to;
    }

    void show(String[] availableProjects) {
        LinearLayout form = column(activity);
        pad(form, 20);
        form.addView(muted(activity, activity.getString(R.string.incidents_filter_hint)));
        gap(form, 18);
        section(form, R.string.incidents_scope);
        TreeSet<String> codes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String code : availableProjects) {
            if (code.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}")) {
                codes.add(code);
            }
        }
        if (project.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}")) {
            codes.add(project);
        }
        List<String> projects = new ArrayList<>();
        projects.add(ALL);
        projects.addAll(codes);
        field(form, activity.getString(R.string.incidents_project), project, projects.toArray(new String[0]), null,
                value -> project = value);
        String[] envValues = {ALL, "Production", "Staging", "Test"};
        String[] envLabels = {UiText.text(activity, ALL), "PRODUCTION", "STAGING", "TEST"};
        field(form, activity.getString(R.string.incidents_environment), environment, envValues, envLabels,
                value -> environment = value);
        gap(form, 4);
        section(form, R.string.incidents_resolution);
        String[] levels = {ALL, "Nghiêm trọng", "Cao", "Trung bình", "Thấp", "Chưa phân loại"};
        String[] levelLabels = {UiText.text(activity, ALL), activity.getString(
                R.string.dashboard_level_critical), activity.getString(
                R.string.dashboard_level_high), activity.getString(R.string.dashboard_level_medium), activity.getString(
                R.string.dashboard_level_low), activity.getString(R.string.dashboard_level_unknown)};
        field(form, activity.getString(R.string.incidents_severity), severity, levels, levelLabels,
                value -> severity = value);
        String[] states = {ALL, "Mới", "Đang xử lý", "Đã xử lý"};
        String[] stateLabels = {UiText.text(activity, ALL), activity.getString(R.string.status_new), activity.getString(
                R.string.dashboard_in_progress), activity.getString(R.string.dashboard_resolved)};
        field(form, activity.getString(R.string.incidents_status), status, states, stateLabels,
                value -> status = value);
        gap(form, 4);
        section(form, R.string.incidents_time);
        LinearLayout period = fieldRow(timeLabel(activity, window, from, to));
        form.addView(period, lp(activity, -1, -2));
        gap(form, 15);
        period.setOnClickListener(view -> {
            String[] values = {"ALL", "HOUR", "DAY", "WEEK", "MONTH", "CUSTOM"};
            String[] labels = {activity.getString(R.string.incidents_all_time), activity.getString(
                    R.string.incidents_last_hour), activity.getString(R.string.dashboard_24hours), activity.getString(
                    R.string.dashboard_7days), activity.getString(R.string.dashboard_30days), activity.getString(
                    R.string.incidents_custom_time)};
            String selected = window == 0 ? "ALL" : window < 0 ? "CUSTOM" :
                    window == HOUR ? "HOUR" : window == DAY ? "DAY" : window == 7 * DAY ? "WEEK" : "MONTH";
            FilterOptionsDialog.show(activity, activity.getString(R.string.incidents_time), values, labels, selected,
                    value -> {
                        if (value.equals("CUSTOM")) {
                            long now = System.currentTimeMillis();
                            dateTime(activity.getString(R.string.incidents_from), from > 0 ? from : now - DAY,
                                    start -> dateTime(activity.getString(R.string.incidents_to), to > 0 ? to : now,
                                            end -> {
                                                long last = end + 59999;
                                                if (start < 0 || last < start) {
                                                    UiToast.makeText(activity, R.string.incidents_invalid_time,
                                                            Toast.LENGTH_LONG).show();
                                                    return;
                                                }
                                                window = -1;
                                                from = start;
                                                to = last;
                                                caption(period, timeLabel(activity, window, from, to));
                                            }));
                            return;
                        }
                        window = value.equals("ALL") ? 0 : value.equals("HOUR") ? HOUR : value.equals(
                                "DAY") ? DAY : value.equals("WEEK") ? 7 * DAY : 30 * DAY;
                        from = to = 0;
                        caption(period, timeLabel(activity, window, from, to));
                    });
        });
        LinearLayout technical = column(activity);
        EditText function = extra(technical, R.string.incidents_function,
                all(original.function) ? "" : original.function, 255);
        EditText exception = extra(technical, R.string.incidents_exception, original.exceptionType, 500);
        field(technical, activity.getString(R.string.incidents_source), source,
                new String[]{ALL, "Server nhận exception"},
                new String[]{UiText.text(activity, ALL), activity.getString(R.string.incidents_server_logs)},
                value -> source = value);
        TextView more = button(activity, activity.getString(R.string.incidents_more_filters) + "  ▾", false, () -> {
        });
        more.setOnClickListener(view -> {
            boolean expanded = technical.getVisibility() != View.VISIBLE;
            technical.setVisibility(expanded ? View.VISIBLE : View.GONE);
            more.setText(activity.getString(R.string.incidents_more_filters) + (expanded ? "  ▴" : "  ▾"));
        });
        more.setTextSize(12);
        form.addView(more, lp(activity, -1, -2));
        gap(form, 10);
        technical.setVisibility(!all(original.function) || !all(original.source) ||
                !original.exceptionType.isEmpty() ? View.VISIBLE : View.GONE);
        form.addView(technical);
        more.setText(activity.getString(R.string.incidents_more_filters) +
                (technical.getVisibility() == View.VISIBLE ? "  ▴" : "  ▾"));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog dialog = new UiDialog(activity).setTitle(R.string.incidents_advanced).setView(scroll)
                .setNegativeButton("Hủy", null).setNeutralButton(R.string.incidents_reset, (view, which) -> reset.run())
                .setPositiveButton("Áp dụng", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (window < 0 && (from < 0 || to < from)) {
                UiToast.makeText(activity, R.string.incidents_invalid_time, Toast.LENGTH_LONG).show();
                return;
            }
            apply.accept(new IncidentListPanel.Filters(project, environment, severity, status, original.query,
                    function.getText().toString().trim(), source, window, from, to,
                    exception.getText().toString().trim()));
            dialog.dismiss();
        });
    }

    private void section(LinearLayout parent, int label) {
        parent.addView(label(activity, activity.getString(label)));
        gap(parent, 10);
    }

    private LinearLayout fieldRow(String value) {
        LinearLayout row = row(activity);
        row.setMinimumHeight(dp(activity, 51));
        row.setPadding(dp(activity, 13), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        feedback(row, CANVAS, 12);
        TextView title = text(activity, value, 13, INK, true);
        title.setMaxLines(2);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView arrow = text(activity, "⌄", 18, BRAND, true);
        arrow.setPadding(dp(activity, 8), 0, 0, 0);
        row.addView(arrow);
        row.setFocusable(true);
        return row;
    }

    private void caption(LinearLayout field, String value) {
        ((TextView) field.getChildAt(0)).setText(value);
        field.setContentDescription(value);
    }

    private void field(LinearLayout parent, String title, String selected, String[] values, String[] labels,
            Consumer<String> chosen) {
        parent.addView(text(activity, title, 11, MUTED, false));
        gap(parent, 5);
        final String[] selection = {selected};
        LinearLayout field = fieldRow(display(selected, values, labels));
        field.setContentDescription(title + ": " + display(selected, values, labels));
        field.setOnClickListener(
                view -> FilterOptionsDialog.show(activity, title, values, labels, selection[0], value -> {
                    selection[0] = value;
                    chosen.accept(value);
                    caption(field, display(value, values, labels));
                }));
        parent.addView(field, lp(activity, -1, -2));
        gap(parent, 13);
    }

    private String display(String value, String[] values, String[] labels) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(value)) {
                return labels == null ? UiText.text(activity, value) : labels[i];
            }
        }
        return UiText.text(activity, value);
    }

    private EditText extra(LinearLayout parent, int label, String value, int limit) {
        parent.addView(text(activity, activity.getString(label), 11, MUTED, false));
        gap(parent, 5);
        EditText field = input(activity, activity.getString(label), value, false);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        parent.addView(field);
        gap(parent, 13);
        return field;
    }

    private void dateTime(String title, long initial, LongConsumer chosen) {
        Calendar value = Calendar.getInstance();
        value.setTimeInMillis(initial);
        DatePickerDialog date = new DatePickerDialog(activity, (view, year, month, day) -> {
            TimePickerDialog time = new TimePickerDialog(activity, (clock, hour, minute) -> {
                Calendar selected = Calendar.getInstance();
                selected.clear();
                selected.set(year, month, day, hour, minute);
                chosen.accept(selected.getTimeInMillis());
            }, value.get(Calendar.HOUR_OF_DAY), value.get(Calendar.MINUTE), true);
            time.setTitle(title);
            time.show();
        }, value.get(Calendar.YEAR), value.get(Calendar.MONTH), value.get(Calendar.DAY_OF_MONTH));
        date.setTitle(title);
        date.show();
    }

    static boolean all(String value) {
        return value == null || value.isEmpty() || value.equals(ALL);
    }

    static int activeCount(IncidentListPanel.Filters value) {
        return (all(value.project) ? 0 : 1) + (all(value.environment) ? 0 : 1) + (all(value.severity) ? 0 : 1) +
                (all(value.status) ? 0 : 1) + (value.window == 0 ? 0 : 1) + (all(value.function) ? 0 : 1) +
                (all(value.source) ? 0 : 1) + (value.exceptionType.isEmpty() ? 0 : 1);
    }

    static String summary(Context context, IncidentListPanel.Filters value) {
        List<String> parts = new ArrayList<>();
        if (!all(value.project)) {
            parts.add(value.project);
        }
        if (!all(value.environment)) {
            parts.add(value.environment.toUpperCase(Locale.ROOT));
        }
        if (!all(value.severity)) {
            parts.add(UiText.text(context, value.severity));
        }
        if (!all(value.status)) {
            parts.add(UiText.text(context, value.status));
        }
        if (!value.exceptionType.isEmpty()) {
            parts.add(value.exceptionType.substring(value.exceptionType.lastIndexOf('.') + 1));
        }
        parts.add(timeLabel(context, value.window, value.from, value.to));
        return String.join(" · ", parts);
    }

    private static String timeLabel(Context context, long window, long from, long to) {
        if (window == 0) {
            return context.getString(R.string.incidents_all_time);
        }
        if (window == HOUR) {
            return context.getString(R.string.incidents_last_hour);
        }
        if (window > 0) {
            return context.getString(window == DAY ? R.string.dashboard_24hours :
                    window == 7 * DAY ? R.string.dashboard_7days : R.string.dashboard_30days);
        }
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault());
        return format.format(new Date(from)) + " – " + format.format(new Date(to));
    }
}
