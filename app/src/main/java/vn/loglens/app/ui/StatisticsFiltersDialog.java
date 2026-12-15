package vn.loglens.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.view.Gravity;
import android.widget.*;

import java.util.*;
import java.util.function.Consumer;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;

/**
 * Statistics filters are staged locally; Apply is the only action that changes the query.
 */
final class StatisticsFiltersDialog {
    interface Apply {
        void accept(int year, String project, String environment, String order, String type);
    }

    private static final String ALL = "Tất cả";
    private final Activity activity;
    private final Apply apply;
    private final Collection<String> projects;
    private int year;
    private String project;
    private String environment;
    private String order;
    private String type;

    StatisticsFiltersDialog(Activity activity, int year, String project, String environment, String order, String type,
            Collection<String> projects, Apply apply) {
        this.activity = activity;
        this.year = year;
        this.project = project;
        this.environment = environment;
        this.order = order;
        this.type = type;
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
        TextView hint = text(activity, activity.getString(R.string.statistics_filter_hint), 12, MUTED, false);
        hint.setPadding(dp(activity, 11), 0, 0, 0);
        intro.addView(hint, new LinearLayout.LayoutParams(0, -2, 1));
        form.addView(intro);
        gap(form, 22);
        section(form, R.string.statistics_period);
        form.addView(text(activity, activity.getString(R.string.statistics_year), 11, MUTED, false));
        gap(form, 5);
        LinearLayout yearField = fieldRow(activity.getString(R.string.statistics_year_value, year));
        yearField.setContentDescription(activity.getString(R.string.statistics_year_value, year));
        yearField.setOnClickListener(v -> {
            LinearLayout body = column(activity);
            pad(body, 18);
            NumberPicker picker = new NumberPicker(activity);
            picker.setMinValue(1970);
            picker.setMaxValue(2100);
            picker.setWrapSelectorWheel(false);
            picker.setValue(year);
            picker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
            body.setGravity(Gravity.CENTER_HORIZONTAL);
            body.addView(picker, lp(activity, -2, 170));
            new UiDialog(activity).setTitle(R.string.statistics_year).setView(body).setNegativeButton("Hủy", null)
                    .setPositiveButton("Áp dụng", (dialog, which) -> {
                        year = picker.getValue();
                        caption(yearField, activity.getString(R.string.statistics_year_value, year));
                    }).show();
        });
        form.addView(yearField, lp(activity, -1, -2));
        gap(form, 18);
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
        gap(form, 4);
        section(form, R.string.statistics_ranking);
        field(form, R.string.statistics_order, order, new String[]{"DESC", "ASC"},
                new String[]{activity.getString(R.string.statistics_order_desc), activity.getString(
                        R.string.statistics_order_asc)}, value -> order = value);
        gap(form, 4);
        section(form, R.string.statistics_exception);
        form.addView(muted(activity, activity.getString(R.string.statistics_exception_hint)));
        gap(form, 8);
        EditText exception = input(activity, activity.getString(R.string.statistics_exception_placeholder), type,
                false);
        exception.setContentDescription(activity.getString(R.string.statistics_exception));
        exception.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
        form.addView(exception, lp(activity, -1, -2));
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(form);
        AlertDialog dialog = new UiDialog(activity).setTitle(R.string.statistics_filter_title).setView(scroll)
                .setNegativeButton("Hủy", null).setNeutralButton(R.string.incidents_reset, null)
                .setPositiveButton("Áp dụng", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            dialog.dismiss();
            year = Calendar.getInstance().get(Calendar.YEAR);
            project = environment = ALL;
            order = "DESC";
            type = "";
            show();
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            type = exception.getText().toString().trim();
            dialog.dismiss();
            apply.accept(year, project, environment, order, type);
        });
    }

    private void section(LinearLayout parent, int resource) {
        parent.addView(label(activity, activity.getString(resource)));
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
}
