package vn.loglens.app.ui;

import android.app.*;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.*;
import vn.loglens.app.monitor.DeveloperTopData.Entry;

/**
 * Live author leaderboard, separate from project and exception-type statistics.
 */
final class DeveloperTopPanel {
    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Map<String, Bitmap> photos = new HashMap<>();
    private LinearLayout target;
    private ServerClient api;
    private DeveloperTopData data;
    private Future<?> task;
    private int year = LocalDate.now().getYear();
    private int month = LocalDate.now().getMonthValue();
    private int mode;
    private int generation;
    private String fromDate = "";
    private String toDate = "";
    private String metric = "INCIDENTS";
    private String project = "T\u1ea5t c\u1ea3";
    private String environment = "T\u1ea5t c\u1ea3";
    private String error = "";
    private boolean visible;
    private boolean closed;
    private boolean loading;
    private boolean attempted;
    private long receivedAt;

    DeveloperTopPanel(Activity activity) {
        this.activity = activity;
    }

    void restore(Bundle state) {
        if (state == null) {
            return;
        }
        year = state.getInt("topYear", year);
        month = state.getInt("topMonth", month);
        mode = state.getInt("topMode");
        fromDate = state.getString("topFrom", "");
        toDate = state.getString("topTo", "");
        metric = state.getString("topMetric", "INCIDENTS");
        project = state.getString("topProject", "Tất cả");
        environment = state.getString("topEnvironment", "Tất cả");
    }

    void save(Bundle state) {
        state.putInt("topYear", year);
        state.putInt("topMonth", month);
        state.putInt("topMode", mode);
        state.putString("topFrom", fromDate);
        state.putString("topTo", toDate);
        state.putString("topMetric", metric);
        state.putString("topProject", project);
        state.putString("topEnvironment", environment);
    }

    private void cancel() {
        generation++;
        if (task != null) {
            task.cancel(true);
        }
        task = null;
    }

    void pause() {
        visible = false;
        target = null;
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
        photos.clear();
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
            photos.clear();
            error = "";
            loading = attempted = false;
        }
        draw();
        if (!loading && ServerConfig.configured(activity) &&
                (!attempted || (data != null && System.currentTimeMillis() - receivedAt >= 60000))) {
            load();
        }
    }

    private void changed() {
        cancel();
        data = null;
        photos.clear();
        error = "";
        loading = attempted = false;
        draw();
        load();
    }

    private void load() {
        if (closed || !visible || target == null || loading || !ServerConfig.configured(activity)) {
            return;
        }
        cancel();
        final int ticket = generation, selectedYear = year, selectedMonth = mode == 1 ? month : 0;
        final String start = mode == 2 ? fromDate : "", end = mode ==
                2 ? toDate : "", selectedMetric = metric, selectedProject = project, selectedEnvironment = environment;
        final ServerClient client = api;
        attempted = loading = true;
        error = "";
        draw();
        task = executor.submit(() -> {
            try {
                DeveloperTopData result = client.developerTop(selectedYear, selectedMonth, start, end, selectedMetric,
                        selectedProject, selectedEnvironment);
                Map<String, Bitmap> images = new HashMap<>();
                for (Entry row : result.developers) {
                    Bitmap image = DeveloperTopChart.decode(row.avatarImage);
                    if (image != null) {
                        images.put(row.id, image);
                    }
                }
                handler.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    data = result;
                    photos.clear();
                    photos.putAll(images);
                    receivedAt = System.currentTimeMillis();
                    loading = false;
                    draw();
                });
            } catch (Exception failure) {
                handler.post(() -> {
                    if (!current(ticket, client)) {
                        return;
                    }
                    loading = false;
                    error = failure instanceof ServerClient.ApiException ? failure.getMessage() : "Chưa tải được bảng xếp hạng. Kiểm tra kết nối rồi thử lại.";
                    draw();
                });
            }
        });
    }

    private boolean current(int ticket, ServerClient client) {
        return visible && !closed && !activity.isDestroyed() && generation == ticket && client.isCurrent(activity);
    }

    private void draw() {
        if (target == null || closed) {
            return;
        }
        target.removeAllViews();
        target.addView(label(activity, "DEVELOPER INSIGHTS"));
        gap(target, 6);
        LinearLayout heading = row(activity);
        heading.addView(text(activity, "Top Dev", 28, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView reload = button(activity, loading ? "Đang tải…" : "Làm mới", false, this::load);
        reload.setTextSize(11);
        reload.setEnabled(!loading);
        heading.addView(reload);
        target.addView(heading);
        gap(target, 7);
        target.addView(muted(activity, "Bức tranh exception theo tác giả chức năng, trong khoảng thời gian bạn chọn."));
        gap(target, 16);
        filters();
        if (!ServerConfig.configured(activity)) {
            target.addView(muted(activity, "Kết nối backend để xem Top Dev."));
            target.addView(muted(activity, activity.getString(vn.loglens.app.R.string.settings_connection_location)));
            return;
        }
        if (!error.isEmpty()) {
            LinearLayout warning = card(activity);
            warning.addView(text(activity, error, 13, RED, true));
            gap(warning, 8);
            warning.addView(muted(activity,
                    data == null ? "Chưa có số liệu từ server." : "Đang hiển thị lần tải thành công trước."));
            gap(warning, 10);
            warning.addView(button(activity, "Thử lại", true, this::load));
            addCard(target, warning);
        }
        summary();
        chart();
        ranking();
        if (data != null) {
            if (data.unknownIncidents > 0) {
                LinearLayout unknown = card(activity);
                unknown.addView(text(activity, "Chưa xác định tác giả", 15, AMBER, true));
                gap(unknown, 6);
                unknown.addView(muted(activity,
                        number(data.unknownIncidents) + " sự cố · " + number(data.unknownOccurrences) +
                                " lượt lỗi chưa được xếp cho Dev nào. Nguồn cần gửi mã Dev, tài khoản, email hoặc tên khớp duy nhất."));
                addCard(target, unknown);
            }
            if (data.legacyIncidents > 0) {
                target.addView(muted(activity, number(data.legacyIncidents) +
                        " sự cố cũ chưa có lịch sử từng lượt nhận: tổng lượt của nhóm được tính theo ngày phát sinh đầu tiên."));
                gap(target, 8);
            }
            target.addView(muted(activity,
                    "Tác giả theo thông tin nguồn gửi; người tiếp nhận sửa không ảnh hưởng thứ hạng. Lỗi lặp được gom theo cơ chế sự cố hiện tại."));
            gap(target, 8);
            target.addView(muted(activity, "Cập nhật " +
                    new java.text.SimpleDateFormat("HH:mm · dd/MM/yyyy", Locale.getDefault()).format(
                            new java.util.Date(data.generatedAt)) + " · " + data.timeZone));
        }
    }

    private void filters() {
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
        int active = (mode == 0 && year == LocalDate.now().getYear() ? 0 : 1) + (project.equals("Tất cả") ? 0 : 1) +
                (environment.equals("Tất cả") ? 0 : 1);
        if (active > 0) {
            TextView count = text(activity, String.valueOf(active), 10, WHITE, true);
            count.setGravity(Gravity.CENTER);
            round(count, BRAND, 9, false);
            LinearLayout.LayoutParams badge = lp(activity, 18, 18);
            badge.leftMargin = dp(activity, 7);
            control.addView(count, badge);
        }
        control.setFocusable(true);
        control.setContentDescription(activity.getString(R.string.top_filter_title));
        control.setOnClickListener(v -> advancedFilters());
        line.addView(control);
        String period = mode == 2 ?
                displayDate(fromDate) + " – " + displayDate(toDate) :
                mode == 1 ? String.format(Locale.getDefault(), "%02d / %d", month, year) : activity.getString(
                        R.string.statistics_year_value, year);
        String summary = period + " · " +
                (project.equals("Tất cả") ? activity.getString(R.string.statistics_all_projects) : project) +
                (environment.equals("Tất cả") ? "" : " · " + environment);
        TextView scope = text(activity, summary, 11, MUTED, false);
        scope.setMaxLines(2);
        scope.setEllipsize(android.text.TextUtils.TruncateAt.END);
        scope.setPadding(dp(activity, 12), 0, 0, 0);
        scope.setTooltipText(summary);
        line.addView(scope, new LinearLayout.LayoutParams(0, -2, 1));
        target.addView(line);
        gap(target, 14);
    }

    private void advancedFilters() {
        LinkedHashSet<String> projects = new LinkedHashSet<>(Arrays.asList(ProjectCatalog.PROJECTS));
        if (!project.equals("Tất cả")) {
            projects.add(project);
        }
        new DeveloperTopFiltersDialog(activity, year, month, mode, fromDate, toDate, project, environment, projects,
                (selectedYear, selectedMonth, selectedMode, start, end, selectedProject, selectedEnvironment) -> {
                    if (year == selectedYear && month == selectedMonth && mode == selectedMode &&
                            fromDate.equals(start) && toDate.equals(end) && project.equals(selectedProject) &&
                            environment.equals(selectedEnvironment)) {
                        return;
                    }
                    year = selectedYear;
                    month = selectedMonth;
                    mode = selectedMode;
                    fromDate = start;
                    toDate = end;
                    project = selectedProject;
                    environment = selectedEnvironment;
                    changed();
                }).show();
    }

    private void summary() {
        LinearLayout hero = card(activity);
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF393175, 0xFF6551CF, 0xFF7F63E0});
        background.setCornerRadius(dp(activity, 18));
        hero.setBackground(background);
        hero.addView(text(activity, "EXCEPTION OVERVIEW", 11, 0xFFE4DEFF, true));
        gap(hero, 14);
        LinearLayout counts = row(activity);
        metric(counts, data == null ? "—" : number(data.totalIncidents), "Sự cố", true);
        metric(counts, data == null ? "—" : number(data.totalOccurrences), "Lượt exception", true);
        hero.addView(counts);
        gap(hero, 13);
        hero.addView(text(activity, data == null ? "Đang chờ số liệu từ backend" :
                number(data.participatingDevelopers) + " Dev phát sinh lỗi / " + number(data.developerCount) +
                        " Dev trong bảng", 12, 0xFFE2DCFF, false));
        addCard(target, hero);
    }

    private void chart() {
        LinearLayout card = card(activity);
        LinearLayout heading = row(activity);
        ImageView trophy = new ImageView(activity);
        trophy.setImageResource(vn.loglens.app.R.drawable.ic_top);
        heading.addView(trophy, lp(activity, 23, 23));
        TextView title = text(activity, "  Bảng xếp hạng", 18, INK, true);
        heading.addView(title);
        card.addView(heading);
        gap(card, 10);
        LinearLayout metrics = row(activity);
        TextView incidents = button(activity, "Theo sự cố", metric.equals("INCIDENTS"), () -> {
            metric = "INCIDENTS";
            changed();
        });
        incidents.setTextSize(11);
        half(metrics, incidents);
        TextView occurrences = button(activity, "Theo lượt lỗi", metric.equals("OCCURRENCES"), () -> {
            metric = "OCCURRENCES";
            changed();
        });
        occurrences.setTextSize(11);
        half(metrics, occurrences);
        card.addView(metrics);
        gap(card, 9);
        card.addView(muted(activity, metric.equals(
                "INCIDENTS") ? "Mỗi nhóm sự cố tính một lần trong khoảng lọc; các lần lặp được cộng vào lượt lỗi." : "Đếm từng lượt log hợp lệ sau khi loại lần gửi lại cùng eventId."));
        gap(card, 10);
        if (data == null) {
            TextView placeholder = muted(activity, loading ? "Đang tải biểu đồ…" : "Chưa có số liệu để vẽ biểu đồ");
            placeholder.setGravity(Gravity.CENTER);
            card.addView(placeholder, lp(activity, -1, 200));
        } else if (data.developers.isEmpty()) {
            card.addView(muted(activity, "Chưa có Dev trong bảng xếp hạng."));
        } else {
            List<Entry> chartRows = data.developers.subList(0, Math.min(10, data.developers.size()));
            HorizontalScrollView scroll = new HorizontalScrollView(activity);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setFillViewport(true);
            DeveloperTopChart chart = new DeveloperTopChart(activity, chartRows, photos, this::detail);
            int width = Math.max(dp(activity, chartRows.size() * 78 + 48),
                    activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 70));
            scroll.addView(chart, new android.widget.FrameLayout.LayoutParams(width, dp(activity, 300)));
            card.addView(scroll, lp(activity, -1, 300));
            gap(card, 6);
            card.addView(muted(activity,
                    (data.developers.size() > 10 ? "Biểu đồ Top 10 · " : "") + "Chạm cột để xem số liệu" +
                            (chartRows.size() > 4 ? " · Vuốt ngang để xem thêm" : "")));
            if (data.attributedIncidents == 0) {
                gap(card, 8);
                card.addView(pill(activity, "Chưa có sự cố xác định được tác giả", BRAND, SOFT));
            }
        }
        addCard(target, card);
    }

    private void ranking() {
        TextView heading = text(activity, "Chi tiết xếp hạng", 18, INK, true);
        target.addView(heading);
        gap(target, 10);
        if (data == null) {
            return;
        }
        if (data.developers.isEmpty()) {
            LinearLayout empty = card(activity);
            empty.addView(muted(activity, "Chưa có tài khoản Dev để hiển thị."));
            addCard(target, empty);
            return;
        }
        String me = ServerConfig.profile(activity).optString("id");
        long max = data.developers.get(0).value;
        for (Entry row : data.developers) {
            LinearLayout card = card(activity);
            if (row.id.equals(me)) {
                round(card, SOFT, 17, true);
            }
            LinearLayout line = row(activity);
            TextView rank = text(activity, row.rank == 0 ? "—" : "#" + row.rank, 14, row.rank == 1 ? AMBER : MUTED,
                    true);
            line.addView(rank, lp(activity, 33, -2));
            line.addView(new DeveloperTopChart.Avatar(activity, row, photos.get(row.id)), lp(activity, 44, 44));
            LinearLayout identity = column(activity);
            identity.setPadding(dp(activity, 10), 0, dp(activity, 6), 0);
            TextView name = text(activity, row.name, 13, INK, true);
            name.setMaxLines(2);
            identity.addView(name);
            gap(identity, 4);
            identity.addView(text(activity, row.code + (row.id.equals(me) ? " · Bạn" : ""), 10, MUTED, false));
            line.addView(identity, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout numbers = column(activity);
            numbers.setGravity(Gravity.END);
            numbers.addView(text(activity, number(row.incidents) + " sự cố", 12, BRAND, true));
            gap(numbers, 4);
            numbers.addView(text(activity, number(row.occurrences) + " lượt", 10, MUTED, false));
            line.addView(numbers);
            card.addView(line);
            gap(card, 12);
            android.widget.FrameLayout track = new android.widget.FrameLayout(activity);
            round(track, LINE, 3, false);
            View fill = new View(activity);
            round(fill, row.rank == 1 ? 0xFF9B7BEA : BRAND, 3, false);
            android.widget.FrameLayout.LayoutParams progress = new android.widget.FrameLayout.LayoutParams(0, -1);
            track.addView(fill, progress);
            track.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
                int width = max == 0 ? 0 : (int) Math.round((r - l) * row.value / (double) max);
                if (fill.getLayoutParams().width != width) {
                    fill.getLayoutParams().width = width;
                    fill.requestLayout();
                }
            });
            card.addView(track, lp(activity, -1, 4));
            card.setFocusable(true);
            card.setContentDescription(row.name + ", " + row.incidents + " sự cố, " + row.occurrences + " lượt lỗi" +
                    (row.rank > 0 ? ", hạng " + row.rank : ""));
            card.setOnClickListener(v -> detail(row));
            addCard(target, card);
        }
        if (data.hasMore) {
            target.addView(muted(activity, "Đang hiển thị Top 20 / " + number(data.developerCount) +
                    " Dev. Số tổng phía trên bao gồm toàn bộ Dev."));
            gap(target, 10);
        }
    }

    private void detail(Entry row) {
        String last =
                row.lastOccurredAt == 0 ? "Chưa phát sinh lỗi" : new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",
                        Locale.getDefault()).format(new java.util.Date(row.lastOccurredAt));
        new UiDialog(activity).setTitle(row.name).setMessage(
                "Mã Dev: " + row.code + "\nHạng: " + (row.rank == 0 ? "Chưa có lỗi" : row.rank) + "\nSự cố: " +
                        number(row.incidents) + "\nLượt exception: " + number(row.occurrences) +
                        "\n\nPhát sinh gần nhất: " + last + "\nKhoảng lọc: " + displayDate(data.fromDate) + " – " +
                        displayDate(data.toDate)).setPositiveButton("Đóng", null).show();
    }

    private void metric(LinearLayout parent, String value, String title, boolean light) {
        LinearLayout cell = column(activity);
        cell.addView(text(activity, value, 30, light ? WHITE : INK, true));
        gap(cell, 5);
        cell.addView(text(activity, title, 12, light ? 0xFFE0DAFF : MUTED, false));
        half(parent, cell);
    }

    private void half(LinearLayout row, View view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) {
            params.leftMargin = dp(activity, 8);
        }
        row.addView(view, params);
    }

    private String displayDate(String value) {
        return LocalDate.parse(value).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    private String number(long value) {
        return java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value);
    }
}
