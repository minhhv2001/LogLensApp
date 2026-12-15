package vn.loglens.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.time.*;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.*;

/**
 * Real API dashboard. A failed request never becomes a zero or a sample chart.
 */
final class DashboardPanel {
    private static final long DAY = 86400000L;

    interface Actions {
        void list(String project, String environment, long from, long to, String status, String severity);

        void detail(String id);
    }

    private final Activity activity;
    private final Runnable redraw;
    private final Actions actions;
    private String project = "T\u1ea5t c\u1ea3";
    private String environment = "T\u1ea5t c\u1ea3";
    private String timeMode = "ROLLING";
    private String customFrom = "";
    private String customTo = "";
    private long window = 24 * 3600000L;
    private long from;
    private long to;
    private long receivedAt;
    private DashboardData data;
    private String attemptedKey = "";
    private String error = "";
    private boolean loading;
    private boolean closed;
    private boolean visible;
    private boolean backendConnected;
    private int generation;
    private final Handler handler = new Handler(android.os.Looper.getMainLooper());
    private final Runnable refresh = () -> {
        if (!closed && visible) {
            load(true);
        }
    };

    DashboardPanel(Activity activity, Runnable redraw, Actions actions) {
        this.activity = activity;
        this.redraw = redraw;
        this.actions = actions;
    }

    void restore(Bundle state) {
        if (state == null) {
            return;
        }
        project = state.getString("dashboardProject", "Tất cả");
        environment = state.getString("dashboardEnvironment", "Tất cả");
        window = state.getLong("dashboardWindow", DAY);
        timeMode = state.getString("dashboardTimeMode", "ROLLING");
        customFrom = state.getString("dashboardCustomFrom", "");
        customTo = state.getString("dashboardCustomTo", "");
        if (window != DAY && window != 7 * DAY && window != 30 * DAY) {
            window = DAY;
        }
        if (!java.util.Arrays.asList("ROLLING", "MONTH", "YEAR", "CUSTOM").contains(timeMode)) {
            timeMode = "ROLLING";
        }
        if (timeMode.equals("CUSTOM")) {
            try {
                LocalDate.parse(customFrom);
                LocalDate.parse(customTo);
            } catch (Exception invalid) {
                timeMode = "ROLLING";
                customFrom = customTo = "";
            }
        }
    }

    void save(Bundle state) {
        state.putString("dashboardProject", project);
        state.putString("dashboardEnvironment", environment);
        state.putLong("dashboardWindow", window);
        state.putString("dashboardTimeMode", timeMode);
        state.putString("dashboardCustomFrom", customFrom);
        state.putString("dashboardCustomTo", customTo);
    }

    void invalidate() {
        attemptedKey = "";
    }

    void close() {
        closed = true;
        generation++;
        handler.removeCallbacks(refresh);
    }

    void pause() {
        visible = false;
        handler.removeCallbacks(refresh);
    }

    void resume() {
        if (data != null && System.currentTimeMillis() - receivedAt > 60000) {
            attemptedKey = "";
        }
    }

    private String key() {
        return ServerConfig.url(activity) + "|" + ServerConfig.key(activity) + "|" + project + "|" + environment + "|" +
                window + "|" + timeMode + "|" + customFrom + "|" + customTo;
    }

    private boolean configured() {
        return ServerConfig.configured(activity);
    }

    void render(LinearLayout parent) {
        render(parent, false);
    }

    void renderStatistics(LinearLayout parent) {
        render(parent, true);
    }

    private void render(LinearLayout parent, boolean statistics) {
        visible = true;
        if (data != null && !loading) {
            handler.removeCallbacks(refresh);
            handler.postDelayed(refresh, 60000);
        }
        if (!key().equals(attemptedKey)) {
            data = null;
            error = "";
            backendConnected = false;
            if (configured()) {
                load(false);
            }
        }
        LinearLayout heading = row(activity);
        LinearLayout title = column(activity);
        TextView headline = text(activity, statistics ? "Thống kê" : "Tổng quan", 24, INK, true);
        headline.setLetterSpacing(-.02f);
        title.addView(headline);
        gap(title, 5);
        title.addView(text(activity, activity.getString(R.string.dashboard_subtitle), 12, MUTED, false));
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(refreshIcon(), lp(activity, 48, 48));
        parent.addView(heading);
        gap(parent, 16);
        filterBar(parent);
        connection(parent);
        if (statistics) {
            statisticsContent(parent, data);
            return;
        }
        overviewContent(parent, data);
    }

    private void overviewContent(LinearLayout parent, DashboardData d) {
        LinearLayout hero = card(activity);
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFF3E347D, 0xFF6453CC});
        background.setCornerRadius(dp(activity, 20));
        hero.setBackground(background);
        hero.addView(text(activity, activity.getString(R.string.dashboard_total_incidents), 12, 0xFFDFD9FF, true));
        gap(hero, 10);
        LinearLayout totals = row(activity);
        totals.addView(text(activity, d == null ? "—" : number(d.total), 40, WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout rate = column(activity);
        rate.setGravity(Gravity.END);
        rate.addView(text(activity, d == null ? "—" : percent(d.resolved, d.total), 25, WHITE, true));
        TextView rateLabel = text(activity, "Tỉ lệ đã xử lý", 10, 0xFFDFD9FF, false);
        rateLabel.setGravity(Gravity.END);
        rate.addView(rateLabel);
        totals.addView(rate);
        hero.addView(totals);
        gap(hero, 12);
        hero.addView(text(activity,
                activity.getString(R.string.dashboard_analysis_coverage, d == null ? "—" : number(d.analyzed),
                        d == null ? "—" : number(d.total)), 12, WHITE, false));
        if (d != null) {
            gap(hero, 8);
            ProgressBar coverage = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            coverage.setMax(1000);
            coverage.setProgress(d.total == 0 ? 0 : (int) Math.round(d.analyzed * 1000.0 / d.total));
            coverage.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFB8A8FF));
            coverage.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x445F5AA4));
            hero.addView(coverage, lp(activity, -1, 5));
        }
        gap(hero, 10);
        hero.addView(text(activity, activity.getString(R.string.dashboard_total_hint), 10, 0xFFDFD9FF, false));
        addCard(parent, hero);
        LinearLayout statuses = row(activity);
        overviewMetric(statuses, d == null ? null : d.fresh, activity.getString(R.string.dashboard_new), RED,
                d == null ? null : () -> open("Mới", "Tất cả"));
        overviewMetric(statuses, d == null ? null : d.processing, activity.getString(R.string.dashboard_in_progress),
                AMBER, d == null ? null : () -> open("Đang xử lý", "Tất cả"));
        overviewMetric(statuses, d == null ? null : d.resolved, activity.getString(R.string.dashboard_resolved), GREEN,
                d == null ? null : () -> open("Đã xử lý", "Tất cả"));
        parent.addView(statuses);
        gap(parent, 10);
        LinearLayout repeats = row(activity);
        overviewMetric(repeats, d == null ? null : d.totalOccurrences,
                activity.getString(R.string.dashboard_occurrences), BRAND, null);
        overviewMetric(repeats, d == null ? null : d.duplicateEvents, activity.getString(R.string.dashboard_repeats),
                BRAND, null);
        parent.addView(repeats);
        gap(parent, 15);
        if (d != null && d.total == 0) {
            LinearLayout empty = card(activity);
            empty.addView(text(activity, "Không có lỗi trong bộ lọc này", 15, GREEN, true));
            gap(empty, 6);
            empty.addView(muted(activity, "Thử chọn dự án, môi trường hoặc khoảng thời gian khác."));
            addCard(parent, empty);
        }
        final String[] names = {activity.getString(R.string.dashboard_level_critical), activity.getString(
                R.string.dashboard_level_high), activity.getString(R.string.dashboard_level_medium), activity.getString(
                R.string.dashboard_level_low), activity.getString(R.string.dashboard_level_unknown)};
        final String[] filters = {"Nghiêm trọng", "Cao", "Trung bình", "Thấp", "Chưa phân loại"};
        final int[] colors = {RED, AMBER, BRAND, GREEN, MUTED};
        LinearLayout severity = chartCard(activity.getString(R.string.dashboard_severity),
                activity.getString(R.string.dashboard_severity_hint));
        columns(severity, names, d == null ? null : d.levels, colors, 0, false, index -> {
            if (d != null) {
                open("Tất cả", filters[index]);
            }
        }, 265);
        for (int i = 0; i < names.length; i++) {
            final int selected = i;
            legend(severity, names[i], d == null ? "—" : number(d.levels[i]),
                    d == null ? "" : percent(d.levels[i], d.total), colors[i],
                    d == null ? null : () -> open("Tất cả", filters[selected]));
        }
        gap(severity, 7);
        severity.addView(muted(activity, activity.getString(R.string.dashboard_severity_unknown)));
        addCard(parent, severity);
        bucketColumns(parent, activity.getString(R.string.dashboard_trend_title),
                activity.getString(R.string.dashboard_trend_hint), d == null ? null : d.trend, true);
        bucketColumns(parent, activity.getString(R.string.dashboard_projects_title),
                activity.getString(R.string.dashboard_projects_hint), d == null ? null : d.projects, false);
        priorities(parent, d);
    }

    private void overviewMetric(LinearLayout parent, Long value, String caption, int color, Runnable click) {
        LinearLayout tile = card(activity);
        tile.setMinimumHeight(dp(activity, 102));
        tile.setGravity(Gravity.CENTER);
        TextView count = text(activity, value == null ? "—" : number(value), 27, color, true);
        count.setGravity(Gravity.CENTER);
        tile.addView(count, new LinearLayout.LayoutParams(-1, -2));
        gap(tile, 6);
        TextView title = text(activity, caption, 11, INK, true);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        tile.addView(title, new LinearLayout.LayoutParams(-1, -2));
        if (click != null) {
            touchCard(tile);
            tile.setFocusable(true);
            tile.setOnClickListener(view -> click.run());
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (parent.getChildCount() > 0) {
            params.leftMargin = dp(activity, 8);
        }
        parent.addView(tile, params);
    }

    private void touchCard(View view) {
        android.graphics.drawable.GradientDrawable mask = new android.graphics.drawable.GradientDrawable();
        mask.setColor(WHITE);
        mask.setCornerRadius(dp(activity, 17));
        view.setForeground(
                new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x245658E8),
                        null, mask));
    }

    private void columns(LinearLayout card, String[] labels, long[] counts, int[] colors, int step, boolean latest,
            java.util.function.IntConsumer click, int height) {
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        OverviewColumns chart = new OverviewColumns(activity, labels, counts, colors, click);
        int available = activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 70);
        int width = step == 0 ? available : Math.max(dp(activity, 46 + labels.length * step), available);
        scroll.addView(chart, new FrameLayout.LayoutParams(width, dp(activity, height)));
        card.addView(scroll, lp(activity, -1, height));
        if (latest) {
            scroll.post(() -> scroll.fullScroll(View.FOCUS_RIGHT));
        }
    }

    private void bucketColumns(LinearLayout parent, String title, String hint, List<DashboardData.Bucket> source,
            boolean time) {
        List<DashboardData.Bucket> rows =
                source == null ? java.util.Collections.emptyList() : new java.util.ArrayList<>(source);
        if (!time) {
            rows.sort((a, b) -> Long.compare(b.count, a.count));
        }
        String[] labels = new String[rows.size()];
        long[] counts = source == null ? null : new long[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            labels[i] = rows.get(i).label;
            counts[i] = rows.get(i).count;
        }
        LinearLayout card = chartCard(title, hint);
        columns(card, labels, counts, null, time ? 54 : 76, time, index -> {
            DashboardData.Bucket selected = rows.get(index);
            if (!time && selected.label.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}")) {
                actions.list(selected.label, environment, from, to, "Tất cả", "Tất cả");
                return;
            }
            new UiDialog(activity).setTitle(selected.label)
                    .setMessage(activity.getString(R.string.dashboard_count_incidents, number(selected.count)))
                    .setPositiveButton("Đóng", null).show();
        }, 245);
        if (rows.size() > 4) {
            gap(card, 7);
            card.addView(muted(activity, activity.getString(R.string.dashboard_column_swipe)));
        }
        addCard(parent, card);
    }

    private void priorities(LinearLayout parent, DashboardData d) {
        gap(parent, 3);
        LinearLayout heading = row(activity);
        heading.addView(text(activity, activity.getString(R.string.dashboard_priority_title), 20, INK, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        TextView all = button(activity, activity.getString(R.string.dashboard_priority_all), false,
                () -> open("Tất cả", "Tất cả"));
        all.setTextSize(10);
        all.setEnabled(d != null);
        heading.addView(all);
        parent.addView(heading);
        gap(parent, 7);
        parent.addView(muted(activity, activity.getString(R.string.dashboard_priority_rule)));
        gap(parent, 10);
        if (d != null && d.priorityTotal != null) {
            parent.addView(
                    pill(activity, activity.getString(R.string.dashboard_priority_count, number(d.priorityTotal)),
                            d.priorityTotal > 0 ? RED : GREEN, d.priorityTotal > 0 ? 0xFFFFEEF2 : 0xFFEAF7F1));
            gap(parent, 11);
        }
        if (d == null) {
            LinearLayout state = card(activity);
            if (loading) {
                LinearLayout row = row(activity);
                ProgressBar progress = new ProgressBar(activity);
                progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(BRAND));
                row.addView(progress, lp(activity, 20, 20));
                TextView label = muted(activity, activity.getString(R.string.dashboard_priority_loading));
                label.setPadding(dp(activity, 9), 0, 0, 0);
                row.addView(label);
                state.addView(row);
            } else {
                state.addView(muted(activity, activity.getString(R.string.dashboard_priority_unavailable)));
            }
            addCard(parent, state);
            return;
        }
        if (d.priority.isEmpty()) {
            LinearLayout state = card(activity);
            state.addView(text(activity, activity.getString(R.string.dashboard_priority_empty), 13, GREEN, true));
            addCard(parent, state);
            return;
        }
        for (DashboardData.Priority incident : d.priority) {
            LinearLayout card = card(activity);
            touchCard(card);
            int color = incident.severity.equals("CRITICAL") ? RED : AMBER;
            LinearLayout flags = row(activity);
            flags.addView(pill(activity, levelName(incident.severity), color,
                    incident.severity.equals("CRITICAL") ? 0xFFFFEEF2 : 0xFFFFF3E3));
            flags.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
            flags.addView(StatusBadge.create(activity, incident.status));
            card.addView(flags);
            gap(card, 10);
            TextView summary = text(activity, incident.summary, 16, INK, true);
            summary.setMaxLines(3);
            summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(summary);
            gap(card, 8);
            card.addView(text(activity, incident.project + " · " + incident.environment, 11, BRAND, true));
            if (!incident.location.isEmpty()) {
                gap(card, 7);
                TextView location = muted(activity, incident.location);
                location.setMaxLines(2);
                location.setEllipsize(android.text.TextUtils.TruncateAt.END);
                card.addView(location);
            }
            gap(card, 8);
            card.addView(muted(activity, incident.assignee.isEmpty() ? activity.getString(
                    R.string.dashboard_priority_unassigned) : incident.assignee));
            gap(card, 4);
            card.addView(text(activity, date(incident.occurredAt), 10, MUTED, false));
            gap(card, 12);
            card.addView(button(activity, activity.getString(R.string.dashboard_priority_open), false,
                    () -> actions.detail(incident.id)));
            card.setFocusable(true);
            card.setOnClickListener(view -> actions.detail(incident.id));
            addCard(parent, card);
        }
        parent.addView(muted(activity, activity.getString(R.string.dashboard_priority_sort)));
    }

    private void statisticsContent(LinearLayout parent, DashboardData d) {
        LinearLayout hero = card(activity);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFF202947, 0xFF4940A5});
        bg.setCornerRadius(dp(activity, 18));
        hero.setBackground(bg);
        hero.addView(text(activity, "LỖI TRONG KHOẢNG ĐÃ CHỌN", 10, 0xFFCCD4EE, true));
        gap(hero, 10);
        LinearLayout overview = row(activity);
        overview.addView(text(activity, d == null ? "—" : number(d.total), 38, WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout rate = column(activity);
        rate.setGravity(Gravity.END);
        rate.addView(text(activity, d == null ? "—" : percent(d.resolved, d.total), 26, WHITE, true));
        rate.addView(text(activity, "Tỉ lệ đã xử lý", 11, 0xFFCCD4EE, false));
        overview.addView(rate);
        hero.addView(overview);
        gap(hero, 14);
        hero.addView(text(activity, d == null ? "Chờ số liệu từ server" :
                        number(d.resolved) + " đã xử lý  ·  " + number(d.fresh + d.processing) + " cần xử lý", 12, WHITE,
                false));
        addCard(parent, hero);
        LinearLayout metrics = row(activity);
        statMetric(metrics, d == null ? "—" : number(d.analyzed), "Đã phân tích",
                d == null ? "Chưa có số liệu" : percent(d.analyzed, d.total) + " tổng lỗi", BRAND);
        statMetric(metrics, d == null ? "—" : number(d.levels[0] + d.levels[1]), "Nghiêm trọng / Cao",
                "Theo mức độ phân tích", RED);
        parent.addView(metrics);
        gap(parent, 12);

        LinearLayout trend = chartCard("Xu hướng lỗi", "Số lỗi theo từng mốc trong khoảng đã chọn.");
        trend.addView(new DashboardCharts.Trend(activity, d == null ? null : d.trend), lp(activity, -1, 230));
        gap(trend, 6);
        if (d != null && d.trend != null && !d.trend.isEmpty()) {
            DashboardData.Bucket peak = d.trend.get(0);
            for (DashboardData.Bucket b : d.trend) {
                if (b.count > peak.count) {
                    peak = b;
                }
            }
            trend.addView(pill(activity, "Đỉnh: " + peak.label + " · " + number(peak.count) + " lỗi", BRAND, SOFT));
            gap(trend, 8);
            trend.addView(muted(activity, "Chạm biểu đồ để xem số lỗi tại từng mốc."));
        }
        addCard(parent, trend);

        LinearLayout levels = chartCard("Cơ cấu mức độ", "Phân loại theo kết quả phân tích lỗi.");
        levels.addView(new DashboardCharts.Donut(activity, d == null ? null : d.levels, d == null ? 0 : d.total),
                lp(activity, -1, 205));
        String[] names = {"Nghiêm trọng", "Cao", "Trung bình", "Thấp", "Chưa phân loại"};
        for (int n = 0; n < names.length; n++) {
            final String selected = names[n];
            long count = d == null ? 0 : d.levels[n];
            legend(levels, names[n], d == null ? "—" : number(count), d == null ? "" : percent(count, d.total),
                    DashboardCharts.LEVEL_COLORS[n], d == null ? null : () -> open("Tất cả", selected));
        }
        addCard(parent, levels);

        LinearLayout status = chartCard("Tiến độ xử lý", "Theo trạng thái hiện tại của các lỗi trong bộ lọc.");
        status.addView(
                new DashboardCharts.Status(activity, d == null ? null : new long[]{d.fresh, d.processing, d.resolved},
                        d == null ? 0 : d.total), lp(activity, -1, 26));
        gap(status, 14);
        String[] states = {"Chưa xử lý", "Đang xử lý", "Đã xử lý"}, filters = {"Mới", "Đang xử lý", "Đã xử lý"};
        long[] counts = d == null ? new long[3] : new long[]{d.fresh, d.processing, d.resolved};
        int[] colors = {RED, AMBER, GREEN};
        for (int n = 0; n < states.length; n++) {
            final String selected = filters[n];
            legend(status, states[n], d == null ? "—" : number(counts[n]), d == null ? "" : percent(counts[n], d.total),
                    colors[n], d == null ? null : () -> open(selected, "Tất cả"));
        }
        addCard(parent, status);

        LinearLayout projects = chartCard("Phân bố theo dự án", "So sánh số lỗi giữa các dự án trong cùng bộ lọc.");
        java.util.List<DashboardData.Bucket> sorted = null;
        if (d != null && d.projects != null) {
            sorted = new java.util.ArrayList<>(d.projects);
            sorted.sort((a, b) -> Long.compare(b.count, a.count));
        }
        projects.addView(new DashboardCharts.Projects(activity, sorted),
                lp(activity, -1, sorted == null || sorted.isEmpty() ? 145 : sorted.size() * 43 + 10));
        addCard(parent, projects);
        parent.addView(muted(activity,
                "Thống kê theo bản ghi lỗi server nhận được, cùng dự án, môi trường và khoảng thời gian đã chọn. Lỗi chưa được phân loại hiển thị riêng."));
    }

    private LinearLayout chartCard(String title, String subtitle) {
        LinearLayout c = card(activity);
        c.addView(text(activity, title, 17, INK, true));
        gap(c, 5);
        c.addView(muted(activity, subtitle));
        gap(c, 13);
        return c;
    }

    private void statMetric(LinearLayout parent, String value, String title, String caption, int color) {
        LinearLayout c = card(activity);
        c.addView(text(activity, value, 27, color, true));
        gap(c, 5);
        c.addView(text(activity, title, 12, INK, true));
        gap(c, 5);
        c.addView(muted(activity, caption));
        half(parent, c);
    }

    private void legend(LinearLayout parent, String title, String value, String ratio, int color, Runnable action) {
        LinearLayout r = row(activity);
        r.setPadding(0, dp(activity, 10), 0, dp(activity, 10));
        android.view.View dot = new android.view.View(activity);
        round(dot, color, 3, false);
        r.addView(dot, lp(activity, 9, 9));
        TextView name = text(activity, title, 12, INK, false);
        name.setPadding(dp(activity, 10), 0, 0, 0);
        r.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(text(activity, value, 14, INK, true));
        TextView share = text(activity, ratio, 11, MUTED, false);
        share.setGravity(Gravity.END);
        r.addView(share, lp(activity, 62, -2));
        if (action != null) {
            feedback(r, android.graphics.Color.TRANSPARENT, 10);
            r.setOnClickListener(v -> action.run());
            r.setFocusable(true);
            r.setContentDescription(title + ", " + value + " lỗi, " + ratio + ", xem danh sách");
        }
        parent.addView(r);
    }

    private String percent(long value, long total) {
        return total == 0 ? "0%" : String.format(Locale.forLanguageTag("vi-VN"), "%.1f%%", 100.0 * value / total);
    }

    private void changed() {
        generation++;
        loading = false;
        attemptedKey = "";
        data = null;
        error = "";
        handler.removeCallbacks(refresh);
        redraw.run();
    }

    private void open(String status, String severity) {
        actions.list(project, environment, from, to, status, severity);
    }

    private void load(boolean force) {
        if (closed || !configured() || loading) {
            return;
        }
        String requestKey = key();
        if (!force && requestKey.equals(attemptedKey)) {
            return;
        }
        if (!requestKey.equals(attemptedKey)) {
            data = null;
        }
        attemptedKey = requestKey;
        loading = true;
        error = "";
        final int request = ++generation;
        final String p = project, e = environment;
        final long start, end;
        try {
            long[] range = requestRange();
            start = range[0];
            end = range[1];
        } catch (Exception invalid) {
            loading = false;
            error = activity.getString(R.string.dashboard_invalid_range);
            return;
        }
        final ServerClient api;
        try {
            api = new ServerClient(activity);
        } catch (Exception ex) {
            loading = false;
            error = "Cấu hình server chưa hợp lệ.";
            return;
        }
        new Thread(() -> {
            DashboardData result = null;
            String failure = "";
            boolean denied = false, connected = false;
            try {
                result = api.dashboard(p, e, start, end);
                connected = true;
            } catch (Exception ex) {
                connected = ex instanceof ServerClient.ApiException;
                denied = ex instanceof ServerClient.ApiException && (((ServerClient.ApiException) ex).status == 401 ||
                        ((ServerClient.ApiException) ex).status == 403);
                failure = ex instanceof ServerClient.ApiException ? ex.getMessage() : "Không tải được dashboard. Kiểm tra kết nối hoặc cấu trúc dữ liệu API.";
            }
            final DashboardData response = result;
            final String message = failure;
            final boolean clear = denied;
            final boolean reached = connected;
            activity.runOnUiThread(() -> {
                if (closed || activity.isDestroyed() || request != generation) {
                    return;
                }
                loading = false;
                if (!api.isCurrent(activity) || !key().equals(requestKey)) {
                    attemptedKey = "";
                    data = null;
                    redraw.run();
                    return;
                }
                backendConnected = reached;
                error = message;
                if (clear) {
                    data = null;
                }
                if (response != null) {
                    data = response;
                    from = start;
                    to = end;
                    receivedAt = System.currentTimeMillis();
                }
                redraw.run();
                handler.removeCallbacks(refresh);
                if (visible) {
                    handler.postDelayed(refresh, 60000);
                }
            });
        }, "loglens-dashboard").start();
        if (force) {
            redraw.run();
        }
    }

    private void chart(LinearLayout parent, String title, List<DashboardData.Bucket> values) {
        LinearLayout c = card(activity);
        c.addView(text(activity, title, 17, INK, true));
        gap(c, 13);
        if (values == null) {
            c.addView(muted(activity, "Server chưa cung cấp dữ liệu biểu đồ."));
        } else if (values.isEmpty()) {
            c.addView(muted(activity, "Không có dữ liệu trong khoảng đã chọn."));
        } else {
            long max = 1;
            for (DashboardData.Bucket b : values) {
                max = Math.max(max, b.count);
            }
            for (DashboardData.Bucket b : values) {
                distribution(c, b.label, b.count, max, BRAND);
            }
        }
        addCard(parent, c);
    }

    private View refreshIcon() {
        FrameLayout control = new FrameLayout(activity);
        feedback(control, SOFT, 14);
        control.setFocusable(true);
        control.setContentDescription(
                activity.getString(loading ? R.string.dashboard_loading : R.string.dashboard_refresh));
        if (loading) {
            ProgressBar progress = new ProgressBar(activity);
            progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(BRAND));
            control.addView(progress, new FrameLayout.LayoutParams(dp(activity, 21), dp(activity, 21), Gravity.CENTER));
        } else {
            ImageView image = new ImageView(activity);
            image.setImageResource(R.drawable.ic_refresh);
            image.setColorFilter(BRAND);
            control.addView(image, new FrameLayout.LayoutParams(dp(activity, 23), dp(activity, 23), Gravity.CENTER));
        }
        control.setOnClickListener(v -> load(true));
        control.setEnabled(!loading);
        return control;
    }

    private void filterBar(LinearLayout parent) {
        LinearLayout row = row(activity);
        LinearLayout filter = row(activity);
        filter.setGravity(Gravity.CENTER);
        filter.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        filter.setMinimumHeight(dp(activity, 44));
        feedback(filter, SOFT, 12);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_filter);
        icon.setColorFilter(BRAND);
        filter.addView(icon, lp(activity, 19, 19));
        TextView caption = text(activity, activity.getString(R.string.dashboard_filter), 12, BRAND, true);
        caption.setPadding(dp(activity, 7), 0, 0, 0);
        filter.addView(caption);
        int active = (project.equals("Tất cả") ? 0 : 1) + (environment.equals("Tất cả") ? 0 : 1) +
                (timeMode.equals("ROLLING") && window == DAY ? 0 : 1);
        if (active > 0) {
            TextView count = text(activity, String.valueOf(active), 10, WHITE, true);
            count.setGravity(Gravity.CENTER);
            round(count, BRAND, 9, false);
            LinearLayout.LayoutParams badge = lp(activity, 18, 18);
            badge.leftMargin = dp(activity, 7);
            filter.addView(count, badge);
        }
        filter.setFocusable(true);
        filter.setContentDescription(activity.getString(R.string.dashboard_advanced));
        filter.setOnClickListener(v -> advancedFilters());
        row.addView(filter);
        String summary = periodLabel(timeMode, window, customFrom, customTo);
        if (!project.equals("Tất cả")) {
            summary = project + " · " + summary;
        }
        if (!environment.equals("Tất cả")) {
            summary = environment + " · " + summary;
        }
        TextView scope = text(activity, summary, 11, MUTED, false);
        scope.setPadding(dp(activity, 12), 0, 0, 0);
        scope.setMaxLines(2);
        scope.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(scope, new LinearLayout.LayoutParams(0, -2, 1));
        parent.addView(row);
        gap(parent, 13);
    }

    private void connection(LinearLayout parent) {
        if (!configured() || !error.isEmpty()) {
            LinearLayout notice = card(activity);
            notice.addView(text(activity,
                    activity.getString(!configured() ? R.string.dashboard_connect : R.string.dashboard_failed), 15,
                    !configured() ? INK : RED, true));
            gap(notice, 7);
            notice.addView(
                    muted(activity, !configured() ? activity.getString(R.string.dashboard_connect_hint) : error));
            gap(notice, 10);
            if (data != null) {
                notice.addView(muted(activity, activity.getString(R.string.dashboard_cached)));
                gap(notice, 9);
            }
            if (configured()) {
                notice.addView(button(activity, "Thử lại", true, () -> load(true)));
            } else {
                notice.addView(muted(activity, activity.getString(R.string.settings_connection_location)));
            }
            addCard(parent, notice);
            return;
        }
        LinearLayout line = row(activity);
        line.addView(text(activity, "●", 9, loading ? MUTED : GREEN, true));
        TextView status = text(activity, loading ? activity.getString(R.string.dashboard_loading) :
                data != null ? activity.getString(R.string.dashboard_updated, date(receivedAt)) : activity.getString(
                        R.string.dashboard_waiting), 10, MUTED, false);
        status.setPadding(dp(activity, 6), 0, 0, 0);
        line.addView(status);
        parent.addView(line);
        gap(parent, 13);
    }

    private long[] requestRange() {
        long end = System.currentTimeMillis(), start = end - window;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        if (timeMode.equals("MONTH")) {
            start = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli();
        } else if (timeMode.equals("YEAR")) {
            start = today.withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli();
        } else if (timeMode.equals("CUSTOM")) {
            start = LocalDate.parse(customFrom).atStartOfDay(zone).toInstant().toEpochMilli();
            end = LocalDate.parse(customTo).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;
        }
        if (start < 0 || end < start || end - start > 366 * DAY) {
            throw new IllegalArgumentException("Invalid dashboard period");
        }
        return new long[]{start, end};
    }

    private String periodLabel(String mode, long duration, String first, String last) {
        if (mode.equals("MONTH")) {
            return activity.getString(R.string.dashboard_this_month);
        }
        if (mode.equals("YEAR")) {
            return activity.getString(R.string.dashboard_this_year);
        }
        if (mode.equals("CUSTOM")) {
            java.time.format.DateTimeFormatter display = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");
            return LocalDate.parse(first).format(display) + " – " + LocalDate.parse(last).format(display);
        }
        return activity.getString(duration == 7 * DAY ? R.string.dashboard_7days :
                duration == 30 * DAY ? R.string.dashboard_30days : R.string.dashboard_24hours);
    }

    private TextView filterField(LinearLayout form, int title, String selected, String[] values,
            java.util.function.Consumer<String> pick) {
        form.addView(label(activity, activity.getString(title)));
        gap(form, 6);
        TextView field = button(activity, UiText.text(activity, selected) + "  ▾", false, () -> {
        });
        field.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        field.setOnClickListener(view -> {
            int current = 0;
            for (int i = 0; i < values.length; i++) {
                if ((UiText.text(activity, values[i]) + "  ▾").contentEquals(field.getText())) {
                    current = i;
                }
            }
            new UiDialog(activity).setTitle(title).setSingleChoiceItems(values, current, (dialog, index) -> {
                field.setText(UiText.text(activity, values[index]) + "  ▾");
                pick.accept(values[index]);
                dialog.dismiss();
            }).setNegativeButton("Hủy", null).show();
        });
        form.addView(field, lp(activity, -1, -2));
        gap(form, 15);
        return field;
    }

    private void advancedFilters() {
        final String[] nextProject = {project}, nextEnvironment = {environment}, nextMode = {timeMode}, nextFrom = {customFrom}, nextTo = {customTo};
        final long[] nextWindow = {window};
        LinearLayout form = column(activity);
        pad(form, 20);
        form.addView(muted(activity, activity.getString(R.string.dashboard_filter_hint)));
        gap(form, 18);
        java.util.LinkedHashSet<String> projects = new java.util.LinkedHashSet<>();
        projects.add("Tất cả");
        java.util.Collections.addAll(projects, ProjectCatalog.PROJECTS);
        projects.add(project);
        if (data != null && data.projects != null) {
            for (DashboardData.Bucket row : data.projects) {
                if (row.label.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}")) {
                    projects.add(row.label);
                }
            }
        }
        filterField(form, R.string.dashboard_project, project, projects.toArray(new String[0]),
                value -> nextProject[0] = value);
        filterField(form, R.string.dashboard_environment, environment,
                new String[]{"Tất cả", "TEST", "STAGING", "PRODUCTION"}, value -> nextEnvironment[0] = value);
        form.addView(label(activity, activity.getString(R.string.dashboard_period)));
        gap(form, 6);
        TextView period = button(activity, periodLabel(timeMode, window, customFrom, customTo) + "  ▾", false, () -> {
        });
        period.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        form.addView(period, lp(activity, -1, -2));
        gap(form, 10);
        period.setOnClickListener(view -> {
            String[] options = {activity.getString(R.string.dashboard_24hours), activity.getString(
                    R.string.dashboard_7days), activity.getString(R.string.dashboard_30days), activity.getString(
                    R.string.dashboard_this_month), activity.getString(
                    R.string.dashboard_this_year), activity.getString(R.string.dashboard_custom)};
            new UiDialog(activity).setTitle(R.string.dashboard_period).setItems(options, (dialog, index) -> {
                if (index == 5) {
                    pickDates(nextFrom[0], nextTo[0], range -> {
                        nextMode[0] = "CUSTOM";
                        nextFrom[0] = range[0];
                        nextTo[0] = range[1];
                        period.setText(periodLabel(nextMode[0], nextWindow[0], nextFrom[0], nextTo[0]) + "  ▾");
                    });
                    return;
                }
                nextMode[0] = index == 3 ? "MONTH" : index == 4 ? "YEAR" : "ROLLING";
                if (index < 3) {
                    nextWindow[0] = new long[]{DAY, 7 * DAY, 30 * DAY}[index];
                }
                period.setText(periodLabel(nextMode[0], nextWindow[0], nextFrom[0], nextTo[0]) + "  ▾");
            }).setNegativeButton("Hủy", null).show();
        });
        form.addView(muted(activity, activity.getString(R.string.dashboard_date_hint)));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog dialog = new UiDialog(activity).setTitle(R.string.dashboard_advanced).setView(scroll)
                .setNegativeButton("Hủy", null).setNeutralButton(R.string.dashboard_reset, (value, which) -> {
                    project = environment = "Tất cả";
                    timeMode = "ROLLING";
                    window = DAY;
                    customFrom = customTo = "";
                    changed();
                }).setPositiveButton("Áp dụng", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (nextMode[0].equals("CUSTOM")) {
                try {
                    ZoneId zone = ZoneId.systemDefault();
                    long start = LocalDate.parse(nextFrom[0]).atStartOfDay(zone).toInstant().toEpochMilli(), end =
                            LocalDate.parse(nextTo[0]).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;
                    if (start < 0 || end < start || end - start > 366 * DAY) {
                        throw new IllegalArgumentException();
                    }
                } catch (Exception invalid) {
                    UiToast.makeText(activity, R.string.dashboard_invalid_range, Toast.LENGTH_LONG).show();
                    return;
                }
            }
            boolean different = !project.equals(nextProject[0]) || !environment.equals(nextEnvironment[0]) ||
                    !timeMode.equals(nextMode[0]) || window != nextWindow[0] || !customFrom.equals(nextFrom[0]) ||
                    !customTo.equals(nextTo[0]);
            project = nextProject[0];
            environment = nextEnvironment[0];
            timeMode = nextMode[0];
            window = nextWindow[0];
            customFrom = nextFrom[0];
            customTo = nextTo[0];
            dialog.dismiss();
            if (different) {
                changed();
            }
        });
    }

    private void pickDates(String first, String last, java.util.function.Consumer<String[]> selected) {
        LocalDate initial = first.isEmpty() ? LocalDate.now().minusDays(6) : LocalDate.parse(first);
        DatePickerDialog start = new DatePickerDialog(activity, (view, year, month, day) -> {
            LocalDate from = LocalDate.of(year, month + 1,
                    day), until = last.isEmpty() ? LocalDate.now() : LocalDate.parse(last);
            if (until.isBefore(from) || until.isAfter(from.plusDays(365))) {
                until = from;
            }
            DatePickerDialog end = new DatePickerDialog(activity, (picker, y, m, d) -> selected.accept(
                    new String[]{from.toString(), LocalDate.of(y, m + 1, d).toString()}), until.getYear(),
                    until.getMonthValue() - 1, until.getDayOfMonth());
            end.setTitle(activity.getString(R.string.dashboard_date_to));
            end.getDatePicker().setMinDate(from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
            end.getDatePicker()
                    .setMaxDate(from.plusDays(365).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
            end.show();
        }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
        start.setTitle(activity.getString(R.string.dashboard_date_from));
        start.show();
    }

    private void distribution(LinearLayout parent, String name, long count, long max, int color) {
        LinearLayout item = column(activity);
        LinearLayout r = row(activity);
        r.addView(text(activity, name, 12, INK, false), new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(text(activity, number(count), 14, color, true));
        item.addView(r);
        gap(item, 6);
        android.widget.ProgressBar bar = new android.widget.ProgressBar(activity, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgress(max == 0 ? 0 : (int) (1000.0 * count / max));
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
        item.addView(bar, lp(activity, -1, 5));
        gap(item, 13);
        parent.addView(item);
    }

    private void metric(LinearLayout row, long count, String name, int color, Runnable action) {
        LinearLayout c = card(activity);
        c.addView(text(activity, number(count), 27, color, true));
        gap(c, 4);
        c.addView(text(activity, name, 12, INK, true));
        gap(c, 4);
        c.addView(muted(activity, "Xem danh sách →"));
        c.setOnClickListener(v -> action.run());
        half(row, c);
    }

    private void half(LinearLayout row, LinearLayout child) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) {
            p.leftMargin = dp(activity, 10);
        }
        row.addView(child, p);
    }

    private void select(LinearLayout row, String label, String selected, String[] values,
            java.util.function.Consumer<String> pick) {
        TextView b = button(activity, label + ": " + selected + " ▾", false,
                () -> new UiDialog(activity).setTitle(label).setItems(values, (d, n) -> pick.accept(values[n])).show());
        b.setTextSize(11);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) {
            p.leftMargin = dp(activity, 6);
        }
        row.addView(b, p);
    }

    private String levelName(String value) {
        switch (value) {
            case "CRITICAL":
                return "Nghiêm trọng";
            case "HIGH":
                return "Cao";
            case "MEDIUM":
                return "Trung bình";
            case "LOW":
                return "Thấp";
            default:
                return "Chưa phân loại";
        }
    }

    private String date(long at) {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date(at));
    }

    private String number(long value) {
        return java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value);
    }
}
