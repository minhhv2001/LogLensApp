package vn.loglens.app.ui;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.*;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.Incident;
import vn.loglens.app.monitor.ServerClient;
import vn.loglens.app.monitor.ServerConfig;

/**
 * The visible list belongs to one server/filter snapshot, independent of notification polling.
 */
final class IncidentListPanel {
    static final class Filters {
        final String project, environment, severity, status, query, function, source, exceptionType;
        final long window, from, to;

        Filters(String project, String environment, String severity, String status, String query,
                String function, String source, long window, long from, long to) {
            this(project, environment, severity, status, query, function, source, window, from, to, "");
        }

        Filters(String project, String environment, String severity, String status, String query,
                String function, String source, long window, long from, long to, String exceptionType) {
            this.project = project;
            this.environment = environment;
            this.severity = severity;
            this.status = status;
            this.query = query.trim();
            this.function = function;
            this.source = source;
            this.window = window;
            this.from = from;
            this.to = to;
            this.exceptionType = exceptionType;
        }

        private List<Object> identity() {
            return Arrays.asList(project, environment, severity, status, query, function, source, window, from, to,
                    exceptionType);
        }

        boolean same(Filters other) {
            return other != null && identity().equals(other.identity());
        }

        Map<String, String> parameters() {
            Map<String, String> result = new LinkedHashMap<>();
            put(result, "project", project);
            put(result, "environment", environment.toUpperCase(Locale.ROOT));
            put(result, "status",
                    status.equals("Mới") ? "NEW" : status.equals("Đang xử lý") ? "IN_PROGRESS" : status.equals(
                            "Đã xử lý") ? "RESOLVED" : status);
            put(result, "severity",
                    severity.equals("Nghiêm trọng") ? "CRITICAL" : severity.equals("Cao") ? "HIGH" : severity.equals(
                            "Trung bình") ? "MEDIUM" : severity.equals("Thấp") ? "LOW" : severity.equals(
                            "Chưa phân loại") ? "UNKNOWN" : severity);
            put(result, "exceptionType", exceptionType);
            put(result, "q", query);
            put(result, "function", function);
            put(result, "source", source);
            if (window != 0) {
                long now = System.currentTimeMillis();
                result.put("from", Long.toString(window > 0 ? now - window : from));
                result.put("to", Long.toString(window > 0 ? now : to));
            }
            return Collections.unmodifiableMap(result);
        }

        private static void put(Map<String, String> map, String key, String value) {
            if (!value.isEmpty() && !"Tất cả".equalsIgnoreCase(value)) {
                map.put(key, value);
            }
        }
    }

    private final Activity activity;
    private final Runnable reset;
    private final BiConsumer<LinearLayout, Incident> card;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final List<Incident> rows = new ArrayList<>();
    private final Set<String> cursors = new HashSet<>();
    private LinearLayout target;
    private LinearLayout headingTarget;
    private Filters filters;
    private Map<String, String> parameters;
    private ServerClient api;
    private String nextCursor = "";
    private String error = "";
    private boolean loading;
    private boolean attempted;
    private boolean loaded;
    private boolean closed;
    private int generation;
    private Runnable pending;
    private Future<?> task;

    IncidentListPanel(Activity activity, Runnable reset, BiConsumer<LinearLayout, Incident> card) {
        this.activity = activity;
        this.reset = reset;
        this.card = card;
    }

    void invalidate() {
        if (loading) {
            cancel();
            loading = false;
        }
        attempted = false;
    }

    void close() {
        closed = true;
        cancel();
        target = headingTarget = null;
        executor.shutdownNow();
    }

    void pause() {
        target = headingTarget = null;
        if (loading) {
            cancel();
            loading = false;
            if (!loaded) {
                attempted = false;
            }
        }
    }

    private void cancel() {
        generation++;
        if (pending != null) {
            handler.removeCallbacks(pending);
        }
        pending = null;
        if (task != null) {
            task.cancel(true);
        }
        task = null;
    }

    void render(LinearLayout target, Filters next, boolean debounce) {
        render(target, next, debounce, null);
    }

    void render(LinearLayout target, Filters next, boolean debounce, LinearLayout heading) {
        if (closed) {
            return;
        }
        this.target = target;
        this.headingTarget = heading;
        if (!next.same(filters) || api == null || !api.isCurrent(activity)) {
            cancel();
            filters = next;
            api = new ServerClient(activity);
            parameters = null;
            rows.clear();
            cursors.clear();
            nextCursor = "";
            error = "";
            loaded = attempted = loading = false;
        }
        draw();
        if (!attempted && ServerConfig.configured(activity)) {
            load(true, debounce);
        }
    }

    private void load(boolean refresh, boolean debounce) {
        if (closed || target == null || !ServerConfig.configured(activity)) {
            return;
        }
        if (!refresh && (loading || nextCursor.isEmpty())) {
            return;
        }
        cancel();
        final int ticket = generation;
        if (refresh) {
            parameters = filters.parameters();
            nextCursor = "";
            cursors.clear();
        }
        final String cursor = refresh ? "" : nextCursor;
        final Map<String, String> requestParameters = parameters;
        final ServerClient client = api;
        attempted = loading = true;
        error = "";
        draw();
        pending = () -> {
            pending = null;
            task = executor.submit(() -> {
                try {
                    ServerClient.IncidentPage page = client.fetchPage(requestParameters, cursor);
                    handler.post(() -> {
                        if (!current(ticket, client)) {
                            return;
                        }
                        loading = false;
                        Set<String> ids = new HashSet<>();
                        if (!refresh) {
                            for (Incident row : rows) {
                                ids.add(row.id);
                            }
                        }
                        boolean repeated = false;
                        for (Incident row : page.incidents) {
                            if (!ids.add(row.id)) {
                                repeated = true;
                            }
                        }
                        if (repeated || (!page.nextCursor.isEmpty() && cursors.contains(page.nextCursor))) {
                            error = "Server trả trùng trang dữ liệu. Thử làm mới danh sách.";
                            draw();
                            return;
                        }
                        if (refresh) {
                            rows.clear();
                        }
                        rows.addAll(page.incidents);
                        loaded = true;
                        nextCursor = page.nextCursor;
                        if (!cursor.isEmpty()) {
                            cursors.add(cursor);
                        }
                        if (!nextCursor.isEmpty()) {
                            cursors.add(nextCursor);
                        }
                        draw();
                    });
                } catch (Exception failure) {
                    handler.post(() -> {
                        if (!current(ticket, client)) {
                            return;
                        }
                        loading = false;
                        error = failure instanceof ServerClient.ApiException ? failure.getMessage() : "Chưa tải được danh sách. Kiểm tra kết nối và thử lại.";
                        draw();
                    });
                }
            });
        };
        handler.postDelayed(pending, debounce ? 400 : 0);
    }

    private boolean current(int ticket, ServerClient client) {
        return !closed && !activity.isDestroyed() && ticket == generation && client.isCurrent(activity);
    }

    private void drawHeading(LinearLayout parent) {
        LinearLayout heading = row(activity);
        LinearLayout copy = column(activity);
        TextView title = text(activity, activity.getString(R.string.incidents_title), 24, INK, true);
        title.setLetterSpacing(-.02f);
        copy.addView(title);
        gap(copy, 5);
        copy.addView(text(activity, activity.getString(R.string.incidents_subtitle), 12, MUTED, false));
        heading.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout refresh = new FrameLayout(activity);
        feedback(refresh, SOFT, 14);
        refresh.setFocusable(true);
        refresh.setContentDescription(
                activity.getString(loading ? R.string.incidents_loading : R.string.incidents_refresh));
        if (loading) {
            ProgressBar progress = new ProgressBar(activity);
            progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(BRAND));
            refresh.addView(progress, new FrameLayout.LayoutParams(dp(activity, 21), dp(activity, 21), Gravity.CENTER));
        } else {
            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.ic_refresh);
            icon.setColorFilter(BRAND);
            refresh.addView(icon, new FrameLayout.LayoutParams(dp(activity, 23), dp(activity, 23), Gravity.CENTER));
        }
        refresh.setOnClickListener(view -> load(true, false));
        refresh.setEnabled(!loading);
        heading.addView(refresh, lp(activity, 48, 48));
        parent.addView(heading);
    }

    private void draw() {
        if (target == null || closed) {
            return;
        }
        target.removeAllViews();
        if (headingTarget != null) {
            headingTarget.removeAllViews();
            drawHeading(headingTarget);
        } else {
            drawHeading(target);
        }
        if (!ServerConfig.configured(activity)) {
            target.addView(text(activity, "Kết nối server để xem sự cố", 17, INK, true));
            gap(target, 10);
            target.addView(muted(activity, activity.getString(vn.loglens.app.R.string.settings_connection_location)));
            return;
        }
        target.addView(text(activity,
                loaded ? activity.getString(R.string.incidents_loaded, rows.size()) : activity.getString(
                        loading ? R.string.incidents_loading : R.string.incidents_list_hint), 11, MUTED, false));
        gap(target, 12);
        if (!error.isEmpty()) {
            LinearLayout warning = card(activity);
            warning.addView(text(activity, error, 13, RED, true));
            gap(warning, 8);
            if (!rows.isEmpty()) {
                warning.addView(muted(activity, "Dữ liệu đang hiển thị thuộc lần tải trước."));
                gap(warning, 8);
            }
            warning.addView(button(activity, "Thử lại", true, () -> load(!loaded || nextCursor.isEmpty(), false)));
            addCard(target, warning);
        }
        for (Incident row : rows) {
            card.accept(target, row);
        }
        if (loaded && rows.isEmpty() && error.isEmpty() && !loading) {
            LinearLayout empty = card(activity);
            empty.addView(text(activity, "Không tìm thấy sự cố", 17, INK, true));
            gap(empty, 8);
            empty.addView(muted(activity, "Chưa có lỗi phù hợp với bộ lọc hiện tại."));
            gap(empty, 12);
            empty.addView(button(activity, "Đặt lại bộ lọc", false, reset));
            addCard(target, empty);
        }
        if (!nextCursor.isEmpty()) {
            TextView more = button(activity, loading ? "Đang tải…" : "Tải thêm lỗi", false, () -> load(false, false));
            more.setEnabled(!loading);
            if (loading) {
                UiBusy.show(more, activity.getString(R.string.incidents_loading));
            }
            target.addView(more, lp(activity, -1, -2));
        } else if (loaded && !rows.isEmpty() && !loading && error.isEmpty()) {
            target.addView(muted(activity, "Đã hiển thị hết kết quả theo bộ lọc."));
        }
    }
}
