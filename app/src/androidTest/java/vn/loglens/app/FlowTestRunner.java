package vn.loglens.app;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Map;

import vn.loglens.app.monitor.DemoData;
import vn.loglens.app.monitor.Incident;
import vn.loglens.app.monitor.LogAnalyzer;
import vn.loglens.app.monitor.MonitorStore;
import vn.loglens.app.ui.MainActivity;

/**
 * Tests local domain rules and the new Android screens; restores demo preferences afterwards.
 */
public final class FlowTestRunner extends Instrumentation {
    private int checks;
    private Activity activity;

    @Override
    public void runOnMainSync(Runnable action) {
        java.util.concurrent.atomic.AtomicReference<Throwable> failure = new java.util.concurrent.atomic.AtomicReference<>();
        super.runOnMainSync(() -> {
            try {
                action.run();
            } catch (Throwable error) {
                failure.set(error);
            }
        });
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }

    private void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override
    public void onStart() {
        SharedPreferences appPrefs = getTargetContext().getSharedPreferences("loglens_demo_v1", Context.MODE_PRIVATE);
        Map<String, ?> backup = appPrefs.getAll();
        Bundle result = new Bundle();
        boolean passed = false;
        try {
            android.accessibilityservice.AccessibilityServiceInfo accessibility = getUiAutomation().getServiceInfo();
            accessibility.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            getUiAutomation().setServiceInfo(accessibility);
            runOnMainSync(this::repositoryTests);
            activity = startActivitySync(
                    new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();
            capture("01-overview");
            click("Sự cố");
            capture("02-incidents");
            click("Dự án: Tất cả ▾");
            dialogChoice("HRM");
            runOnMainSync(() -> {
                check(find(activity.getWindow().getDecorView(), "HRM · payment-service") != null,
                        "project filter returns HRM log");
                check(find(activity.getWindow().getDecorView(), "KPI · auth-service") == null,
                        "project filter excludes other projects");
            });
            click("Thời gian: Tất cả ▾");
            dialogChoice("24 giờ vừa qua");
            runOnMainSync(() -> check(find(activity.getWindow().getDecorView(), "Thời gian: 24 giờ ▾") != null,
                    "time preset applied"));
            click("Thời gian: 24 giờ ▾");
            dialogChoice("Chọn khoảng ngày giờ…");
            for (int n = 0; n < 4; n++) {
                dialogPositive();
            }
            runOnMainSync(() -> check(find(activity.getWindow().getDecorView(), "Thời gian: Tùy chọn ▾") != null,
                    "custom date/time range applied"));
            capture("14-project-time-filter");
            click("Đặt lại toàn bộ bộ lọc");
            runOnMainSync(() -> {
                EditText search = (EditText) find(activity.getWindow().getDecorView(), "Tìm kiếm sự cố");
                check(search != null, "search field");
                search.setText("no-such-service");
                check(find(activity.getWindow().getDecorView(), "Không tìm thấy sự cố") != null, "empty search state");
            });
            click("Đặt lại bộ lọc");
            click("Phân tích");
            capture("03-analysis-input");
            click("Dự án của log: Chưa xác định ▾");
            dialogChoice("HOLA FOOD");
            runOnMainSync(() -> {
                EditText system = (EditText) find(activity.getWindow().getDecorView(), "Tên hệ thống");
                EditText raw = (EditText) find(activity.getWindow().getDecorView(), "Nội dung log");
                system.setText("ui-test-service");
                raw.setText(DemoData.sample());
                ((EditText) find(activity.getWindow().getDecorView(), "Người code log nhập tay")).setText("Dev UI");
            });
            click("✦  Phân tích log");
            runOnMainSync(
                    () -> check(findContaining(activity.getWindow().getDecorView(), "PaymentService.java:128") != null,
                            "UI shows source evidence"));
            scrollTo(620);
            capture("04-analysis-result");
            click("Lưu vào danh sách sự cố");
            runOnMainSync(() -> check(find(activity.getWindow().getDecorView(), "ui-test-service") != null,
                    "saved incident detail"));
            runOnMainSync(() -> {
                check(find(activity.getWindow().getDecorView(), "DỰ ÁN · HOLA FOOD") != null,
                        "project shown in detail");
                check(find(activity.getWindow().getDecorView(), "Người code: Dev UI") != null,
                        "author metadata shown in detail");
            });
            capture("05-incident-detail");
            click("Nhận xử lý");
            runOnMainSync(() -> {
                MonitorStore current = new MonitorStore(getTargetContext());
                boolean found = false;
                for (Incident i : current.incidents()) {
                    if (i.service.equals("ui-test-service")) {
                        found |= i.status.equals("Đang xử lý");
                    }
                }
                check(found, "UI state change persists");
            });
            runOnMainSync(() -> {
                ((EditText) find(activity.getWindow().getDecorView(), "Tên người ghi chú")).setText("Dev kiểm thử");
                ((EditText) find(activity.getWindow().getDecorView(), "Nội dung ghi chú")).setText(
                        "Đã kiểm tra request thiếu dữ liệu");
            });
            click("Lưu ghi chú");
            runOnMainSync(() -> {
                Incident saved = new MonitorStore(getTargetContext()).incidents().stream()
                        .filter(i -> i.service.equals("ui-test-service")).findFirst().get();
                check(saved.activity.size() >= 2 &&
                                saved.activity.get(saved.activity.size() - 1).text.equals("Đã kiểm tra request thiếu dữ liệu"),
                        "note and status history persist");
                View noteView = find(activity.getWindow().getDecorView(), "Đã kiểm tra request thiếu dữ liệu");
                noteView.requestRectangleOnScreen(
                        new android.graphics.Rect(0, 0, noteView.getWidth(), noteView.getHeight()), true);
            });
            capture("11-notes-history");
            click("Tạo cảnh báo demo cho nhóm Dev");
            capture("06-alert-preview");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            waitForIdleSync();
            click("Cảnh báo");
            capture("07-alerts");
            runOnMainSync(
                    () -> check(findContaining(activity.getWindow().getDecorView(), "Quy tắc bên dưới dành") != null,
                            "manual versus server alerts disclosed"));
            click("Thống kê");
            scrollTo(260);
            capture("12-analytics");
            runOnMainSync(
                    () -> check(findContaining(activity.getWindow().getDecorView(), "Lượt lỗi theo thời gian") != null,
                            "time chart screen"));
            runOnMainSync(() -> {
                View chart = findChart(activity.getWindow().getDecorView());
                check(chart != null, "accessible time chart");
                long time = android.os.SystemClock.uptimeMillis();
                android.view.MotionEvent down = android.view.MotionEvent.obtain(time, time,
                        android.view.MotionEvent.ACTION_DOWN, chart.getWidth() - 20, 60, 0);
                android.view.MotionEvent up = android.view.MotionEvent.obtain(time, time + 20,
                        android.view.MotionEvent.ACTION_UP, chart.getWidth() - 20, 60, 0);
                chart.dispatchTouchEvent(down);
                chart.dispatchTouchEvent(up);
                down.recycle();
                up.recycle();
                check(findContaining(activity.getWindow().getDecorView(), "lượt lỗi") != null,
                        "tap bucket displays range and count");
            });
            click("Xem sự cố trong khoảng đã chọn →");
            runOnMainSync(() -> check(findContaining(activity.getWindow().getDecorView(), "Bộ lọc đang dùng") != null,
                    "chart drills into filtered incident list"));
            click("Đặt lại toàn bộ bộ lọc");
            click("Cảnh báo");
            click("Cấu hình server");
            capture("18-api-settings");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            waitForIdleSync();
            result.putString("stream",
                    "PASS: " + checks + " LogLensApp repository/UI assertions. Screenshots in loglens-screenshots.\n");
            passed = true;
        } catch (Throwable error) {
            result.putString("stream", "FAIL after " + checks + ": " + android.util.Log.getStackTraceString(error));
        } finally {
            runOnMainSync(() -> {
                if (activity != null) {
                    activity.finish();
                }
                SharedPreferences.Editor restore = appPrefs.edit().clear();
                for (Map.Entry<String, ?> entry : backup.entrySet()) {
                    if (entry.getValue() instanceof String) {
                        restore.putString(entry.getKey(), (String) entry.getValue());
                    } else if (entry.getValue() instanceof Boolean) {
                        restore.putBoolean(entry.getKey(), (Boolean) entry.getValue());
                    } else {
                        throw new IllegalStateException("Unexpected preference type: " + entry.getKey());
                    }
                }
                restore.commit();
            });
            getTargetContext().getSharedPreferences("loglens_isolated_tests", Context.MODE_PRIVATE).edit().clear()
                    .commit();
        }
        finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    private void repositoryTests() {
        Context context = getTargetContext();
        context.getSharedPreferences("loglens_isolated_tests", Context.MODE_PRIVATE).edit().clear().commit();
        MonitorStore s = new MonitorStore(context, "loglens_isolated_tests");
        check(s.incidents().size() == 8, "seed incidents");
        Incident sample = s.incident("LG-1048");
        Incident initial = s.add(sample.service, sample.environment, LogAnalyzer.analyze(DemoData.sample()));
        int count = initial.occurrences;
        check(!initial.id.equals(sample.id), "manual logs do not merge into simulated samples");
        Incident duplicate = s.add(initial.service, initial.environment, LogAnalyzer.analyze(DemoData.sample()));
        check(duplicate.id.equals(initial.id) && duplicate.occurrences == count + 1, "duplicate grouped by source");
        check(s.incidents().size() == 9, "duplicate does not create another group");
        int notices = s.alerts().size();
        s.createAlert(initial);
        check(s.alerts().size() == notices, "unread alert deduplicated");
        s.update(initial, "Đã xử lý", "Dev Order");
        check(!initial.open(), "resolve incident");
        s.add(initial.service, initial.environment, LogAnalyzer.analyze(DemoData.sample()));
        check(initial.status.equals("Mới"), "recurring issue reopens");
        check(s.alerts().get(0).recipient.equals("Dev Order"), "reassigned team receives new demo alert");
        MonitorStore.Alert alert = s.alerts().get(0);
        s.markRead(alert);
        check(alert.read, "alert read state");
        s.autoAlerts = false;
        s.save();
        notices = s.alerts().size();
        Incident separate = s.add(initial.service, "Test", LogAnalyzer.analyze(DemoData.sample()));
        check(!separate.id.equals(initial.id) && s.incidents().size() == 10, "environments isolated");
        check(s.alerts().size() == notices, "disabled auto alert respected");
        MonitorStore loaded = new MonitorStore(context, "loglens_isolated_tests");
        check(loaded.incidents().size() == 10 && !loaded.autoAlerts, "preferences reload");
        check(loaded.incident(initial.id).owner.equals("Dev Order"), "owner persists");
        s.addNote(initial, "Dev", "password=private-local-note");
        Incident noted = new MonitorStore(context, "loglens_isolated_tests").incident(initial.id);
        check(noted.activity.stream().anyMatch(e -> e.type.equals("NOTE")) &&
                !noted.activity.toString().contains("private-local-note"), "notes persist");
        check(noted.activity.stream().noneMatch(e -> e.text.contains("private-local-note")), "note secret redacted");
        try {
            org.json.JSONObject old = vn.loglens.app.monitor.IncidentJson.encode(noted);
            old.remove("occurrenceTimes");
            old.remove("activity");
            old.remove("simulated");
            Incident migrated = vn.loglens.app.monitor.IncidentJson.decode(old);
            check(migrated.occurrenceTimes.isEmpty() && migrated.activity.isEmpty(),
                    "legacy real/manual totals do not invent timestamp or history");
            old = vn.loglens.app.monitor.IncidentJson.encode(sample);
            old.remove("occurrenceTimes");
            old.remove("simulated");
            migrated = vn.loglens.app.monitor.IncidentJson.decode(old);
            check(migrated.simulated && migrated.occurrenceTimes.size() == migrated.occurrences,
                    "legacy sample times are explicitly simulated");
        } catch (org.json.JSONException error) {
            throw new AssertionError(error);
        }
        boolean rejected = false;
        try {
            s.add("unknown", "Test", LogAnalyzer.analyze("all good"));
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        check(rejected, "plain text not stored as exception");
        check(s.report(initial).contains("Phân tích theo quy tắc offline"), "report identifies rule engine");
        Incident remote = DemoData.incidents().get(0);
        remote.id = "SRV-test-ordering";
        remote.remoteId = remote.id;
        remote.remoteBaseUrl = "http://10.0.2.2:8787";
        remote.status = "Đã xử lý";
        remote.updatedAt = System.currentTimeMillis();
        remote.analysis.summary = "Diễn giải AI thử nghiệm phải được giữ khi nạp lại";
        s.upsertRemote(remote);
        MonitorStore again = new MonitorStore(context, "loglens_isolated_tests");
        check(again.incident(remote.id).analysis.summary.equals(remote.analysis.summary),
                "server diagnosis persists without being replaced by local rules");
        Incident stale = DemoData.incidents().get(0);
        stale.id = remote.id;
        stale.remoteId = remote.id;
        stale.remoteBaseUrl = remote.remoteBaseUrl;
        stale.updatedAt = remote.updatedAt - 1;
        check(!s.upsertRemote(stale) && s.incident(remote.id).status.equals("Đã xử lý"),
                "stale poll cannot undo confirmed completion");
    }

    private View find(View root, String value) {
        if (root.getContentDescription() != null && value.contentEquals(root.getContentDescription())) {
            return root;
        }
        if (root instanceof TextView && value.contentEquals(((TextView) root).getText())) {
            return root;
        }
        if (root instanceof ViewGroup) {
            for (int n = 0; n < ((ViewGroup) root).getChildCount(); n++) {
                View found = find(((ViewGroup) root).getChildAt(n), value);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void dialogChoice(String text) throws Exception {
        waitForIdleSync();
        Thread.sleep(200);
        var nodes = getUiAutomation().getRootInActiveWindow().findAccessibilityNodeInfosByText(text);
        check(!nodes.isEmpty() &&
                        nodes.get(0).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),
                "dialog choice: " + text);
        waitForIdleSync();
        Thread.sleep(200);
    }

    private void dialogPositive() throws Exception {
        waitForIdleSync();
        Thread.sleep(200);
        var nodes = getUiAutomation().getRootInActiveWindow().findAccessibilityNodeInfosByViewId("android:id/button1");
        check(!nodes.isEmpty() &&
                        nodes.get(0).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),
                "date/time dialog confirm");
        waitForIdleSync();
        Thread.sleep(200);
    }

    private View findContaining(View root, String value) {
        if (root instanceof TextView && ((TextView) root).getText().toString().contains(value)) {
            return root;
        }
        if (root instanceof ViewGroup) {
            for (int n = 0; n < ((ViewGroup) root).getChildCount(); n++) {
                View found = findContaining(((ViewGroup) root).getChildAt(n), value);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private View findChart(View root) {
        if (root.getContentDescription() != null &&
                root.getContentDescription().toString().startsWith("Biểu đồ thời gian:")) {
            return root;
        }
        if (root instanceof ViewGroup) {
            for (int n = 0; n < ((ViewGroup) root).getChildCount(); n++) {
                View found = findChart(((ViewGroup) root).getChildAt(n));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void click(String value) {
        runOnMainSync(() -> {
            View target = find(activity.getWindow().getDecorView(), value);
            check(target != null, "view exists: " + value);
            while (target != null && !target.isClickable()) {
                target = target.getParent() instanceof View ? (View) target.getParent() : null;
            }
            check(target != null, "clickable: " + value);
            target.performClick();
        });
        waitForIdleSync();
    }

    private void scrollTo(int y) {
        runOnMainSync(() -> ((ScrollView) activity.findViewById(R.id.main_scroll)).scrollTo(0,
                Math.round(y * getTargetContext().getResources().getDisplayMetrics().density)));
        waitForIdleSync();
    }

    private void capture(String name) throws Exception {
        waitForIdleSync();
        Thread.sleep(250);
        Bitmap image = getUiAutomation().takeScreenshot();
        check(image != null, "screenshot: " + name);
        File folder = new File(getTargetContext().getExternalFilesDir(null), "loglens-screenshots");
        if (!folder.exists() && !folder.mkdirs()) {
            throw new IllegalStateException("Cannot create screenshot folder");
        }
        try (FileOutputStream output = new FileOutputStream(new File(folder, name + ".png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, output);
        }
        image.recycle();
    }
}
