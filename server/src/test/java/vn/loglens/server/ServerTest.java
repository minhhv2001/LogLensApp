package vn.loglens.server;

import com.google.gson.*;

import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ServerTest {
    @TempDir
    Path folder;
    private LogLensServer server;
    private final HttpClient client = HttpClient.newHttpClient();
    private static final String LOG = "java.lang.NullPointerException: payment is null\n at vn.payment.Service.pay(Service.java:128)";

    @BeforeEach
    void start() throws Exception {
        server = new LogLensServer(0, folder.resolve("state.json"), "ingest", "dev",
                new Diagnosis("demo", "", "test", URI.create("http://127.0.0.1")));
        server.start();
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.close();
        }
    }

    HttpResponse<String> call(String method, String path, String key, Object data) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
                .timeout(Duration.ofSeconds(5)).header("Authorization", "Bearer " + key);
        builder.method(method, data == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(
                LogLensServer.JSON.toJson(data)));
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    Map<String, String> event(String id, String log) {
        return Map.of("eventId", id, "service", "payment", "environment", "Production", "log", log);
    }

    JsonObject waitDone(String id) throws Exception {
        for (int n = 0; n < 100; n++) {
            JsonObject job = JsonParser.parseString(call("GET", "/api/events/" + id, "ingest", null).body())
                    .getAsJsonObject();
            if (!job.get("status").getAsString().equals("QUEUED")) {
                assertEquals("DONE", job.get("status").getAsString());
                return job;
            }
            Thread.sleep(30);
        }
        throw new AssertionError("Worker timed out");
    }

    @Test
    void ingestDiagnoseResolveAndReopen() throws Exception {
        assertEquals(202, call("POST", "/api/events", "ingest", event("one", LOG)).statusCode());
        String id = waitDone("one").get("incidentId").getAsString();
        JsonObject item = JsonParser.parseString(call("GET", "/api/incidents/" + id, "dev", null).body())
                .getAsJsonObject();
        assertEquals(128, item.getAsJsonObject("analysis").get("line").getAsInt());
        assertEquals("pay", item.getAsJsonObject("analysis").get("method").getAsString());
        assertTrue(item.get("diagnosisEngine").getAsString().startsWith("Demo"));
        assertEquals(200, call("PATCH", "/api/incidents/" + id, "dev",
                Map.of("status", "Đã xử lý", "owner", "Dev Payment")).statusCode());
        call("POST", "/api/events", "ingest", event("two", LOG));
        waitDone("two");
        item = JsonParser.parseString(call("GET", "/api/incidents/" + id, "dev", null).body()).getAsJsonObject();
        assertEquals("Mới", item.get("status").getAsString());
        assertEquals(2, item.get("occurrences").getAsInt());
    }

    @Test
    void duplicateEventIsIdempotentAndDataSurvivesRestart() throws Exception {
        call("POST", "/api/events", "ingest", event("repeat", LOG));
        waitDone("repeat");
        assertEquals(200, call("POST", "/api/events", "ingest", event("repeat", LOG)).statusCode());
        server.close();
        server = new LogLensServer(0, folder.resolve("state.json"), "ingest", "dev",
                new Diagnosis("demo", "", "test", URI.create("http://localhost")));
        server.start();
        JsonArray items = JsonParser.parseString(call("GET", "/api/incidents", "dev", null).body()).getAsJsonObject()
                .getAsJsonArray("incidents");
        assertEquals(1, items.size());
        assertEquals(1, items.get(0).getAsJsonObject().get("occurrences").getAsInt());
        assertEquals(1, items.get(0).getAsJsonObject().getAsJsonArray("occurrenceTimes").size());
    }

    @Test
    void timestampsNotesAndHistoryAreDurableAndIdempotent() throws Exception {
        long before = System.currentTimeMillis();
        call("POST", "/api/events", "ingest", event("tracked", LOG));
        String id = waitDone("tracked").get("incidentId").getAsString();
        String path = "/api/incidents/" + id;
        JsonObject i = JsonParser.parseString(call("GET", path, "dev", null).body()).getAsJsonObject();
        long at = i.getAsJsonArray("occurrenceTimes").get(0).getAsLong();
        JsonObject disk = JsonParser.parseString(Files.readString(folder.resolve("state.json"))).getAsJsonObject();
        assertEquals(disk.getAsJsonObject("events").getAsJsonObject("tracked").get("receivedAt").getAsLong(), at);
        assertTrue(at >= before && at <= System.currentTimeMillis());
        var note = Map.of("noteId", "retry-safe", "actor", "Dev A", "text", "Kiểm tra password=private-note-value");
        assertEquals(401, call("POST", path + "/notes", "ingest", note).statusCode());
        assertEquals(400, call("POST", path + "/notes", "dev",
                Map.of("noteId", "empty", "actor", "Dev", "text", " ")).statusCode());
        assertEquals(200, call("POST", path + "/notes", "dev", note).statusCode());
        assertEquals(200, call("POST", path + "/notes", "dev", note).statusCode());
        var status = Map.of("status", "Đã xử lý", "owner", "Dev Order");
        call("POST", path + "/status", "dev", status);
        call("POST", path + "/status", "dev", status);
        assertFalse(Files.readString(folder.resolve("state.json")).contains("private-note-value"));
        server.close();
        server = new LogLensServer(0, folder.resolve("state.json"), "ingest", "dev",
                new Diagnosis("demo", "", "test", URI.create("http://localhost")));
        server.start();
        i = JsonParser.parseString(call("GET", path, "dev", null).body()).getAsJsonObject();
        assertEquals(2, i.getAsJsonArray("activity").size());
        assertEquals("Dev A", i.getAsJsonArray("activity").get(0).getAsJsonObject().get("actor").getAsString());
        assertTrue(
                i.getAsJsonArray("activity").get(1).getAsJsonObject().get("text").getAsString().contains("Dev Order"));
    }

    @Test
    void devCanGenerateControlledTestExceptionsOnlyInDemoMode() throws Exception {
        assertEquals(401, call("POST", "/api/demo/events", "ingest",
                Map.of("kind", "null", "eventId", "unauthorized")).statusCode());
        assertEquals(400, call("POST", "/api/demo/events", "dev",
                Map.of("kind", "arbitrary", "eventId", "bad-demo")).statusCode());
        for (String kind : List.of("null", "timeout", "pool")) {
            var data = Map.of("kind", kind, "eventId", "demo-" + kind);
            assertEquals(202, call("POST", "/api/demo/events", "dev", data).statusCode());
            String id = waitDone("demo-" + kind).get("incidentId").getAsString();
            JsonObject i = JsonParser.parseString(call("GET", "/api/incidents/" + id, "dev", null).body())
                    .getAsJsonObject();
            assertEquals("Test", i.get("environment").getAsString());
            assertTrue(i.get("simulated").getAsBoolean());
            assertEquals("vn.loglens.server.DemoExceptions",
                    i.getAsJsonObject("analysis").get("className").getAsString());
            assertEquals(200, call("POST", "/api/demo/events", "dev", data).statusCode());
        }
        server.close();
        server = new LogLensServer(0, folder.resolve("openai.json"), "ingest", "dev",
                new Diagnosis("openai", "local-test", "test", URI.create("http://127.0.0.1:1")));
        server.start();
        assertEquals(403,
                call("POST", "/api/demo/events", "dev", Map.of("kind", "null", "eventId", "disabled")).statusCode());
    }

    @Test
    void legacyAggregatesRemainWithoutInventedHistory() throws Exception {
        call("POST", "/api/events", "ingest", event("legacy", LOG));
        waitDone("legacy");
        server.close();
        JsonObject data = JsonParser.parseString(Files.readString(folder.resolve("state.json"))).getAsJsonObject();
        JsonObject old = data.getAsJsonArray("incidents").get(0).getAsJsonObject();
        old.remove("occurrenceTimes");
        old.remove("activity");
        old.remove("simulated");
        old.remove("project");
        old.remove("codeAuthor");
        old.addProperty("occurrences", 100);
        Files.writeString(folder.resolve("state.json"), data.toString());
        server = new LogLensServer(0, folder.resolve("state.json"), "ingest", "dev",
                new Diagnosis("demo", "", "test", URI.create("http://localhost")));
        server.start();
        call("POST", "/api/events", "ingest", event("new", LOG));
        String id = waitDone("new").get("incidentId").getAsString();
        JsonObject i = JsonParser.parseString(call("GET", "/api/incidents/" + id, "dev", null).body())
                .getAsJsonObject();
        assertEquals(101, i.get("occurrences").getAsInt());
        assertEquals(1, i.getAsJsonArray("occurrenceTimes").size());
        assertEquals("", i.get("project").getAsString());
        assertEquals("", i.get("codeAuthor").getAsString());
    }

    @Test
    void projectMetadataAndDelayedEventTimeFiltering() throws Exception {
        long sourceTime = System.currentTimeMillis() - 2 * 86400000L, before = System.currentTimeMillis();
        Map<String, Object> hrm = new HashMap<>(event("hrm-event", LOG));
        hrm.put("project", " hrm ");
        hrm.put("codeAuthor", "Nguyễn Văn A");
        hrm.put("sourceHost", "hrm-prod-01");
        hrm.put("release", "v1.2.0");
        hrm.put("occurredAt",
                java.time.Instant.ofEpochMilli(sourceTime).atOffset(java.time.ZoneOffset.ofHours(7)).toString());
        assertEquals(202, call("POST", "/api/events", "ingest", hrm).statusCode());
        String id = waitDone("hrm-event").get("incidentId").getAsString();
        Map<String, Object> kpi = new HashMap<>(event("kpi-event", LOG));
        kpi.put("project", "KPI");
        call("POST", "/api/events", "ingest", kpi);
        waitDone("kpi-event");
        JsonObject i = JsonParser.parseString(call("GET", "/api/incidents/" + id, "dev", null).body())
                .getAsJsonObject();
        assertEquals("HRM", i.get("project").getAsString());
        assertEquals("Nguyễn Văn A", i.get("codeAuthor").getAsString());
        assertEquals("PRODUCER", i.get("codeAuthorSource").getAsString());
        assertEquals("hrm-prod-01", i.get("sourceHost").getAsString());
        assertEquals("v1.2.0", i.get("release").getAsString());
        assertEquals(sourceTime, i.get("lastOccurredAt").getAsLong());
        assertTrue(i.get("lastReceivedAt").getAsLong() >= before);
        assertTrue(i.get("analysisDurationMs").getAsLong() >= 0);
        assertEquals(sourceTime, i.getAsJsonArray("occurrenceTimes").get(0).getAsLong());
        JsonArray rows = JsonParser.parseString(
                call("GET", "/api/incidents?project=hrm&from=" + (sourceTime - 1000) + "&to=" + (sourceTime + 1000),
                        "dev", null).body()).getAsJsonObject().getAsJsonArray("incidents");
        assertEquals(1, rows.size());
        assertEquals(id, rows.get(0).getAsJsonObject().get("id").getAsString());
        rows = JsonParser.parseString(call("GET", "/api/incidents?project=HRM&from=" + before, "dev", null).body())
                .getAsJsonObject().getAsJsonArray("incidents");
        assertEquals(0, rows.size(), "delayed logs do not become today's occurrences");
        hrm.put("eventId", "hrm-older");
        hrm.put("occurredAt", sourceTime - 86400000);
        hrm.put("codeAuthor", "Dev B");
        call("POST", "/api/events", "ingest", hrm);
        waitDone("hrm-older");
        server.close();
        server = new LogLensServer("0.0.0.0", 0, folder.resolve("state.json"), "ingest", "dev",
                new Diagnosis("demo", "", "test", URI.create("http://localhost")));
        server.start();
        rows = JsonParser.parseString(call("GET", "/api/incidents", "dev", null).body()).getAsJsonObject()
                .getAsJsonArray("incidents");
        assertEquals(2, rows.size(), "projects with same stack trace stay separate");
        i = JsonParser.parseString(call("GET", "/api/incidents/" + id, "dev", null).body()).getAsJsonObject();
        assertEquals(2, i.get("occurrences").getAsInt());
        assertEquals(sourceTime, i.get("lastEventAt").getAsLong());
        assertEquals("Dev B", i.get("codeAuthor").getAsString(), "metadata describes most recently received sample");
    }

    @Test
    void invalidMetadataAndTimeQueriesAreRejected() throws Exception {
        for (Map.Entry<String, Object> invalid : Map.<String, Object>of("occurredAt", "2026-12-10T09:00:00", "project",
                "A".repeat(81), "codeAuthor", 42, "sourceHost", "host\nnew-line").entrySet()) {
            Map<String, Object> bad = new HashMap<>(event("invalid-" + invalid.getKey(), LOG));
            bad.put(invalid.getKey(), invalid.getValue());
            assertEquals(400, call("POST", "/api/events", "ingest", bad).statusCode());
        }
        for (Object badTime : List.of(true, 1.5, -1, System.currentTimeMillis() + 86400000L)) {
            Map<String, Object> bad = new HashMap<>(event("invalid-time", LOG));
            bad.put("occurredAt", badTime);
            assertEquals(400, call("POST", "/api/events", "ingest", bad).statusCode());
        }
        assertEquals(400, call("GET", "/api/incidents?from=200&to=100", "dev", null).statusCode());
        assertEquals(400, call("GET", "/api/incidents?from=bad-date", "dev", null).statusCode());
        assertEquals(401, call("GET", "/api/incidents?project=HRM", "ingest", null).statusCode());
    }

    @Test
    void authorizationValidationAndRedaction() throws Exception {
        assertEquals(401, call("POST", "/api/events", "dev", event("wrong-key", LOG)).statusCode());
        assertEquals(401, call("GET", "/api/incidents", "ingest", null).statusCode());
        assertEquals(400, call("POST", "/api/events", "ingest", event("bad", "all fine")).statusCode());
        assertEquals(400, call("POST", "/api/events", "ingest", event("large", LOG + "a".repeat(262145))).statusCode());
        call("POST", "/api/events", "ingest", event("redact", LOG + "\npassword=private-value"));
        waitDone("redact");
        assertFalse(Files.readString(folder.resolve("state.json")).contains("private-value"));
        assertEquals(404, call("GET", "/api/incidents/missing", "dev", null).statusCode());
    }

    @Test
    void aiFallbackIsExplicit() {
        Diagnosis bad = new Diagnosis("openai", "test-only-key", "test", URI.create("http://127.0.0.1:1"));
        Diagnosis.Result result = bad.analyze(LOG);
        assertEquals("Quy tắc dự phòng", result.engine());
        assertEquals(128, result.analysis().line);
    }

    @Test
    void structuredAiChangesInterpretationButNotCodeEvidence() throws Exception {
        var fake = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var received = new java.util.concurrent.atomic.AtomicReference<String>();
        fake.createContext("/", x -> {
            received.set(new String(x.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            String content = LogLensServer.JSON.toJson(
                    Map.of("summary", "Diễn giải từ AI thử nghiệm", "cause", "Có thể dữ liệu thiếu", "steps",
                            List.of("Đối chiếu request", "Kiểm tra source")));
            byte[] reply = LogLensServer.JSON.toJson(
                            Map.of("choices", List.of(Map.of("finish_reason", "stop", "message", Map.of("content", content)))))
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, reply.length);
            x.getResponseBody().write(reply);
            x.close();
        });
        fake.start();
        try {
            var ai = new Diagnosis("openai", "local-test-key", "test-model",
                    URI.create("http://127.0.0.1:" + fake.getAddress().getPort()));
            var result = ai.analyze(LOG + "\npassword=sensitive-test-value");
            assertEquals("Diễn giải từ AI thử nghiệm", result.analysis().summary);
            assertEquals(128, result.analysis().line);
            assertEquals("vn.payment.Service", result.analysis().className);
            assertEquals("OpenAI · test-model", result.engine());
            assertFalse(received.get().contains("sensitive-test-value"));
            assertTrue(received.get().contains("json_schema"));
        } finally {
            fake.stop(0);
        }
    }
}
