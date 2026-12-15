package vn.loglens.app.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import java.util.*;
import java.util.concurrent.*;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.*;

/**
 * Yearly, exception-based analytics from /statistics; distinct from the operational dashboard.
 */
final class StatisticsPanel {
    interface Actions {
        void detail(String id);

        void list(String project, String environment, long from, long toExclusive, String exceptionType);
    }

    private final Activity activity;
    private final Actions actions;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private LinearLayout target;
    private ServerClient api;
    private StatisticsData data;
    private long receivedAt;
    private int year = Calendar.getInstance().get(Calendar.YEAR);
    private int generation;
    private int projectLimit = 12;
    private String project = "T\u1ea5t c\u1ea3";
    private String environment = "T\u1ea5t c\u1ea3";
    private String exceptionType = "";
    private String order = "DESC";
    private String error = "";
    private boolean loading;
    private boolean attempted;
    private boolean visible;
    private boolean closed;
    private boolean expandedTypes;
    private Future<?> task;
    private final Runnable refresh = () -> {
        if (visible && !closed && !loading) {
            load();
        }
    };

    StatisticsPanel(Activity activity, Actions actions) {
        this.activity = activity;
        this.actions = actions;
    }

    void restore(Bundle state) {
        if (state == null) {
            return;
        }
        year = state.getInt("statisticsYear", year);
        project = state.getString("statisticsProject", "Tất cả");
        environment = state.getString("statisticsEnvironment", "Tất cả");
        exceptionType = state.getString("statisticsType", "");
        order = state.getString("statisticsOrder", "DESC");
    }

    void save(Bundle state) {
        state.putInt("statisticsYear", year);
        state.putString("statisticsProject", project);
        state.putString("statisticsEnvironment", environment);
        state.putString("statisticsType", exceptionType);
        state.putString("statisticsOrder", order);
    }

    private void cancel() {
        generation++;
        if (task != null) {
            task.cancel(true);
        }
        task = null;
        handler.removeCallbacks(refresh);
    }

    void pause() {
        visible = false;
        target = null;
        handler.removeCallbacks(refresh);
        if (loading) {
            cancel();
            loading = false;
            attempted = false;
        }
    }

    void invalidate() {
        attempted = false;
    }

    void close() {
        closed = true;
        pause();
        cancel();
        executor.shutdownNow();
    }

    void render(LinearLayout parent) {
        if (closed) {
            return;
        }
        target = parent;
        visible = true;
        if (api == null || !api.isCurrent(activity)) {
            cancel();
            api = new ServerClient(activity);
            data = null;
            error = "";
            loading = attempted = false;
        }
        draw();
        if (!attempted && ServerConfig.configured(activity)) {
            load();
        } else if (data != null && !loading) {
            handler.removeCallbacks(refresh);
            handler.postDelayed(refresh, Math.max(0, 60000 - (System.currentTimeMillis() - receivedAt)));
        }
    }

    private void changed() {
        cancel();
        data = null;
        error = "";
        loading = attempted = false;
        expandedTypes = false;
        projectLimit = 12;
        draw();
        load();
    }

    private void load() {
        if (closed || !visible || target == null || !ServerConfig.configured(activity)) {
            return;
        }
        cancel();
        final int ticket = generation;
        final ServerClient client = api;
        final int selectedYear = year;
        final String selectedProject = project, selectedEnvironment = environment, selectedType = exceptionType, selectedOrder = order;
        attempted = loading = true;
        error = "";
        draw();
        task = executor.submit(() -> {
            try {
                StatisticsData result = client.statistics(selectedYear, selectedProject, selectedEnvironment,
                        selectedType, selectedOrder);
                handler.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    data = result;
                    receivedAt = System.currentTimeMillis();
                    loading = false;
                    draw();
                    handler.postDelayed(refresh, 60000);
                });
            } catch (Exception failure) {
                handler.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    loading = false;
                    error = failure instanceof ServerClient.ApiException ? failure.getMessage() : "Chưa tải được thống kê. Kiểm tra kết nối hoặc dữ liệu trả về từ server.";
                    draw();
                });
            }
        });
    }

    private boolean current(int ticket, ServerClient client) {
        return !closed && !activity.isDestroyed() && ticket == generation && client.isCurrent(activity);
    }

    private void filters() {
        LinkedHashSet<String> projects = new LinkedHashSet<>();
        projects.addAll(Arrays.asList(ProjectCatalog.PROJECTS));
        if (!project.equals("Tất cả")) {
            projects.add(project);
        }
        if (data != null) {
            for (StatisticsData.Project item : data.projects) {
                if (!item.other && !item.project.startsWith("Dự án #")) {
                    projects.add(item.project);
                }
            }
        }
        new StatisticsFiltersDialog(activity, year, project, environment, order, exceptionType, projects,
                (selectedYear, selectedProject, selectedEnvironment, selectedOrder, selectedType) -> {
                    if (year == selectedYear && project.equals(selectedProject) &&
                            environment.equals(selectedEnvironment) && order.equals(selectedOrder) &&
                            exceptionType.equals(selectedType)) {
                        return;
                    }
                    year = selectedYear;
                    project = selectedProject;
                    environment = selectedEnvironment;
                    order = selectedOrder;
                    exceptionType = selectedType;
                    changed();
                }).show();
    }

    private View refreshIcon() {
        FrameLayout control = new FrameLayout(activity);
        feedback(control, SOFT, 14);
        control.setFocusable(true);
        control.setContentDescription(
                activity.getString(loading ? R.string.statistics_loading : R.string.statistics_refresh));
        if (loading) {
            ProgressBar progress = new ProgressBar(activity);
            progress.setIndeterminateTintList(ColorStateList.valueOf(BRAND));
            control.addView(progress, new FrameLayout.LayoutParams(dp(activity, 21), dp(activity, 21), Gravity.CENTER));
        } else {
            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.ic_refresh);
            icon.setColorFilter(BRAND);
            control.addView(icon, new FrameLayout.LayoutParams(dp(activity, 23), dp(activity, 23), Gravity.CENTER));
        }
        control.setEnabled(!loading);
        control.setOnClickListener(v -> load());
        return control;
    }

    private void filterBar() {
        LinearLayout line = row(activity), control = row(activity);
        control.setGravity(Gravity.CENTER);
        control.setMinimumHeight(dp(activity, 46));
        control.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        feedback(control, SOFT, 12);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_filter);
        icon.setColorFilter(BRAND);
        control.addView(icon, lp(activity, 19, 19));
        TextView caption = text(activity, activity.getString(R.string.dashboard_filter), 12, BRAND, true);
        caption.setPadding(dp(activity, 7), 0, 0, 0);
        control.addView(caption);
        int active = (year == Calendar.getInstance().get(Calendar.YEAR) ? 0 : 1) + (project.equals("Tất cả") ? 0 : 1) +
                (environment.equals("Tất cả") ? 0 : 1) + (order.equals("DESC") ? 0 : 1) +
                (exceptionType.isEmpty() ? 0 : 1);
        if (active > 0) {
            TextView count = text(activity, String.valueOf(active), 10, WHITE, true);
            count.setGravity(Gravity.CENTER);
            round(count, BRAND, 9, false);
            LinearLayout.LayoutParams badge = lp(activity, 18, 18);
            badge.leftMargin = dp(activity, 7);
            control.addView(count, badge);
        }
        control.setFocusable(true);
        control.setContentDescription(activity.getString(R.string.statistics_filter_title));
        control.setOnClickListener(v -> filters());
        line.addView(control);
        List<String> parts = new ArrayList<>();
        parts.add(activity.getString(R.string.statistics_year_value, year));
        parts.add(project.equals("Tất cả") ? activity.getString(R.string.statistics_all_projects) : project);
        if (!environment.equals("Tất cả")) {
            parts.add(environment);
        }
        if (order.equals("ASC")) {
            parts.add(activity.getString(R.string.statistics_order_asc));
        }
        if (!exceptionType.isEmpty()) {
            parts.add(shortType(exceptionType));
        }
        String summary = String.join(" · ", parts);
        TextView scope = text(activity, summary, 11, MUTED, false);
        scope.setMaxLines(2);
        scope.setEllipsize(android.text.TextUtils.TruncateAt.END);
        scope.setPadding(dp(activity, 12), 0, 0, 0);
        scope.setTooltipText(summary);
        line.addView(scope, new LinearLayout.LayoutParams(0, -2, 1));
        target.addView(line);
        gap(target, 14);
    }

    private void draw() {
        if (target == null || closed) {
            return;
        }
        target.removeAllViews();
        LinearLayout heading = row(activity), titles = column(activity);
        titles.addView(text(activity, activity.getString(R.string.statistics_title), 24, INK, true));
        gap(titles, 5);
        titles.addView(text(activity, activity.getString(R.string.statistics_subtitle), 12, MUTED, false));
        heading.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(refreshIcon(), lp(activity, 48, 48));
        target.addView(heading);
        gap(target, 16);
        filterBar();
        if (!ServerConfig.configured(activity)) {
            target.addView(muted(activity, "Kết nối server để tải thống kê."));
            gap(target, 10);
            target.addView(muted(activity, activity.getString(vn.loglens.app.R.string.settings_connection_location)));
            return;
        }
        if (!error.isEmpty()) {
            LinearLayout warning = card(activity);
            warning.addView(text(activity, error, 13, RED, true));
            gap(warning, 8);
            warning.addView(muted(activity, data ==
                    null ? "Chưa có số liệu. Thử lại sau khi kiểm tra kết nối/đăng nhập." : "Đang hiển thị lần tải thành công trước; số liệu có thể đã thay đổi."));
            gap(warning, 10);
            warning.addView(button(activity, "Thử lại", true, this::load));
            addCard(target, warning);
        }
        summary();
        monthly();
        types();
        projects();
        frequent();
        if (data != null) {
            target.addView(muted(activity,
                    "Cập nhật: " + date(data.generatedAt) + " · " + data.timeZone + " · Tự cập nhật mỗi phút"));
            gap(target, 8);
            target.addView(button(activity, "Xem danh sách lỗi trong bộ lọc →", false,
                    () -> actions.list(project, environment, data.from, data.toExclusive, exceptionType)));
        }
    }

    private void summary() {
        LinearLayout hero = card(activity);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF202947, 0xFF4940A5});
        bg.setCornerRadius(dp(activity, 18));
        hero.setBackground(bg);
        hero.addView(text(activity, "TỔNG LƯỢT LỖI · " + year, 11, 0xFFCCD4EE, true));
        gap(hero, 8);
        hero.addView(text(activity, data == null ? "—" : number(data.total), 39, WHITE, true));
        gap(hero, 6);
        hero.addView(text(activity, "Dữ liệu tiếp nhận trong năm theo bộ lọc đã chọn.", 11, 0xFFCCD4EE, false));
        addCard(target, hero);
        LinearLayout metrics = row(activity);
        metric(metrics, data == null ? "—" : number(data.errorTypeCount), "Loại exception", BRAND);
        metric(metrics, data == null ? "—" : number(data.affectedProjects), "Dự án phát sinh lỗi", AMBER);
        target.addView(metrics);
        gap(target, 12);
    }

    private void monthly() {
        LinearLayout chart = chart("Lỗi theo tháng",
                "12 tháng của năm " + year + ". Chạm biểu đồ để xem số lỗi tại từng tháng.");
        chart.addView(new DashboardCharts.Trend(activity, data == null ? null : data.monthly), lp(activity, -1, 230));
        if (data != null) {
            DashboardData.Bucket peak = data.monthly.get(0);
            for (DashboardData.Bucket month : data.monthly) {
                if (month.count > peak.count) {
                    peak = month;
                }
            }
            gap(chart, 8);
            chart.addView(pill(activity, data.total == 0 ? "Chưa có lỗi trong năm đã chọn" :
                    "Tháng nhiều lỗi nhất: " + peak.label + " · " + number(peak.count), BRAND, SOFT));
            gap(chart, 12);
            for (int start = 0; start < 12; start += 3) {
                LinearLayout line = row(activity);
                for (int n = start; n < start + 3; n++) {
                    DashboardData.Bucket month = data.monthly.get(n);
                    LinearLayout cell = column(activity);
                    cell.addView(text(activity, "T" + String.format(Locale.ROOT, "%02d", n + 1), 10, MUTED, false));
                    gap(cell, 3);
                    cell.addView(text(activity, number(month.count), 15, INK, true));
                    half(line, cell, 8);
                }
                chart.addView(line);
                gap(chart, 12);
            }
        }
        addCard(target, chart);
    }

    private void types() {
        LinearLayout chart = chart("Cơ cấu loại lỗi",
                "Phân loại theo exception gốc. Chạm một loại để lọc toàn bộ thống kê.");
        chart.addView(
                new StatisticsCharts.Types(activity, data == null ? null : data.types, data == null ? 0 : data.total),
                lp(activity, -1, 215));
        if (data != null) {
            if (data.types.isEmpty()) {
                chart.addView(muted(activity, "Chưa có loại lỗi trong bộ lọc này."));
            }
            int size = expandedTypes ? data.types.size() : Math.min(6, data.types.size());
            for (int n = 0; n < size; n++) {
                final StatisticsData.Type type = data.types.get(n);
                LinearLayout line = row(activity);
                line.setPadding(0, dp(activity, 9), 0, dp(activity, 9));
                line.addView(text(activity, "●", 12, StatisticsCharts.COLORS[n % StatisticsCharts.COLORS.length], true),
                        lp(activity, 22, -2));
                LinearLayout label = column(activity);
                label.addView(text(activity, shortType(type.exceptionType), 12, INK, true));
                gap(label, 3);
                label.addView(text(activity, type.exceptionType, 10, MUTED, false));
                line.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                line.addView(text(activity, number(type.count) + " · " + percentage(type.count, data.total), 12, BRAND,
                        true));
                if (!type.other) {
                    line.setOnClickListener(v -> {
                        exceptionType = type.exceptionType;
                        changed();
                    });
                    line.setFocusable(true);
                }
                chart.addView(line);
            }
            if (data.types.size() > 6) {
                chart.addView(
                        button(activity, expandedTypes ? "Thu gọn chú giải" : "Xem tất cả loại lỗi", false, () -> {
                            expandedTypes = !expandedTypes;
                            draw();
                        }));
            }
        }
        addCard(target, chart);
    }

    private void projects() {
        LinearLayout chart = chart("Xếp hạng dự án",
                (order.equals("DESC") ? "Dự án nhiều lỗi trước" : "Dự án ít lỗi trước") +
                        " · Chạm dự án để xem danh sách lỗi. Dự án chưa có lỗi vẫn hiển thị 0.");
        if (data == null) {
            chart.addView(muted(activity, loading ? "Đang tải xếp hạng…" : "Chưa có số liệu xếp hạng."));
        } else {
            long max = 1;
            for (StatisticsData.Project project : data.projects) {
                max = Math.max(max, project.count);
            }
            if (data.projects.isEmpty()) {
                chart.addView(muted(activity, "Chưa có dự án phù hợp."));
            }
            int size = Math.min(projectLimit, data.projects.size());
            for (int n = 0; n < size; n++) {
                StatisticsData.Project row = data.projects.get(n);
                LinearLayout bar = column(activity), caption = row(activity);
                bar.setPadding(0, dp(activity, 8), 0, dp(activity, 8));
                caption.addView(text(activity, (n + 1) + ". " + row.project, 12, INK, true),
                        new LinearLayout.LayoutParams(0, -2, 1));
                caption.addView(text(activity, number(row.count) + " lỗi", 13, row.count == 0 ? GREEN : BRAND, true));
                bar.addView(caption);
                gap(bar, 7);
                ProgressBar progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
                progress.setMax(1000);
                progress.setProgress((int) (1000.0 * row.count / max));
                progress.setProgressTintList(ColorStateList.valueOf(row.count == 0 ? GREEN : BRAND));
                bar.addView(progress, lp(activity, -1, 6));
                if (!row.other && !row.project.startsWith("Dự án #")) {
                    bar.setOnClickListener(
                            v -> actions.list(row.project, environment, data.from, data.toExclusive, exceptionType));
                    bar.setFocusable(true);
                }
                chart.addView(bar);
            }
            if (size < data.projects.size()) {
                chart.addView(button(activity, "Xem thêm dự án", false, () -> {
                    projectLimit = 51;
                    draw();
                }));
            }
        }
        addCard(target, chart);
    }

    private void frequent() {
        LinearLayout heading = column(activity);
        heading.addView(text(activity, "Lỗi xuất hiện thường xuyên", 19, INK, true));
        gap(heading, 6);
        heading.addView(muted(activity, "Top 10 nhóm lặp: cùng dự án, môi trường, exception và vị trí code."));
        target.addView(heading);
        gap(target, 12);
        if (data == null || data.frequent.isEmpty()) {
            LinearLayout empty = card(activity);
            empty.addView(muted(activity, data ==
                    null ? "Chưa có số liệu lỗi lặp." : "Chưa có nhóm lỗi xuất hiện từ 2 lần trong bộ lọc này."));
            addCard(target, empty);
            return;
        }
        int rank = 0;
        for (StatisticsData.Frequent error : data.frequent) {
            LinearLayout item = card(activity);
            item.addView(pill(activity,
                    "#" + (++rank) + " · " + number(error.count) + " lần · " + percentage(error.count, data.total),
                    AMBER, 0xFFFFF5E7));
            gap(item, 10);
            item.addView(text(activity, shortType(error.exceptionType), 17, INK, true));
            gap(item, 6);
            item.addView(text(activity, error.project + " · " + error.environment, 12, BRAND, true));
            gap(item, 6);
            item.addView(muted(activity, error.location.isEmpty() ? "Chưa xác định vị trí code" : error.location));
            gap(item, 6);
            item.addView(muted(activity, "Phát sinh gần nhất: " + date(error.lastOccurredAt)));
            gap(item, 10);
            item.addView(button(activity, "Chi tiết lỗi đại diện & AI →", true, () -> actions.detail(error.id)));
            item.setOnClickListener(v -> actions.detail(error.id));
            item.setFocusable(true);
            addCard(target, item);
        }
    }

    private LinearLayout chart(String title, String subtitle) {
        LinearLayout chart = card(activity);
        chart.addView(text(activity, title, 17, INK, true));
        gap(chart, 6);
        chart.addView(muted(activity, subtitle));
        gap(chart, 12);
        return chart;
    }

    private void metric(LinearLayout parent, String value, String title, int color) {
        LinearLayout metric = card(activity);
        metric.addView(text(activity, value, 27, color, true));
        gap(metric, 5);
        metric.addView(text(activity, title, 11, INK, true));
        half(parent, metric, 10);
    }

    private void half(LinearLayout row, android.view.View view, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) {
            params.leftMargin = dp(activity, margin);
        }
        row.addView(view, params);
    }

    private String shortType(String value) {
        if (value.equals("UNKNOWN")) {
            return "Chưa xác định";
        }
        int dot = value.lastIndexOf('.');
        return dot < 0 ? value : value.substring(dot + 1);
    }

    private String date(long epoch) {
        return new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(
                new java.util.Date(epoch));
    }

    private String number(long value) {
        return java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value);
    }

    private String percentage(long count, long total) {
        return total == 0 ? "0%" : String.format(Locale.forLanguageTag("vi-VN"), "%.1f%%", 100.0 * count / total);
    }
}
