package vn.loglens.app;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import org.json.*;
import vn.loglens.app.monitor.*;
import vn.loglens.app.ui.MainActivity;

/**
 * Real local HTTP → diagnosis → posted notification PendingIntent → remote completion test.
 */
public final class ServerFlowTestRunner extends Instrumentation {
    private int checks;
    private Activity activity;
    private String incidentId;
    private final String testService = "notification-e2e-" + Long.toString(System.nanoTime(), 36);
    private final long testOccurredAt = System.currentTimeMillis() - 2 * IncidentAnalytics.HOUR;

    private void check(boolean value, String why) {
        checks++;
        if (!value) {
            throw new AssertionError(why);
        }
    }

    private void main(Runnable action) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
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

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override
    public void onStart() {
        Context c = getTargetContext();
        SharedPreferences app = c.getSharedPreferences("loglens_demo_v1", 0), server = ServerConfig.prefs(c);
        Map<String, ?> appBefore = app.getAll(), configBefore = server.getAll();
        Bundle result = new Bundle();
        boolean ok = false;
        try {
            main(() -> {
                c.stopService(new Intent(c, ServerSyncService.class));
                ServerConfig.save(c, "http://10.0.2.2:8789", "demo-dev-key");
            });
            activity = startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();
            main(() -> {
                IncidentNotifications.channels(c);
                check(IncidentNotifications.allowed(c), "notification permission granted by test setup");
                c.startForegroundService(new Intent(c, ServerSyncService.class));
            });
            sendKeyDownUpSync(KeyEvent.KEYCODE_HOME);
            postException();
            for (int n = 0; n < 120; n++) {
                for (Incident i : new MonitorStore(c).incidents()) {
                    if (i.service.equals(testService)) {
                        incidentId = i.id;
                    }
                }
                if (incidentId != null) {
                    break;
                }
                Thread.sleep(250);
            }
            check(incidentId != null, "exception delivered to Android from server in background");
            NotificationManager manager = c.getSystemService(NotificationManager.class);
            boolean posted = false;
            PendingIntent route = null;
            for (int attempt = 0; attempt < 40 && !posted; attempt++) {
                for (android.service.notification.StatusBarNotification notification : manager.getActiveNotifications()) {
                    if (incidentId.equals(notification.getTag())) {
                        posted = true;
                        route = notification.getNotification().contentIntent;
                        check(notification.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE).toString()
                                .contains("EAM"), "notification identifies source project");
                    }
                }
                if (!posted) {
                    Thread.sleep(150);
                }
            }
            check(posted, "real Android notification posted for exact incident");
            main(() -> activity.finish());
            waitForIdleSync();
            ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
            AccessibilityServiceInfo info = getUiAutomation().getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS |
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            getUiAutomation().setServiceInfo(info);
            try (ParcelFileDescriptor ignored = getUiAutomation().executeShellCommand(
                    "cmd statusbar expand-notifications")) {
            }
            Thread.sleep(3000);
            capture("08-server-notification");
            check(route != null, "posted notification contains navigation PendingIntent");
            // Invoke the exact PendingIntent held by the posted notification. This tests app routing
            // independently of System UI's accessibility implementation on the API 37 preview image.
            getUiAutomation().adoptShellPermissionIdentity("android.permission.START_ACTIVITIES_FROM_BACKGROUND");
            try {
                Bundle options = null;
                if (Build.VERSION.SDK_INT >= 34) {
                    options = ActivityOptions.makeBasic()
                            .setPendingIntentBackgroundActivityStartMode(
                                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
                }
                route.send(c, 0, null, null, null, null, options);
            } finally {
                getUiAutomation().dropShellPermissionIdentity();
            }
            try (ParcelFileDescriptor ignored = getUiAutomation().executeShellCommand("cmd statusbar collapse")) {
            }
            activity = monitor.waitForActivityWithTimeout(15000);
            removeMonitor(monitor);
            check(activity != null, "notification cold-opens activity");
            waitForIdleSync();
            main(() -> {
                check(find(activity.getWindow().getDecorView(), testService) != null, "right incident opened directly");
                check(contains(activity.getWindow().getDecorView(), "ExceptionSource.java:321"),
                        "diagnosis includes exact stack frame");
                check(contains(activity.getWindow().getDecorView(), "Nguyên nhân cần kiểm tra"),
                        "cause and checklist visible in detail tree");
                check(find(activity.getWindow().getDecorView(), "DỰ ÁN · EAM") != null,
                        "notification opens correct project metadata");
                check(find(activity.getWindow().getDecorView(), "Người code: Dev tích hợp") != null,
                        "producer author displayed without AI inference");
                Incident cached = new MonitorStore(c).incident(incidentId);
                check(cached.lastOccurredAt == testOccurredAt && cached.lastReceivedAt > testOccurredAt,
                        "source time survives Android sync separately from receipt time");
            });
            capture("09-server-diagnosis");
            main(() -> {
                View done = find(activity.getWindow().getDecorView(), "✓  Đánh dấu đã xử lý");
                check(done != null, "completion action exists");
                done.performClick();
            });
            boolean completed = false;
            for (int n = 0; n < 60; n++) {
                for (Incident i : new ServerClient("http://10.0.2.2:8789", "demo-dev-key").fetch()) {
                    if (i.id.equals(incidentId) && i.status.equals("Đã xử lý")) {
                        completed = true;
                    }
                }
                if (completed) {
                    break;
                }
                Thread.sleep(250);
            }
            check(completed, "completion persisted on server");
            Thread.sleep(500);
            capture("10-server-completed");
            main(() -> {
                ((EditText) find(activity.getWindow().getDecorView(), "Tên người ghi chú")).setText("Dev E2E");
                ((EditText) find(activity.getWindow().getDecorView(), "Nội dung ghi chú")).setText(
                        "Đã đối chiếu request và bổ sung kiểm tra null");
                View save = find(activity.getWindow().getDecorView(), "Lưu ghi chú");
                check(save != null, "remote note action exists");
                save.performClick();
            });
            boolean noted = false;
            for (int n = 0; n < 60; n++) {
                for (Incident i : new ServerClient("http://10.0.2.2:8789", "demo-dev-key").fetch()) {
                    if (i.id.equals(incidentId)) {
                        for (Incident.ActivityEntry e : i.activity) {
                            if (e.actor.equals("Dev E2E") && e.text.contains("kiểm tra null")) {
                                noted = true;
                            }
                        }
                    }
                }
                if (noted) {
                    break;
                }
                Thread.sleep(250);
            }
            check(noted, "UI note persists on server");
            Thread.sleep(500);
            main(() -> {
                View note = find(activity.getWindow().getDecorView(), "Đã đối chiếu request và bổ sung kiểm tra null");
                check(note != null, "server note visible after confirmed response");
                note.requestRectangleOnScreen(new android.graphics.Rect(0, 0, note.getWidth(), note.getHeight()), true);
            });
            capture("13-server-notes");
            int beforeDemo = demoCount();
            main(() -> {
                View nav = find(activity.getWindow().getDecorView(), "Cảnh báo");
                while (nav != null && !nav.isClickable()) {
                    nav = nav.getParent() instanceof View ? (View) nav.getParent() : null;
                }
                check(nav != null, "alerts navigation");
                nav.performClick();
            });
            waitForIdleSync();
            main(() -> {
                View trigger = find(activity.getWindow().getDecorView(), "Tạo sự cố thử");
                check(trigger != null, "in-app demo trigger");
                trigger.performClick();
            });
            waitForIdleSync();
            Thread.sleep(300);
            AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            var options = root.findAccessibilityNodeInfosByText("NullPointerException · thanh toán");
            check(!options.isEmpty() && options.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK),
                    "select controlled NPE in demo dialog");
            for (int n = 0; n < 80 && demoCount() <= beforeDemo; n++) {
                Thread.sleep(250);
            }
            check(demoCount() == beforeDemo + 1, "app button enqueues exactly one simulated server event");
            Incident demo = null;
            for (int n = 0; n < 80 && demo == null; n++) {
                for (Incident i : new MonitorStore(c).incidents()) {
                    if (i.service.equals("demo-null-service") && i.project.equals("HRM") &&
                            i.remoteBaseUrl.equals("http://10.0.2.2:8789")) {
                        demo = i;
                    }
                }
                if (demo == null) {
                    Thread.sleep(250);
                }
            }
            check(demo != null && demo.simulated && demo.environment.equals("Test") && !demo.occurrenceTimes.isEmpty(),
                    "demo result synced with provenance and time");
            check(demo.project.equals("HRM"), "in-app demo uses selected project");
            var analytics = IncidentAnalytics.calculate(java.util.List.of(demo), System.currentTimeMillis(),
                    IncidentAnalytics.HOUR, "Tất cả", "Tất cả", "Tất cả", IncidentAnalytics.DEMO);
            // Host and emulator clocks can differ by a few seconds. Future timestamps are
            // intentionally excluded from charts until the device clock reaches them.
            for (int n = 0; n < 100 && analytics.total == 0; n++) {
                Thread.sleep(100);
                analytics = IncidentAnalytics.calculate(java.util.List.of(demo), System.currentTimeMillis(),
                        IncidentAnalytics.HOUR, "Tất cả", "Tất cả", "Tất cả", IncidentAnalytics.DEMO);
            }
            check(analytics.total >= 1 && analytics.groups == 1, "server demo appears in correct chart source");
            ok = true;
            result.putString("stream", "PASS: " + checks +
                    " end-to-end server / notification / diagnosis / completion / note / demo assertions.\n");
        } catch (Throwable error) {
            result.putString("stream", "FAIL after " + checks + ": " + android.util.Log.getStackTraceString(error));
        } finally {
            main(() -> {
                c.stopService(new Intent(c, ServerSyncService.class));
                if (activity != null) {
                    activity.finish();
                }
                for (Incident row : new MonitorStore(c).incidents()) {
                    if (row.remoteBaseUrl.equals("http://10.0.2.2:8789")) {
                        c.getSystemService(NotificationManager.class).cancel(row.id, 0);
                    }
                }
            });
            SystemClock.sleep(400);
            restore(app, appBefore);
            restore(server, configBefore);
        }
        finish(ok ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    private int demoCount() throws Exception {
        int count = 0;
        for (Incident i : new ServerClient("http://10.0.2.2:8789", "demo-dev-key").fetch()) {
            if (i.service.equals("demo-null-service") && i.simulated) {
                count += i.occurrences;
            }
        }
        return count;
    }

    private void postException() throws Exception {
        String raw = "java.lang.NullPointerException: payment is null\n at vn.ptdv.demo.ExceptionSource.processPayment(ExceptionSource.java:321)";
        JSONObject body = new JSONObject().put("eventId", UUID.randomUUID().toString()).put("service", testService)
                .put("project", "EAM").put("codeAuthor", "Dev tích hợp").put("sourceHost", "eam-test-01")
                .put("release", "test-build")
                .put("occurredAt", testOccurredAt).put("environment", "Test").put("log", raw);
        HttpURLConnection connection = (HttpURLConnection) new URL("http://10.0.2.2:8789/api/events").openConnection();
        try {
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Authorization", "Bearer demo-ingest-key");
            connection.setRequestProperty("Content-Type", "application/json");
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            check(connection.getResponseCode() == 202, "server accepted exception");
        } finally {
            connection.disconnect();
        }
    }

    private static void restore(SharedPreferences prefs, Map<String, ?> values) {
        SharedPreferences.Editor edit = prefs.edit().clear();
        for (Map.Entry<String, ?> e : values.entrySet()) {
            Object v = e.getValue();
            if (v instanceof String) {
                edit.putString(e.getKey(), (String) v);
            } else if (v instanceof Boolean) {
                edit.putBoolean(e.getKey(), (Boolean) v);
            } else if (v instanceof Long) {
                edit.putLong(e.getKey(), (Long) v);
            } else if (v instanceof Integer) {
                edit.putInt(e.getKey(), (Integer) v);
            }
        }
        edit.commit();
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
                View match = find(((ViewGroup) root).getChildAt(n), value);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }

    private boolean contains(View root, String value) {
        if (root instanceof TextView && ((TextView) root).getText().toString().contains(value)) {
            return true;
        }
        if (root instanceof ViewGroup) {
            for (int n = 0; n < ((ViewGroup) root).getChildCount(); n++) {
                if (contains(((ViewGroup) root).getChildAt(n), value)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void capture(String name) throws Exception {
        waitForIdleSync();
        Thread.sleep(600);
        Bitmap image = getUiAutomation().takeScreenshot();
        check(image != null, "screenshot " + name);
        File folder = new File(getTargetContext().getExternalFilesDir(null), "loglens-screenshots");
        folder.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(folder, name + ".png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        image.recycle();
    }
}
