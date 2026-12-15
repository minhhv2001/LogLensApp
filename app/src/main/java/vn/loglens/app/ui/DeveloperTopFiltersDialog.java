package vn.loglens.app.ui;

import android.app.*;
import android.view.Gravity;
import android.widget.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;

/**
 * Local filter draft; no leaderboard request until Apply.
 */
final class DeveloperTopFiltersDialog {
    interface Apply {
        void accept(int year, int month, int mode, String from, String to, String project, String environment);
    }

    private static final String ALL = "Tất cả";
    private final Activity activity;
    private final Collection<String> projects;
    private final Apply apply;
    private int year;
    private int month;
    private int mode;
    private String project;
    private String environment;
    private LocalDate from;
    private LocalDate to;

    DeveloperTopFiltersDialog(Activity activity, int year, int month, int mode, String from, String to, String project,
            String environment, Collection<String> projects, Apply apply) {
        this.activity = activity;
        this.year = year;
        this.month = month;
        this.mode = mode;
        this.project = project;
        this.environment = environment;
        this.projects = projects;
        this.apply = apply;
        this.from = from.isEmpty() ? LocalDate.of(year, 1, 1) : LocalDate.parse(from);
        this.to = to.isEmpty() ? LocalDate.of(year, 12, 31) : LocalDate.parse(to);
    }

    void show() {
        LinearLayout form = column(activity);
        pad(form, 20);
        LinearLayout intro = row(activity);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_filter);
        icon.setColorFilter(BRAND);
        intro.addView(icon, lp(activity, 22, 22));
        TextView hint = text(activity, activity.getString(R.string.top_filter_hint), 12, MUTED, false);
        hint.setPadding(dp(activity, 11), 0, 0, 0);
        intro.addView(hint, new LinearLayout.LayoutParams(0, -2, 1));
        form.addView(intro);
        gap(form, 22);
        section(form, R.string.top_filter_period);
        LinearLayout dates = column(activity);
        field(form, R.string.top_filter_time_mode, String.valueOf(mode), new String[]{"0", "1", "2"},
                new String[]{activity.getString(R.string.top_filter_year_mode), activity.getString(
                        R.string.top_filter_month_mode), activity.getString(R.string.top_filter_range_mode)}, value -> {
                    mode = Integer.parseInt(value);
                    periodFields(dates);
                });
        form.addView(dates);
        periodFields(dates);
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
        AlertDialog dialog = new UiDialog(activity).setTitle(R.string.top_filter_title).setView(scroll)
                .setNegativeButton("Hủy", null).setNeutralButton(R.string.incidents_reset, null)
                .setPositiveButton("Áp dụng", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            dialog.dismiss();
            LocalDate now = LocalDate.now();
            year = now.getYear();
            month = now.getMonthValue();
            mode = 0;
            from = LocalDate.of(year, 1, 1);
            to = LocalDate.of(year, 12, 31);
            project = environment = ALL;
            show();
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (mode == 2 && (to.isBefore(from) || to.isAfter(from.plusYears(5).minusDays(1)))) {
                UiToast.makeText(activity, R.string.top_filter_invalid_range, Toast.LENGTH_LONG).show();
                return;
            }
            dialog.dismiss();
            apply.accept(year, month, mode, mode == 2 ? from.toString() : "", mode == 2 ? to.toString() : "", project,
                    environment);
        });
    }

    private void periodFields(LinearLayout parent) {
        parent.removeAllViews();
        if (mode == 2) {
            dateField(parent, R.string.top_filter_from, true);
            dateField(parent, R.string.top_filter_to, false);
            parent.addView(muted(activity, activity.getString(R.string.top_filter_range_hint)));
            gap(parent, 14);
            return;
        }
        parent.addView(text(activity, activity.getString(R.string.statistics_year), 11, MUTED, false));
        gap(parent, 5);
        LinearLayout field = fieldRow(activity.getString(R.string.statistics_year_value, year));
        field.setContentDescription(activity.getString(R.string.statistics_year_value, year));
        field.setOnClickListener(v -> {
            LinearLayout body = column(activity);
            pad(body, 18);
            body.setGravity(Gravity.CENTER_HORIZONTAL);
            NumberPicker picker = new NumberPicker(activity);
            picker.setMinValue(1970);
            picker.setMaxValue(2100);
            picker.setWrapSelectorWheel(false);
            picker.setValue(year);
            picker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
            body.addView(picker, lp(activity, -2, 170));
            new UiDialog(activity).setTitle(R.string.statistics_year).setView(body).setNegativeButton("Hủy", null)
                    .setPositiveButton("Áp dụng", (dialog, which) -> {
                        year = picker.getValue();
                        periodFields(parent);
                    }).show();
        });
        parent.addView(field, lp(activity, -1, -2));
        gap(parent, 14);
        if (mode == 1) {
            String[] months = new String[12], labels = new String[12];
            for (int n = 0; n < 12; n++) {
                months[n] = String.valueOf(n + 1);
                labels[n] = activity.getString(R.string.top_filter_month_value, n + 1);
            }
            field(parent, R.string.top_filter_month, String.valueOf(month), months, labels,
                    value -> month = Integer.parseInt(value));
        }
    }

    private void dateField(LinearLayout parent, int title, boolean start) {
        parent.addView(text(activity, activity.getString(title), 11, MUTED, false));
        gap(parent, 5);
        LocalDate selected = start ? from : to;
        LinearLayout field = fieldRow(date(selected));
        field.setContentDescription(activity.getString(title) + ": " + date(selected));
        field.setOnClickListener(v -> {
            LocalDate current = start ? from : to;
            DatePickerDialog picker = new DatePickerDialog(activity, (view, y, m, d) -> {
                LocalDate chosen = LocalDate.of(y, m + 1, d);
                if (start) {
                    from = chosen;
                } else {
                    to = chosen;
                }
                caption(field, date(chosen));
            }, current.getYear(), current.getMonthValue() - 1, current.getDayOfMonth());
            picker.setTitle(title);
            ZoneId zone = ZoneId.systemDefault();
            picker.getDatePicker().setMinDate(LocalDate.of(1970, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli());
            picker.getDatePicker().setMaxDate(LocalDate.of(2100, 12, 31).atStartOfDay(zone).toInstant().toEpochMilli());
            picker.show();
        });
        parent.addView(field, lp(activity, -1, -2));
        gap(parent, 14);
    }

    private void section(LinearLayout parent, int title) {
        parent.addView(label(activity, activity.getString(title)));
        gap(parent, 10);
    }

    private LinearLayout fieldRow(String value) {
        LinearLayout field = row(activity);
        field.setMinimumHeight(dp(activity, 52));
        field.setPadding(dp(activity, 14), dp(activity, 11), dp(activity, 13), dp(activity, 11));
        feedback(field, CANVAS, 12);
        field.setFocusable(true);
        TextView caption = text(activity, value, 13, INK, true);
        caption.setMaxLines(2);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        field.addView(caption, new LinearLayout.LayoutParams(0, -2, 1));
        TextView arrow = text(activity, "⌄", 18, BRAND, true);
        arrow.setPadding(dp(activity, 9), 0, 0, 0);
        field.addView(arrow);
        return field;
    }

    private void caption(LinearLayout field, String value) {
        ((TextView) field.getChildAt(0)).setText(value);
        field.setContentDescription(value);
    }

    private void field(LinearLayout parent, int title, String selected, String[] values, String[] labels,
            Consumer<String> chosen) {
        String heading = activity.getString(title);
        parent.addView(text(activity, heading, 11, MUTED, false));
        gap(parent, 5);
        final String[] selection = {selected};
        LinearLayout field = fieldRow(display(selected, values, labels));
        field.setContentDescription(heading + ": " + display(selected, values, labels));
        field.setOnClickListener(
                v -> FilterOptionsDialog.show(activity, heading, values, labels, selection[0], value -> {
                    selection[0] = value;
                    chosen.accept(value);
                    caption(field, display(value, values, labels));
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

    private String date(LocalDate value) {
        return value.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.getDefault()));
    }
}
