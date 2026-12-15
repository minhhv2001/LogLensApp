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
 * Real HttpURLConnection against a local fixture, no backend/Firebase account required.
 */
public final class ApiContractTestRunner extends Instrumentation {
    private int checks;
    private Activity activity;

    private void check(boolean ok, String why) {
        checks++;
        if (!ok) {
            throw new AssertionError(why);
        }
    }

    private void main(Runnable r) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                r.run();
            } catch (Throwable t) {
                failure.set(t);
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
        SharedPreferences prefs = ServerConfig.prefs(c), app = c.getSharedPreferences("loglens_demo_v1", 0);
        Map<String, ?> before = prefs.getAll(), appBefore = app.getAll();
        Bundle result = new Bundle();
        boolean passed = false;
        try (Fixture server = new Fixture()) {
            String base = "http://127.0.0.1:" + server.port() + "/gateway";
            main(() -> {
                c.stopService(new Intent(c, ServerSyncService.class));
                ServerConfig.save(c, base, "test-token");
                prefs.edit().putBoolean("serverProjects", true).putBoolean("serverInbox", true)
                        .putBoolean("pushEnabled", false).apply();
            });
            ApiSettings settings = ApiSettings.load(c);
            check(settings.path("notes", "x/y").endsWith("x%2Fy/notes"), "path IDs are encoded");
            check(ServerConfig.validateUrl("https://example.com/loglens/").equals("https://example.com/loglens"),
                    "reverse proxy URL prefix");
            for (String bad : List.of("http://example.com", "https://example.com/path/../x",
                    "https://user:token@example.com", "https://example.com?token=abc")) {
                boolean rejected = false;
                try {
                    ServerConfig.validateUrl(bad);
                } catch (IllegalArgumentException expected) {
                    rejected = true;
                }
                check(rejected, "reject invalid URL");
            }
            ServerClient api = new ServerClient(c);
            api.health();
            check(true, "health valid");
            List<Incident> rows = api.fetch();
            check(rows.size() == 2 && rows.get(1).id.equals("api-two"), "cursor pagination fetched completely");
            check(rows.get(0).analysis.line == 128 && rows.get(0).project.equals("HRM"),
                    "metadata and source evidence decoded");
            check(api.projects().equals(List.of("HRM", "HOLA FOOD")), "project API normalized");
            check(api.get("api-one").remoteBaseUrl.equals(base), "detail bound to configured server");
            Incident done = api.update(rows.get(0), "Đã xử lý", "Dev HRM");
            check(done.status.equals("Đã xử lý"), "status response decoded");
            Incident note = api.note(done, "note-test", "Dev thử", "Đã kiểm tra");
            check(note.activity.size() == 1, "note response decoded from 201");
            api.registerDevice("fixture-device", "fixture-fcm-token");
            api.removeDevice("fixture-device");
            check(server.registered && server.removed, "device registration and DELETE accept 204");
            for (String key : List.of("bad", "rate", "redirect", "html")) {
                boolean failed = false;
                try {
                    new ServerClient(base, key).health();
                } catch (IOException expected) {
                    failed = true;
                }
                check(failed, "HTTP error/redirect/body rejected: " + key);
            }
            server.loopCursor = true;
            boolean loop = false;
            try {
                api.fetch();
            } catch (IOException expected) {
                loop = true;
            }
            check(loop, "repeated cursor rejected without partial success");
            server.loopCursor = false;
            main(() -> {
                MonitorStore store = new MonitorStore(c);
                MonitorStore.Alert a = new MonitorStore.Alert();
                a.id = "API:notification-one";
                a.remoteId = "notification-one";
                a.remoteBaseUrl = base;
                a.incidentId = "api-one";
                a.body = "test";
                a.recipient = "Dev HRM";
                a.createdAt = System.currentTimeMillis();
                store.upsertAlert(a);
                store.markRead(a);
            });
            server.failRead = true;
            boolean queued = false;
            try {
                ServerSync.flushReads(c, api);
            } catch (IOException expected) {
                queued = true;
            }
            check(queued && new MonitorStore(c).alerts().stream()
                            .anyMatch(a -> a.remoteId.equals("notification-one") && a.pendingRead),
                    "failed read acknowledgement stays queued");
            server.failRead = false;
            ServerSync.flushReads(c, api);
            waitForIdleSync();
            check(new MonitorStore(c).alerts().stream()
                            .noneMatch(a -> a.remoteId.equals("notification-one") && a.pendingRead),
                    "read outbox clears only after 204");
            ServerSync.Batch batch = ServerSync.fetch(c);
            main(() -> {
                ServerConfig.save(c, base, "replacement-token");
                check(ServerSync.apply(c, batch) == 0 && new MonitorStore(c).incident("api-one") == null,
                        "response from previous token cannot populate current cache");
                ServerConfig.save(c, base, "test-token");
            });
            main(() -> {
                ServerSync.apply(c, batch);
                MonitorStore store = new MonitorStore(c);
                check(store.incident("api-one") != null && store.incident("api-two") != null,
                        "batch applies complete incident cache");
                check(store.alerts().stream().filter(a -> a.incidentId.equals("api-one")).count() == 1,
                        "server inbox does not duplicate local generated alerts");
                check(store.alerts().stream().filter(a -> a.remoteId.equals("notification-one")).allMatch(a -> a.read),
                        "stale unread response cannot undo local read");
            });
            check(prefs.getString("projectsCache", "").contains("HOLA FOOD"), "projects cached for filters");
            IncidentNotifications.channels(c);
            prefs.edit().putBoolean("pushEnabled", true).putString("registeredBase", base).apply();
            Map<String, String> push = Map.of("type", "incident.created", "eventId", "fixture-push", "incidentId",
                    "cold-id");
            check(PushSupport.receive(c, push), "push router accepts valid data");
            check(!PushSupport.receive(c, push), "push event retry deduplicated");
            check(!PushSupport.receive(c,
                            Map.of("type", "incident.created", "eventId", "bad-push", "incidentId", "../bad")),
                    "push cannot select path traversal");
            prefs.edit().putBoolean("pushEnabled", false).apply();
            check(new MonitorStore(c).incident("cold-id") == null, "cold notification starts without cached detail");
            activity = startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(IncidentNotifications.EXTRA_INCIDENT, "cold-id")
                    .putExtra(IncidentNotifications.EXTRA_SERVER, base));
            boolean opened = false;
            for (int n = 0; n < 80 && !opened; n++) {
                AtomicReference<Boolean> visible = new AtomicReference<>(false);
                main(() -> visible.set(contains(activity.getWindow().getDecorView(), "DỰ ÁN · HRM")));
                opened = visible.get();
                if (!opened) {
                    Thread.sleep(100);
                }
            }
            check(opened && new MonitorStore(c).incident("cold-id") != null,
                    "notification fetches missing detail then opens diagnosis");
            check(server.authorizedHeaders && server.contractHeader, "Bearer and contract headers sent");
            if (server.failure != null) {
                throw new AssertionError(server.failure);
            }
            passed = true;
            result.putString("stream", "PASS: " + checks + " API contract / inbox / push routing assertions.\n");
        } catch (Throwable error) {
            result.putString("stream", "FAIL after " + checks + ": " + android.util.Log.getStackTraceString(error));
        } finally {
            main(() -> {
                if (activity != null) {
                    activity.finish();
                }
                c.stopService(new Intent(c, ServerSyncService.class));
                NotificationManager manager = c.getSystemService(NotificationManager.class);
                manager.cancel("cold-id", 0);
                manager.cancel("api-one", 0);
                manager.cancel("api-two", 0);
            });
            restore(prefs, before);
            restore(app, appBefore);
        }
        finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    private static void restore(SharedPreferences p, Map<String, ?> values) {
        SharedPreferences.Editor e = p.edit().clear();
        for (var v : values.entrySet()) {
            if (v.getValue() instanceof String) {
                e.putString(v.getKey(), (String) v.getValue());
            } else if (v.getValue() instanceof Boolean) {
                e.putBoolean(v.getKey(), (Boolean) v.getValue());
            } else if (v.getValue() instanceof Long) {
                e.putLong(v.getKey(), (Long) v.getValue());
            } else if (v.getValue() instanceof Integer) {
                e.putInt(v.getKey(), (Integer) v.getValue());
            }
        }
        e.commit();
    }

    private static boolean contains(View v, String s) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(s)) {
            return true;
        }
        if (v instanceof ViewGroup) {
            for (int n = 0; n < ((ViewGroup) v).getChildCount(); n++) {
                if (contains(((ViewGroup) v).getChildAt(n), s)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static final class Fixture implements AutoCloseable {
        private final ServerSocket socket = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
        volatile boolean loopCursor, failRead, registered, removed, authorizedHeaders, contractHeader;
        volatile Throwable failure;
        private final Thread thread;

        Fixture() throws Exception {
            thread = new Thread(() -> {
                while (!socket.isClosed()) {
                    try (Socket client = socket.accept()) {
                        respond(client);
                    } catch (Throwable error) {
                        if (!socket.isClosed()) {
                            failure = error;
                        }
                    }
                }
            }, "loglens-http-fixture");
            thread.setDaemon(true);
            thread.start();
        }

        int port() {
            return socket.getLocalPort();
        }

        private static String line(InputStream in) throws IOException {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            int n;
            while ((n = in.read()) >= 0 && n != '\n') {
                if (n != '\r') {
                    b.write(n);
                }
            }
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }

        private void respond(Socket client) throws Exception {
            client.setSoTimeout(5000);
            InputStream input = client.getInputStream();
            String[] request = line(input).split(" ");
            Map<String, String> headers = new HashMap<>();
            String header;
            while (!(header = line(input)).isEmpty()) {
                int split = header.indexOf(':');
                headers.put(header.substring(0, split).toLowerCase(Locale.ROOT), header.substring(split + 1).trim());
            }
            int length = Integer.parseInt(headers.getOrDefault("content-length", "0"));
            byte[] body = new byte[length];
            for (int offset = 0; offset < length; ) {
                int n = input.read(body, offset, length - offset);
                if (n < 0) {
                    throw new EOFException();
                }
                offset += n;
            }
            String path = request[1], method = request[0], auth = headers.getOrDefault("authorization", "");
            authorizedHeaders |= auth.equals("Bearer test-token");
            contractHeader |= headers.getOrDefault("x-loglens-contract", "").equals("1.0");
            int code = 200;
            Object result = new JSONObject();
            String extra = "";
            if (auth.equals("Bearer bad")) {
                code = 401;
            } else if (auth.equals("Bearer rate")) {
                code = 429;
            } else if (auth.equals("Bearer redirect")) {
                code = 302;
                extra = "Location: http://127.0.0.1:1/steal\r\n";
            } else if (auth.equals("Bearer html")) {
                result = "<html>not JSON</html>";
            } else if (path.equals("/gateway/")) {
                result = new JSONObject().put("status", "ok");
            } else if (path.startsWith("/gateway/projects")) {
                result = new JSONObject().put("projects", new JSONArray().put("hrm").put("HOLA FOOD"))
                        .put("nextCursor", JSONObject.NULL);
            } else if (path.startsWith("/gateway/incidents?")) {
                boolean second = path.contains("cursor=");
                result = new JSONObject().put("incidents",
                                new JSONArray().put(incident(second ? "api-two" : "api-one")))
                        .put("nextCursor", loopCursor || !second ? "next/page +" : JSONObject.NULL);
            } else if (path.equals("/gateway/notifications/notification-one/read")) {
                code = failRead ? 503 : 204;
            } else if (path.startsWith("/gateway/notifications?")) {
                result = new JSONObject().put("notifications", new JSONArray().put(new JSONObject()
                        .put("id", "notification-one").put("incidentId", "api-one").put("recipient", "Dev HRM")
                        .put("body", "API alert").put("createdAt", System.currentTimeMillis()).put("read", false)));
            } else if (path.equals("/gateway/devices") && method.equals("POST")) {
                registered = new JSONObject(new String(body, StandardCharsets.UTF_8)).getString("provider")
                        .equals("fcm");
                code = 204;
            } else if (path.equals("/gateway/devices/fixture-device") && method.equals("DELETE")) {
                removed = true;
                code = 204;
            } else if (path.endsWith("/status")) {
                JSONObject row = incident("api-one"), data = new JSONObject(new String(body, StandardCharsets.UTF_8));
                row.put("status", data.getString("status"));
                result = row;
            } else if (path.endsWith("/notes")) {
                JSONObject row = incident("api-one");
                row.put("activity", new JSONArray().put(
                        new JSONObject().put("id", "note-test").put("type", "NOTE").put("actor", "Dev thử")
                                .put("text", "Đã kiểm tra").put("at", System.currentTimeMillis())));
                result = row;
                code = 201;
            } else if (path.startsWith("/gateway/incidents/")) {
                result = incident(path.substring(path.lastIndexOf('/') + 1));
            } else {
                code = 404;
            }
            byte[] reply = code == 204 ? new byte[0] : result.toString().getBytes(StandardCharsets.UTF_8);
            OutputStream output = client.getOutputStream();
            output.write(("HTTP/1.1 " + code + " Result\r\nContent-Type: application/json\r\nContent-Length: " +
                    reply.length + "\r\nConnection: close\r\n" + extra + "\r\n").getBytes(StandardCharsets.UTF_8));
            output.write(reply);
            output.flush();
        }

        private JSONObject incident(String id) throws JSONException {
            Incident i = DemoData.incidents().get(0);
            i.id = id;
            i.project = "HRM";
            i.updatedAt = System.currentTimeMillis();
            return IncidentJson.encode(i);
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
