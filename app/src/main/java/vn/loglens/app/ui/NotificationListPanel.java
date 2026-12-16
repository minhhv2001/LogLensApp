package vn.loglens.app.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

import org.json.JSONObject;
import org.json.JSONArray;

import static vn.loglens.app.ui.MonitorUi.*;

import vn.loglens.app.R;
import vn.loglens.app.monitor.*;

/**
 * Personal server inbox. Push delivery and the developer's read state are separate.
 */
final class NotificationListPanel {
    private final Activity activity;
    private final Runnable badge;
    private final Consumer<String> open;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final List<MonitorStore.Alert> rows = new ArrayList<>();
    private final Set<String> cursors = new HashSet<>();
    private LinearLayout target;
    private ServerClient api;
    private String project = "T\u1ea5t c\u1ea3";
    private String environment = "T\u1ea5t c\u1ea3";
    private String readFilter = "T\u1ea5t c\u1ea3";
    private String nextCursor = "";
    private String latestId = "";
    private String error = "";
    private long unread;
    private boolean loading;
    private boolean quietLoading;
    private String firstPageSignature = "";
    private boolean loaded;
    private boolean attempted;
    private boolean closed;
    private boolean markingAll;
    private boolean dirty;
    private boolean countKnown;
    private int generation;
    private Future<?> fetchTask;

    NotificationListPanel(Activity activity, Runnable badge, Consumer<String> open) {
        this.activity = activity;
        this.badge = badge;
        this.open = open;
    }

    void invalidate() {
        dirty = true;
    }

    void close() {
        closed = true;
        cancel();
        target = null;
        executor.shutdownNow();
    }

    void pause() {
        target = null;
        if (loading) {
            cancel();
            loading = false;
            dirty = true;
        }
    }

    private void cancel() {
        generation++;
        quietLoading = false;
        if (fetchTask != null) {
            fetchTask.cancel(true);
        }
        fetchTask = null;
    }

    void render(LinearLayout parent) {
        if (closed) {
            return;
        }
        target = parent;
        if (api == null || !api.isCurrent(activity)) {
            cancel();
            api = new ServerClient(activity);
            rows.clear();
            cursors.clear();
            nextCursor = latestId = error = "";
            firstPageSignature = "";
            loading = loaded = attempted = markingAll = countKnown = false;
            dirty = false;
        }
        draw();
        if ((!attempted || dirty) && !loading && ServerConfig.configured(activity)) {
            load(true);
        }
    }

    private void changed() {
        cancel();
        rows.clear();
        cursors.clear();
        nextCursor = error = "";
        loaded = loading = attempted = false;
        load(true);
    }

    private void advancedFilters() {
        LinkedHashSet<String> projects = new LinkedHashSet<>(Arrays.asList(ProjectCatalog.PROJECTS));
        if (!project.equals("Tất cả")) {
            projects.add(project);
        }
        new NotificationFiltersDialog(activity, project, environment, readFilter, projects,
                (selectedProject, selectedEnvironment, selectedRead) -> {
                    if (project.equals(selectedProject) && environment.equals(selectedEnvironment) &&
                            readFilter.equals(selectedRead)) {
                        return;
                    }
                    project = selectedProject;
                    environment = selectedEnvironment;
                    readFilter = selectedRead;
                    changed();
                }).show();
    }

    private boolean visibleLoading() {
        return loading && !quietLoading;
    }

    private View refreshIcon() {
        FrameLayout control = new FrameLayout(activity);
        feedback(control, SOFT, 14);
        control.setFocusable(true);
        control.setContentDescription(
                activity.getString(visibleLoading() ? R.string.notifications_loading : R.string.notifications_refresh));
        if (visibleLoading()) {
            ProgressBar progress = new ProgressBar(activity);
            progress.setIndeterminateTintList(ColorStateList.valueOf(BRAND));
            control.addView(progress, new FrameLayout.LayoutParams(dp(activity, 21), dp(activity, 21), Gravity.CENTER));
        } else {
            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.ic_refresh);
            icon.setColorFilter(BRAND);
            control.addView(icon, new FrameLayout.LayoutParams(dp(activity, 23), dp(activity, 23), Gravity.CENTER));
        }
        control.setEnabled(!visibleLoading() && !markingAll);
        control.setOnClickListener(v -> load(true));
        return control;
    }

    private View markAllIcon() {
        boolean enabled = countKnown && unread > 0 && !latestId.isEmpty() && !visibleLoading() && !markingAll &&
                ServerConfig.configured(activity);
        FrameLayout control = new FrameLayout(activity);
        feedback(control, 0, 12);
        control.setFocusable(true);
        String caption = activity.getString(
                markingAll ? R.string.notifications_marking_all : R.string.notifications_mark_all);
        control.setContentDescription(caption);
        control.setTooltipText(caption);
        if (markingAll) {
            ProgressBar progress = new ProgressBar(activity);
            progress.setIndeterminateTintList(ColorStateList.valueOf(BRAND));
            control.addView(progress, new FrameLayout.LayoutParams(dp(activity, 18), dp(activity, 18), Gravity.CENTER));
        } else {
            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.ic_notifications_read_all);
            icon.setColorFilter(enabled ? BRAND : MUTED);
            icon.setAlpha(enabled ? 1f : .4f);
            control.addView(icon, new FrameLayout.LayoutParams(dp(activity, 21), dp(activity, 21), Gravity.CENTER));
        }
        control.setEnabled(enabled);
        control.setOnClickListener(v -> readAll());
        return control;
    }

    private TextView compactAction(String caption, Runnable click) {
        TextView action = text(activity, caption, 12, BRAND, true);
        action.setGravity(Gravity.CENTER);
        action.setMinHeight(dp(activity, 44));
        action.setPadding(dp(activity, 10), dp(activity, 6), dp(activity, 10), dp(activity, 6));
        feedback(action, 0, 10);
        action.setFocusable(true);
        action.setOnClickListener(v -> click.run());
        return action;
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
        int active = (project.equals("Tất cả") ? 0 : 1) + (environment.equals("Tất cả") ? 0 : 1) +
                (readFilter.equals("Tất cả") ? 0 : 1);
        if (active > 0) {
            TextView count = text(activity, String.valueOf(active), 10, WHITE, true);
            count.setGravity(Gravity.CENTER);
            round(count, BRAND, 9, false);
            LinearLayout.LayoutParams badge = lp(activity, 18, 18);
            badge.leftMargin = dp(activity, 7);
            control.addView(count, badge);
        }
        control.setFocusable(true);
        control.setContentDescription(activity.getString(R.string.notifications_filter_title));
        control.setEnabled(!markingAll);
        control.setOnClickListener(v -> advancedFilters());
        line.addView(control);
        String summary =
                (readFilter.equals("Tất cả") ? activity.getString(R.string.notifications_all_states) : UiText.text(
                        activity, readFilter)) + " · " +
                        (project.equals("Tất cả") ? activity.getString(R.string.statistics_all_projects) : project) +
                        (environment.equals("Tất cả") ? "" : " · " + environment);
        TextView scope = text(activity, summary, 11, MUTED, false);
        scope.setMaxLines(2);
        scope.setEllipsize(android.text.TextUtils.TruncateAt.END);
        scope.setPadding(dp(activity, 12), 0, 0, 0);
        scope.setTooltipText(summary);
        line.addView(scope, new LinearLayout.LayoutParams(0, -2, 1));
        target.addView(line);
        gap(target, 12);
    }

    private Map<String, String> filters() {
        Map<String, String> values = new LinkedHashMap<>();
        if (!project.equals("Tất cả")) {
            values.put("project", project);
        }
        if (!environment.equals("Tất cả")) {
            values.put("environment", environment);
        }
        if (!readFilter.equals("Tất cả")) {
            values.put("read", Boolean.toString(readFilter.equals("Đã xem")));
        }
        return values;
    }

    private void load(boolean refresh) {
        load(refresh, false);
    }

    void refreshQuietly() {
        if (closed || target == null || loading || markingAll) {
            return;
        }
        load(true, loaded);
    }

    private String signature(ServerClient.NotificationPage page) {
        JSONArray items = new JSONArray();
        for (MonitorStore.Alert notice : page.notifications) {
            items.put(new JSONArray().put(notice.remoteId).put(notice.incidentId).put(notice.title)
                    .put(notice.body).put(notice.project).put(notice.environment).put(notice.recipient)
                    .put(notice.createdAt).put(notice.read).put(notice.readAt).put(notice.notificationType)
                    .put(notice.reminderActive).put(notice.severity).put(notice.analysisStatus)
                    .put(notice.codeAuthor).put(notice.spikeCount).put(notice.spikeAt));
        }
        return new JSONArray().put(page.unreadCount).put(page.nextCursor.isEmpty())
                .put(page.latestId.isEmpty()).put(items).toString();
    }

    private void load(boolean refresh, boolean quiet) {
        if (!quiet && quietLoading) {
            cancel();
            loading = false;
        }
        if (closed || target == null || !ServerConfig.configured(activity) ||
                (!refresh && (loading || nextCursor.isEmpty()))) {
            return;
        }
        cancel();
        final int ticket = generation;
        final ServerClient client = api;
        final String cursor = refresh ? "" : nextCursor;
        final Map<String, String> filters = filters();
        if (refresh && !quiet) {
            nextCursor = "";
            cursors.clear();
        }
        loading = attempted = true;
        quietLoading = quiet;
        final boolean invalidated = dirty;
        dirty = false;
        if (!quiet) {
            error = "";
            draw();
        }
        fetchTask = executor.submit(() -> {
            try {
                ServerClient.NotificationPage page = client.notificationPage(filters, cursor);
                handler.post(() -> {
                    if (!current(client) || ticket != generation) {
                        return;
                    }
                    loading = false;
                    quietLoading = false;
                    Set<String> ids = new HashSet<>();
                    if (!refresh) {
                        for (MonitorStore.Alert a : rows) {
                            ids.add(a.remoteId);
                        }
                    }
                    for (MonitorStore.Alert a : page.notifications) {
                        if (!ids.add(a.remoteId)) {
                            error = "API trả trùng thông báo. Thử làm mới.";
                            draw();
                            return;
                        }
                    }
                    if (!refresh && !page.nextCursor.isEmpty() && cursors.contains(page.nextCursor)) {
                        error = "API lặp trang thông báo. Thử làm mới.";
                        draw();
                        return;
                    }
                    String updatedSignature = refresh ? signature(page) : "";
                    if (quiet && !invalidated && !dirty && error.isEmpty() && updatedSignature.equals(firstPageSignature)) {
                        latestId = page.latestId;
                        if (!countKnown || unread != page.unreadCount) {
                            setUnread(page.unreadCount);
                        }
                        return;
                    }
                    error = "";
                    if (refresh) {
                        rows.clear();
                        cursors.clear();
                        firstPageSignature = updatedSignature;
                    }
                    rows.addAll(page.notifications);
                    nextCursor = page.nextCursor;
                    if (!cursor.isEmpty()) {
                        cursors.add(cursor);
                    }
                    if (!nextCursor.isEmpty()) {
                        cursors.add(nextCursor);
                    }
                    latestId = page.latestId;
                    loaded = true;
                    setUnread(page.unreadCount);
                    draw();
                });
            } catch (Exception failure) {
                handler.post(() -> {
                    if (!current(client) || ticket != generation) {
                        return;
                    }
                    loading = false;
                    quietLoading = false;
                    String updatedError = message(failure);
                    boolean changed = !updatedError.equals(error);
                    error = updatedError;
                    if (!quiet || changed) {
                        draw();
                    }
                });
            }
        });
    }

    private boolean current(ServerClient client) {
        return !closed && !activity.isDestroyed() && client.isCurrent(activity);
    }

    private void setUnread(long value) {
        unread = Math.max(0, value);
        countKnown = true;
        ServerConfig.unreadNotifications(activity, unread);
        badge.run();
    }

    private String message(Exception failure) {
        if (failure instanceof ServerClient.ApiException) {
            int code = ((ServerClient.ApiException) failure).status;
            if (code == 401 || code == 403) {
                return "Phiên đăng nhập đã hết hạn hoặc không có quyền xem hộp thư. Đăng nhập lại bằng tài khoản Dev.";
            }
            if (code == 503) {
                return "Hộp thư chưa sẵn sàng. Kiểm tra cấu hình đăng nhập hoặc kết nối dữ liệu trên server.";
            }
            return failure.getMessage();
        }
        return "Chưa tải được thông báo. Kiểm tra kết nối và thử lại.";
    }

    private String date(long value) {
        return new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(
                new java.util.Date(value));
    }

    private void opened(MonitorStore.Alert notice) {
        open.accept(notice.incidentId);
    }

    private void readAll() {
        if (markingAll || latestId.isEmpty() || (loading && !quietLoading)) {
            return;
        }
        if (quietLoading) {
            cancel();
            loading = false;
        }
        final ServerClient client = api;
        final String upTo = latestId;
        markingAll = true;
        draw();
        executor.submit(() -> {
            try {
                JSONObject result = client.readAllNotifications(upTo);
                final long unreadCount = result.getLong("unreadCount");
                handler.post(() -> {
                    if (!current(client)) {
                        return;
                    }
                    ServerConfig.prefs(activity).edit()
                            .putLong("allReadThrough:" + ServerConfig.notificationScope(activity), Long.parseLong(upTo))
                            .apply();
                    markingAll = false;
                    setUnread(unreadCount);
                    dirty = true;
                    if (target != null) {
                        load(true);
                    }
                });
            } catch (Exception failure) {
                handler.post(() -> {
                    if (!current(client)) {
                        return;
                    }
                    markingAll = false;
                    error = "Chưa xác nhận đọc tất cả. Thử lại sau.";
                    draw();
                });
            }
        });
    }

    private void draw() {
        if (target == null || closed) {
            return;
        }
        target.removeAllViews();
        LinearLayout heading = row(activity);
        heading.addView(
                text(activity, countKnown ? "Hộp thư · " + unread + " chưa xem" : "Hộp thư của bạn", 17, INK, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(markAllIcon(), lp(activity, 44, 44));
        heading.addView(refreshIcon(), lp(activity, 44, 44));
        target.addView(heading);
        gap(target, 8);
        target.addView(muted(activity, "Thông báo được đánh dấu đã xem theo tài khoản Dev."));
        gap(target, 12);
        if (!ServerConfig.configured(activity)) {
            target.addView(muted(activity, "Kết nối server để nhận danh sách thông báo."));
            gap(target, 10);
            target.addView(muted(activity, activity.getString(vn.loglens.app.R.string.settings_connection_location)));
            return;
        }
        filterBar();
        if (!error.isEmpty()) {
            LinearLayout warning = card(activity);
            warning.addView(text(activity, error, 13, RED, true));
            gap(warning, 8);
            if (!rows.isEmpty()) {
                warning.addView(muted(activity, "Đang hiển thị lần tải trước."));
                gap(warning, 8);
            }
            warning.addView(compactAction(activity.getString(R.string.notifications_retry),
                    () -> load(!loaded || nextCursor.isEmpty())), lp(activity, -2, -2));
            addCard(target, warning);
        }
        for (MonitorStore.Alert notice : rows) {
            boolean read = notice.read ||
                    NotificationReadQueue.wasViewed(activity, ServerConfig.notificationScope(activity), notice);
            LinearLayout item = card(activity);
            item.addView(pill(activity, read ? "Đã xem" : "● Chưa xem", read ? MUTED : BRAND, read ? CANVAS : SOFT));
            gap(item, 10);
            if ("REMINDER".equals(notice.notificationType)) {
                item.addView(pill(activity, activity.getString(
                                        notice.reminderActive ? R.string.reminder_badge : R.string.reminder_inactive_badge),
                                notice.reminderActive ? BRAND : MUTED, notice.reminderActive ? SOFT : CANVAS),
                        lp(activity, -2, -2));
                gap(item, 8);
            }
            if ("SPIKE".equals(notice.notificationType)) {
                item.addView(pill(activity, activity.getString(R.string.spike_badge), AMBER, 0xFFFFF4E5),
                        lp(activity, -2, -2));
                gap(item, 8);
            }
            item.addView(text(activity, notice.title.isEmpty() ? "Sự cố #" + notice.incidentId : notice.title, 17, INK,
                    true));
            gap(item, 6);
            item.addView(text(activity, notice.project + " · " + notice.environment, 12, BRAND, true));
            gap(item, 6);
            TextView preview = muted(activity, notice.body);
            preview.setMaxLines(3);
            item.addView(preview);
            gap(item, 8);
            item.addView(muted(activity, "Gửi đến " + notice.recipient + " · " + date(notice.createdAt)));
            if (read && notice.readAt > 0) {
                gap(item, 5);
                item.addView(muted(activity, "Đã xem lúc: " + date(notice.readAt)));
            }
            gap(item, 10);
            LinearLayout footer = row(activity);
            footer.setGravity(Gravity.END);
            TextView detail = compactAction(activity.getString(R.string.notifications_view_detail),
                    () -> opened(notice));
            detail.setContentDescription(activity.getString(R.string.notifications_view_detail_accessibility,
                    notice.title.isEmpty() ? notice.incidentId : notice.title));
            footer.addView(detail, lp(activity, -2, -2));
            item.addView(footer);
            feedback(item, read ? WHITE : UNREAD, 17);
            item.setOnClickListener(v -> opened(notice));
            item.setFocusable(true);
            item.setContentDescription(
                    "Thông báo " + notice.remoteId + ", " + notice.title + ", " + (read ? "đã xem" : "chưa xem"));
            addCard(target, item);
        }
        if (loaded && rows.isEmpty() && !visibleLoading() && error.isEmpty()) {
            LinearLayout empty = card(activity);
            empty.addView(text(activity, "Chưa có thông báo", 17, INK, true));
            gap(empty, 8);
            empty.addView(muted(activity,
                    "Thông báo xuất hiện ngay khi server nhận lỗi, kể cả khi chưa có phân tích AI. Kiểm tra bộ lọc nếu chưa thấy kết quả."));
            addCard(target, empty);
        }
        if (!nextCursor.isEmpty()) {
            LinearLayout pagination = row(activity);
            pagination.setGravity(Gravity.CENTER);
            TextView more = compactAction(activity.getString(R.string.notifications_load_more), () -> load(false));
            more.setEnabled(!visibleLoading() && !markingAll);
            if (visibleLoading()) {
                UiBusy.show(more, activity.getString(R.string.notifications_loading));
            }
            pagination.addView(more, lp(activity, -2, -2));
            target.addView(pagination, lp(activity, -1, -2));
        } else if (loaded && !rows.isEmpty() && !visibleLoading() && error.isEmpty()) {
            target.addView(muted(activity, "Đã hiển thị hết kết quả theo bộ lọc."));
        }
    }
}
