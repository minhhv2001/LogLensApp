package vn.loglens.app;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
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
 * Runs against an isolated local HTTP fixture; never contacts the configured backend.
 */
public final class DashboardTestRunner extends Instrumentation {
    private Activity activity;
    private int checks;
    private boolean verifyLocalServer;

    @Override
    public void callActivityOnResume(Activity resumed) {
        super.callActivityOnResume(resumed);
        activity = resumed;
    }

    private Activity getStatisticsActivity() {
        return activity;
    }

    private void check(boolean ok, String why) {
        checks++;
        if (!ok) {
            throw new AssertionError(why);
        }
    }

    private void main(Runnable action) {
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                action.run();
            } catch (Throwable t) {
                error.set(t);
            }
        });
        if (error.get() != null) {
            throw new AssertionError(error.get());
        }
    }

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        verifyLocalServer = arguments != null && "true".equals(arguments.getString("verifyLocalServer"));
        start();
    }

    @Override
    public void onStart() {
        Context c = getTargetContext();
        SharedPreferences prefs = ServerConfig.prefs(c), cache = c.getSharedPreferences("loglens_live_v1",
                0), legacy = c.getSharedPreferences("loglens_demo_v1", 0);
        Map<String, ?> before = prefs.getAll(), cached = cache.getAll(), oldCache = legacy.getAll();
        Bundle result = new Bundle();
        boolean passed = false;
        try (Fixture server = new Fixture()) {
            main(() -> {
                c.stopService(new Intent(c, ServerSyncService.class));
                prefs.edit().clear().commit();
                cache.edit().clear().commit();
                legacy.edit().clear().commit();
            });
            check(new MonitorStore(c).incidents().isEmpty(), "fresh installation does not seed demo data");
            MonitorStore old = new MonitorStore(c, "loglens_demo_v1");
            old.seed();
            Incident real = DemoData.incidents().get(0);
            real.id = "legacy-real";
            real.remoteId = "legacy-real";
            real.remoteBaseUrl = "https://fixture.invalid";
            real.source = "Server nhận exception";
            real.simulated = false;
            old.upsertRemote(real, false);
            check(new MonitorStore(c).incidents().size() == 1 && new MonitorStore(c).incident("legacy-real") != null,
                    "migration retains real server records and excludes demo records");
            main(() -> {
                cache.edit().clear().commit();
                legacy.edit().clear().commit();
            });
            checkServerAnalysisCache(c);
            String base = "http://127.0.0.1:" + server.port();
            ServerConfig.save(c, base, "dashboard-fixture-token");
            ServerClient localWithoutToken = new ServerClient(base, "");
            check("LogLensBE".equals(localWithoutToken.connectionInfo().getString("application")),
                    "local server connection does not require a fabricated token");
            check(server.authorization.isEmpty(), "blank token omits Authorization header");
            ServerClient api = new ServerClient(c);
            DashboardData data = api.dashboard("HOLA FOOD", "STAGING", 100, 200);
            check(server.request.startsWith("GET /dashboard?") && server.request.contains("project=HOLA%20FOOD") &&
                            server.request.contains("environment=STAGING") && server.request.contains("from=100&to=200"),
                    "dashboard filters reach backend");
            check(data.total == 10 && data.fresh == 5 && data.processing == 3 && data.resolved == 2,
                    "server aggregates preserved");
            check(data.levels[0] == 2 && data.levels[4] == 1, "all severity buckets preserved");
            check(data.duplicateEvents == null, "missing duplicate count remains unavailable");
            check(data.trend.size() == 12 && data.projects.size() == 8 &&
                            data.priority.get(0).location.equals("vn.hrm.EmployeeService#save:81"),
                    "chart and priority metadata decoded");
            JSONObject body = server.body();
            body.remove("trend");
            body.remove("byProject");
            check(new DashboardData(body).trend == null, "missing chart remains unavailable");
            for (Object bad : new Object[]{-1, 1.5, "10", JSONObject.NULL}) {
                body = server.body();
                body.getJSONObject("summary").put("totalErrors", bad);
                boolean rejected = false;
                try {
                    new DashboardData(body);
                } catch (JSONException expected) {
                    rejected = true;
                }
                check(rejected, "invalid total rejected: " + bad);
            }
            body = server.body();
            body.getJSONObject("summary").put("resolvedErrors", 9);
            boolean rejected = false;
            try {
                new DashboardData(body);
            } catch (JSONException expected) {
                rejected = true;
            }
            check(rejected, "inconsistent counts rejected");
            for (int status : new int[]{401, 404, 500}) {
                server.status = status;
                boolean failed = false;
                try {
                    api.dashboard("Tất cả", "Tất cả", 100, 200);
                } catch (ServerClient.ApiException ex) {
                    failed = ex.status == status;
                }
                check(failed, "HTTP " + status + " not turned into empty stats");
            }
            server.status = 200;
            activity = startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("TỔNG LỖI TIẾP NHẬN");
            main(() -> {
                check(find(activity.getWindow().getDecorView(), "Đã phân tích: 8 / 10") != null,
                        "dashboard uses server totals");
                check(find(activity.getWindow().getDecorView(), "Chưa có thống kê từ server") != null,
                        "duplicates not fabricated");
                check(find(activity.getWindow().getDecorView(), "Phân tích") == null, "analysis tab removed");
            });
            checkListAndNotificationDetail(c, server, base);
            screenshot(c, "dashboard-connected.png");
            click("Thống kê");
            waitFor("Xu hướng lỗi");
            main(() -> {
                check(find(activity.getWindow().getDecorView(), "Cơ cấu mức độ") != null,
                        "separate statistics screen contains severity chart");
                check(find(activity.getWindow().getDecorView(), "Tiến độ xử lý") != null,
                        "statistics includes processing status");
                check(find(activity.getWindow().getDecorView(), "Phân bố theo dự án") != null,
                        "statistics includes project chart");
                check(find(activity.getWindow().getDecorView(), "20,0%") != null,
                        "resolution rate comes from server counts");
            });
            screenshot(c, "statistics-trend.png");
            main(() -> ((ScrollView) activity.findViewById(R.id.main_scroll)).scrollTo(0, 550));
            waitForIdleSync();
            Thread.sleep(180);
            screenshot(c, "statistics-severity.png");
            main(() -> ((ScrollView) activity.findViewById(R.id.main_scroll)).scrollTo(0,
                    ((ScrollView) activity.findViewById(R.id.main_scroll)).getChildAt(0).getHeight()));
            waitForIdleSync();
            Thread.sleep(180);
            screenshot(c, "statistics-projects.png");
            main(() -> activity.recreate());
            Thread.sleep(500);
            activity = getStatisticsActivity();
            waitFor("Xu hướng lỗi");
            check(true, "statistics tab survives recreation");
            click("Tổng quan");
            waitFor("TỔNG LỖI TIẾP NHẬN");
            main(() -> ((ScrollView) activity.findViewById(R.id.main_scroll)).scrollTo(0,
                    ((ScrollView) activity.findViewById(R.id.main_scroll)).getChildAt(0).getHeight()));
            waitForIdleSync();
            Thread.sleep(180);
            screenshot(c, "dashboard-charts-priority.png");
            main(() -> ((ScrollView) activity.findViewById(R.id.main_scroll)).fullScroll(View.FOCUS_UP));
            server.status = 500;
            click("Làm mới");
            waitFor("Đang hiển thị lần tải thành công trước; số liệu có thể đã thay đổi.");
            main(() -> check(find(activity.getWindow().getDecorView(), "Đã phân tích: 8 / 10") != null,
                    "refresh failure preserves explicitly stale server result"));
            server.status = 401;
            click("Thử lại");
            waitFor("Token hết hạn hoặc không hợp lệ (401)");
            main(() -> check(find(activity.getWindow().getDecorView(), "TỔNG LỖI TIẾP NHẬN") == null,
                    "revoked authentication clears previous server counts"));
            server.status = 200;
            server.empty = true;
            click("Thử lại");
            waitFor("Không có lỗi trong bộ lọc này");
            main(() -> check(find(activity.getWindow().getDecorView(), "Đã phân tích: 0 / 0") != null,
                    "zero state comes only from successful response"));
            click("Tất cả →");
            waitFor("Sự cố hệ thống");
            check(true, "all action opens incidents");
            main(() -> {
                activity.finish();
                activity = null;
                prefs.edit().clear().putBoolean("configured", false).commit();
            });
            activity = startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("Kết nối server để bắt đầu");
            click("Thống kê");
            waitFor("Xu hướng lỗi");
            main(() -> check(find(activity.getWindow().getDecorView(), "Chờ số liệu từ server") != null,
                    "statistics retains empty charts without fabricated data"));
            click("Tổng quan");
            main(() -> check(find(activity.getWindow().getDecorView(), "TỔNG LỖI TIẾP NHẬN") == null,
                    "unconfigured app hides numeric stats"));
            screenshot(c, "dashboard-unconfigured.png");
            main(() -> {
                activity.finish();
                activity = null;
                ServerConfig.save(c, base, "dashboard-fixture-token");
            });
            server.status = 404;
            activity = startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitFor("Server đã kết nối, API dashboard chưa được triển khai (404).");
            main(() -> check(find(activity.getWindow().getDecorView(), "TỔNG LỖI TIẾP NHẬN") == null,
                    "missing endpoint does not display zero"));
            if (verifyLocalServer) {
                ApiSettings defaults = ApiSettings.load(c);
                check(defaults.autoConnect && defaults.baseUrl.equals("http://10.0.2.2:1703/loglens/api"),
                        "localhost defaults resolve to host PC from emulator");
                JSONObject actual = new ServerClient(defaults.baseUrl, "").connectionInfo();
                check("LogLensBE".equals(actual.getString("application")),
                        "real local LogLensBE responds over Android network");
                check(!actual.getString("version").isEmpty(),
                        "real backend version received without database endpoints");
            }
            result.putString("stream", "Dashboard checks passed: " + checks + "\n");
            passed = true;
        } catch (Throwable error) {
            result.putString("stream", android.util.Log.getStackTraceString(error));
        } finally {
            main(() -> {
                if (activity != null) {
                    activity.finish();
                }
                restore(prefs, before);
                restore(cache, cached);
                restore(legacy, oldCache);
            });
        }
        finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    private void checkListAndNotificationDetail(Context c, Fixture server, String base) throws Exception {
        click("Sự cố");
        waitFor("Bản xem trước lỗi HRM");
        int before = server.detailRequests;
        click("Bản xem trước lỗi HRM");
        waitFor("Chẩn đoán AI đầy đủ cho lỗi HRM");
        main(() -> {
            check(find(activity.getWindow().getDecorView(), "AI phân tích: GEMINI · fixture-ai-model") != null,
                    "list opens full AI result with model metadata");
            check(find(activity.getWindow().getDecorView(),
                            "com.imedia.hrm.EmployeeService.save(EmployeeService.java:128)") != null,
                    "detail includes source class, method and line");
        });
        check(server.detailRequests > before, "list selection fetches detail rather than rendering the preview");
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getUiAutomation().grantRuntimePermission(c.getPackageName(),
                    android.Manifest.permission.POST_NOTIFICATIONS);
        }
        main(() -> IncidentNotifications.pending(c, "25", base));
        android.app.PendingIntent tap = null;
        long deadline = System.currentTimeMillis() + 5000;
        while (tap == null && System.currentTimeMillis() < deadline) {
            for (android.service.notification.StatusBarNotification n : c.getSystemService(
                    android.app.NotificationManager.class).getActiveNotifications()) {
                if ("25".equals(n.getTag())) {
                    tap = n.getNotification().contentIntent;
                }
            }
            if (tap == null) {
                Thread.sleep(80);
            }
        }
        check(tap != null, "notification contains a real detail PendingIntent");
        before = server.detailRequests;
        tap.send();
        deadline = System.currentTimeMillis() + 10000;
        while (server.detailRequests <= before && System.currentTimeMillis() < deadline) {
            Thread.sleep(80);
        }
        check(server.detailRequests > before, "tapping notification fetches the same log even if detail is cached");
        boolean active = true;
        deadline = System.currentTimeMillis() + 10000;
        while (active && System.currentTimeMillis() < deadline) {
            active = false;
            for (android.service.notification.StatusBarNotification n : c.getSystemService(
                    android.app.NotificationManager.class).getActiveNotifications()) {
                if ("25".equals(n.getTag())) {
                    active = true;
                }
            }
            if (active) {
                Thread.sleep(80);
            }
        }
        check(!active, "notification is dismissed after successful detail load");
        waitFor("Chẩn đoán AI đầy đủ cho lỗi HRM");
        main(() -> {
            check(find(activity.getWindow().getDecorView(), "AI phân tích: GEMINI · fixture-ai-model") != null,
                    "notification opens AI result instead of the code author's profile");
        });
        Incident cached = new MonitorStore(c).incident("25");
        check(cached != null && !cached.previewOnly && "fixture-ai-model".equals(cached.analysisModel),
                "full detail and model survive cache roundtrip");
        click("←  Quay lại");
        click("Tổng quan");
        waitFor("TỔNG LỖI TIẾP NHẬN");
    }

    private void checkServerAnalysisCache(Context c) throws Exception {
        String namespace = "loglens-analysis-contract-fixture";
        c.getSharedPreferences(namespace, 0).edit().clear().commit();
        try {
            long now = System.currentTimeMillis();
            JSONObject row = new JSONObject().put("id", "read-30").put("project", "HRM").put("service", "Lưu hồ sơ")
                    .put("environment", "Production").put("owner", "").put("status", "Mới")
                    .put("source", "Server nhận exception")
                    .put("firstSeen", now).put("lastSeen", now).put("updatedAt", now).put("occurrences", 1)
                    .put("log", "java.lang.NullPointerException")
                    .put("previewOnly", true).put("diagnosisEngine", "PENDING").put("analysis",
                            new JSONObject().put("summary", "Đang chờ AI").put("cause", "Chưa có kết quả")
                                    .put("steps", new JSONArray().put("Đang chờ")).put("severity", "UNKNOWN"));
            Incident pending = IncidentJson.decode(row);
            pending.remoteId = pending.id;
            pending.remoteBaseUrl = "https://fixture.invalid";
            MonitorStore cache = new MonitorStore(c, namespace);
            check(!cache.upsertRemote(pending), "pending analysis does not emit a notification");
            check("Chưa phân loại".equals(pending.analysis.severity),
                    "pending severity is not guessed by the offline analyzer");
            row.put("updatedAt", now + 1).put("diagnosisEngine", "AI · GEMINI");
            row.getJSONObject("analysis").put("severity", "HIGH").put("summary", "Kết quả thực từ server");
            Incident ready = IncidentJson.decode(row);
            ready.remoteId = ready.id;
            ready.remoteBaseUrl = pending.remoteBaseUrl;
            check(cache.upsertRemote(ready), "AI completion emits a notification even when occurrence count stays one");
            row.put("previewOnly", false)
                    .put("log", "java.lang.NullPointerException\n at com.hrm.Employee.save(Employee.java:128)")
                    .put("codeLocation", new JSONObject().put("className", "com.hrm.Employee").put("method", "save")
                            .put("file", "Employee.java").put("line", 128));
            Incident full = IncidentJson.decode(row);
            full.remoteId = full.id;
            full.remoteBaseUrl = pending.remoteBaseUrl;
            check(!cache.upsertRemote(full), "detail upgrade does not notify a second time");
            Incident stored = new MonitorStore(c, namespace).incident(full.id);
            check(!stored.previewOnly && stored.analysis.log.contains("Employee.java:128"),
                    "full CLOB replaces preview at same sync version");
            check("Cao".equals(stored.analysis.severity) && stored.analysis.line == 128,
                    "server severity and source location survive cache roundtrip");
        } finally {
            c.getSharedPreferences(namespace, 0).edit().clear().commit();
        }
    }

    private void screenshot(Context c, String name) throws Exception {
        android.graphics.Bitmap image = getUiAutomation().takeScreenshot();
        try (OutputStream out = new FileOutputStream(new File(c.getExternalFilesDir(null), name))) {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
        image.recycle();
    }

    private void waitFor(String text) throws Exception {
        long end = System.currentTimeMillis() + 12000;
        while (System.currentTimeMillis() < end) {
            AtomicReference<Boolean> found = new AtomicReference<>(false);
            main(() -> found.set(find(activity.getWindow().getDecorView(), text) != null));
            if (found.get()) {
                return;
            }
            Thread.sleep(80);
        }
        throw new AssertionError("Missing UI: " + text);
    }

    private void click(String text) {
        main(() -> {
            View view = find(activity.getWindow().getDecorView(), text);
            check(view != null, "action exists: " + text);
            while (!view.isClickable() && view.getParent() instanceof View) {
                view = (View) view.getParent();
            }
            view.performClick();
        });
    }

    private View find(View view, String value) {
        if (view instanceof TextView && ((TextView) view).getText().toString().equals(value)) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int n = 0; n < g.getChildCount(); n++) {
                View found = find(g.getChildAt(n), value);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void restore(SharedPreferences prefs, Map<String, ?> values) {
        SharedPreferences.Editor e = prefs.edit().clear();
        for (Map.Entry<String, ?> row : values.entrySet()) {
            Object v = row.getValue();
            String k = row.getKey();
            if (v instanceof String) {
                e.putString(k, (String) v);
            } else if (v instanceof Long) {
                e.putLong(k, (Long) v);
            } else if (v instanceof Integer) {
                e.putInt(k, (Integer) v);
            } else if (v instanceof Boolean) {
                e.putBoolean(k, (Boolean) v);
            } else if (v instanceof Float) {
                e.putFloat(k, (Float) v);
            }
        }
        e.commit();
    }

    private static final class Fixture implements AutoCloseable {
        final ServerSocket socket = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        volatile String request = "", authorization = "";
        volatile int status = 200, detailRequests;
        volatile boolean empty;
        final Thread worker;

        Fixture() throws IOException {
            worker = new Thread(() -> {
                while (!socket.isClosed()) {
                    try (Socket client = socket.accept()) {
                        client.setSoTimeout(3000);
                        BufferedReader reader = new BufferedReader(
                                new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                        request = reader.readLine();
                        String line;
                        authorization = "";
                        while ((line = reader.readLine()) != null && !line.isEmpty()) {
                            if (line.toLowerCase(Locale.ROOT).startsWith("authorization:")) {
                                authorization = line.substring(line.indexOf(':') + 1).trim();
                            }
                        }
                        String path = request.split(" ")[1];
                        boolean root = "/".equals(path);
                        JSONObject payload;
                        if (root) {
                            payload = new JSONObject().put("application", "LogLensBE").put("version", "1.0.0");
                        } else if (path.startsWith("/incidents?")) {
                            payload = new JSONObject().put("incidents",
                                            empty ? new JSONArray() : new JSONArray().put(incident(true)))
                                    .put("nextCursor", JSONObject.NULL);
                        } else if ("/incidents/25".equals(path)) {
                            detailRequests++;
                            payload = incident(false);
                        } else {
                            payload = body();
                        }
                        byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                        OutputStream out = client.getOutputStream();
                        out.write(("HTTP/1.1 " + (root ? 200 : status) +
                                " Test\r\nContent-Type: application/json\r\nContent-Length: " + bytes.length +
                                "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                        out.write(bytes);
                        out.flush();
                    } catch (Exception ignored) {
                    }
                }
            }, "dashboard-fixture");
            worker.start();
        }

        JSONObject incident(boolean preview) throws JSONException {
            long at = 1700000000000L;
            Incident i = new Incident();
            i.id = "25";
            i.project = "HRM";
            i.service = "Lưu hồ sơ";
            i.environment = "Production";
            i.owner = "";
            i.status = "Mới";
            i.source = "Server nhận exception";
            i.codeAuthor = "Người viết chức năng";
            i.codeAuthorSource = "PRODUCER";
            i.firstSeen = i.lastSeen = i.lastOccurredAt = i.lastReceivedAt = i.lastEventAt = at;
            i.updatedAt = at + 1000;
            i.occurrences = 1;
            i.analysis = LogAnalyzer.analyze(
                    "java.lang.NullPointerException: employee is null\n at com.imedia.hrm.EmployeeService.save(EmployeeService.java:128)");
            i.analysis.summary = preview ? "Bản xem trước lỗi HRM" : "Chẩn đoán AI đầy đủ cho lỗi HRM";
            i.analysis.cause = "employee có thể null";
            i.analysis.steps.clear();
            i.analysis.steps.add("Kiểm tra dữ liệu trước khi lưu");
            i.previewOnly = preview;
            i.diagnosisEngine = "AI · GEMINI";
            i.analysisStatus = "SUCCEEDED";
            i.analysisProvider = preview ? "" : "GEMINI";
            i.analysisModel = preview ? "" : "fixture-ai-model";
            i.analyzedAt = preview ? 0 : at + 1000;
            i.analysisDurationMs = 1200;
            JSONObject row = IncidentJson.encode(i);
            row.getJSONObject("analysis").put("severity", "HIGH");
            if (preview) {
                row.put("log", "java.lang.NullPointerException");
                row.remove("codeLocation");
            }
            return row;
        }

        int port() {
            return socket.getLocalPort();
        }

        JSONObject body() throws JSONException {
            long now = System.currentTimeMillis();
            JSONObject s = new JSONObject();
            String[] keys = {"totalErrors", "analyzedErrors", "newErrors", "inProgressErrors", "resolvedErrors", "criticalErrors", "highErrors", "mediumErrors", "lowErrors", "unclassifiedErrors"};
            int[] values = {10, 8, 5, 3, 2, 2, 3, 3, 1, 1};
            for (int n = 0; n < keys.length; n++) {
                s.put(keys[n], empty ? 0 : values[n]);
            }
            JSONArray priority = new JSONArray();
            if (!empty) {
                priority.put(
                        new JSONObject().put("id", "priority-1").put("project", "HRM").put("environment", "PRODUCTION")
                                .put("summary", "Không thể lưu hồ sơ nhân viên").put("severity", "CRITICAL")
                                .put("status", "NEW").put("occurredAt", now).put("className", "vn.hrm.EmployeeService")
                                .put("methodName", "save").put("lineNumber", 81));
            }
            JSONArray trend = new JSONArray(), projects = new JSONArray();
            if (!empty) {
                int[] counts = {0, 1, 0, 2, 1, 0, 1, 2, 0, 1, 0, 2};
                for (int n = 0; n < counts.length; n++) {
                    trend.put(new JSONObject().put("label", String.format(Locale.ROOT, "%02d:00", n * 2))
                            .put("count", counts[n]));
                }
                String[] names = {"HRM", "KPI", "AOM", "EAM", "GPG", "HOLA FOOD", "TOPUP", "FINANCEL"};
                int[] totals = {4, 2, 1, 1, 1, 1, 0, 0};
                for (int n = 0; n < names.length; n++) {
                    projects.put(new JSONObject().put("project", names[n]).put("count", totals[n]));
                }
            }
            return new JSONObject().put("summary", s).put("priority", priority).put("trend", trend)
                    .put("byProject", projects);
        }

        @Override
        public void close() throws IOException {
            socket.close();
            try {
                worker.join(3000);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
