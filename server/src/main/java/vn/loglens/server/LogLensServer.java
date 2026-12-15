package vn.loglens.server;

import com.google.gson.*;
import com.sun.net.httpserver.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

import vn.loglens.app.monitor.*;

/**
 * Small local demo backend, with durable accepted events and a bounded diagnosis worker.
 */
public final class LogLensServer implements AutoCloseable {
    public static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();

    static final class Event {
        String eventId, service, environment, log, incidentId = "", status = "QUEUED";
        String project = "", codeAuthor = "", sourceHost = "", release = "";
        long receivedAt, occurredAt;
        boolean simulated;
    }

    static final class State {
        List<Incident> incidents = new ArrayList<>();
        Map<String, Event> events = new LinkedHashMap<>();
    }

    private final HttpServer http;
    private final ExecutorService requests = Executors.newFixedThreadPool(
            4), worker = Executors.newSingleThreadExecutor();
    private final Semaphore capacity = new Semaphore(128);
    private final Path file;
    private final String ingestKey, devKey;
    private final Diagnosis diagnosis;
    private State state;

    public LogLensServer(int port, Path file, String ingestKey, String devKey, Diagnosis diagnosis) throws IOException {
        this("127.0.0.1", port, file, ingestKey, devKey, diagnosis);
    }

    public LogLensServer(String bindHost, int port, Path file, String ingestKey, String devKey,
            Diagnosis diagnosis) throws IOException {
        if (ingestKey.isBlank() || devKey.isBlank() || ingestKey.equals(devKey)) {
            throw new IllegalArgumentException("Use two distinct access keys");
        }
        this.file = file.toAbsolutePath();
        this.ingestKey = ingestKey;
        this.devKey = devKey;
        this.diagnosis = diagnosis;
        state = Files.exists(this.file) ? JSON.fromJson(Files.readString(this.file), State.class) : new State();
        if (state == null || state.events == null || state.incidents == null) {
            throw new IOException("Invalid server data; not overwriting it");
        }
        http = HttpServer.create(new InetSocketAddress(InetAddress.getByName(bindHost), port), 32);
        http.createContext("/api/", this::handle);
        http.setExecutor(requests);
        for (Event event : new ArrayList<>(state.events.values())) {
            if (event.status.equals("QUEUED")) {
                if (!capacity.tryAcquire()) {
                    throw new IOException("Too many pending events in server data");
                }
                schedule(event.eventId);
            }
        }
    }

    public void start() {
        http.start();
    }

    public int port() {
        return http.getAddress().getPort();
    }

    private synchronized <T> T transaction(Function<State, T> action) throws IOException {
        State next = JSON.fromJson(JSON.toJson(state), State.class);
        T value = action.apply(next);
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "loglens-", ".tmp");
        try {
            Files.writeString(temporary, JSON.toJson(next), StandardCharsets.UTF_8);
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        state = next;
        return value;
    }

    private synchronized String snapshot(Object value) {
        return JSON.toJson(value);
    }

    private boolean authorized(HttpExchange exchange, String key) {
        String value = exchange.getRequestHeaders().getFirst("Authorization");
        return value != null && MessageDigest.isEqual(value.getBytes(StandardCharsets.UTF_8),
                ("Bearer " + key).getBytes(StandardCharsets.UTF_8));
    }

    private void handle(HttpExchange x) throws IOException {
        try {
            String path = x.getRequestURI().getPath(), method = x.getRequestMethod();
            boolean producer = path.equals("/api/events") || path.startsWith("/api/events/");
            if (!authorized(x, producer ? ingestKey : devKey)) {
                send(x, 401, Map.of("error", "Unauthorized"));
                return;
            }
            if (path.equals("/api/health") && method.equals("GET")) {
                send(x, 200, Map.of("status", "ok"));
                return;
            }
            if (path.equals("/api/demo/events") && method.equals("POST")) {
                if (!diagnosis.isDemo()) {
                    send(x, 403, Map.of("error", "Demo events require AI_MODE=demo"));
                    return;
                }
                JsonObject body = body(x);
                String kind = required(body, "kind", 20);
                Event event = new Event();
                event.eventId = required(body, "eventId", 100);
                event.service = "demo-" + kind + "-service";
                event.environment = "Test";
                event.simulated = true;
                event.project = ProjectCatalog.normalize(optional(body, "project", 80));
                event.codeAuthor = "Dev mẫu";
                event.sourceHost = "loglens-demo-server";
                event.log = DemoExceptions.capture(kind);
                accept(x, event);
                return;
            }
            if (path.equals("/api/events") && method.equals("POST")) {
                ingest(x);
                return;
            }
            if (path.startsWith("/api/events/") && method.equals("GET")) {
                Event e;
                synchronized (this) {
                    e = state.events.get(path.substring(12));
                }
                if (e == null) {
                    send(x, 404, Map.of("error", "Event not found"));
                    return;
                }
                send(x, 200, Map.of("eventId", e.eventId, "status", e.status, "incidentId", e.incidentId));
                return;
            }
            if (path.equals("/api/incidents") && method.equals("GET")) {
                Map<String, String> query = query(x);
                String project = ProjectCatalog.normalize(query.getOrDefault("project", ""));
                long from = query.containsKey("from") ? timestamp(query.get("from")) : 0;
                long to = query.containsKey("to") ? timestamp(query.get("to")) : Long.MAX_VALUE;
                if (from > to) {
                    throw new IllegalArgumentException("Invalid range");
                }
                synchronized (this) {
                    send(x, 200, Map.of("incidents", state.incidents.stream()
                            .filter(i -> project.isEmpty() || ProjectCatalog.display(i).equals(project) ||
                                    (project.equals(ProjectCatalog.normalize(ProjectCatalog.UNKNOWN)) &&
                                            ProjectCatalog.normalize(i.project).isEmpty()))
                            .filter(i -> (!query.containsKey("from") && !query.containsKey("to")) ||
                                    ProjectCatalog.inRange(i, from, to)).toList()));
                }
                return;
            }
            if (path.startsWith("/api/incidents/")) {
                boolean statusRoute = path.endsWith("/status"), noteRoute = path.endsWith("/notes");
                String id = statusRoute ? path.substring(15, path.length() - 7) : noteRoute ? path.substring(15,
                        path.length() - 6) : path.substring(15);
                if (noteRoute && method.equals("POST")) {
                    JsonObject body = body(x);
                    String noteId = required(body, "noteId", 100), actor = required(body, "actor", 80), text = required(
                            body, "text", 2000);
                    Incident changed = transaction(next -> {
                        Incident i = next.incidents.stream().filter(row -> row.id.equals(id)).findFirst()
                                .orElseThrow(NoSuchElementException::new);
                        IncidentTracking.entry(i, "note:" + noteId, "NOTE", actor, text, System.currentTimeMillis());
                        return i;
                    });
                    send(x, 200, changed);
                    return;
                }
                if (method.equals("GET")) {
                    synchronized (this) {
                        Incident found = state.incidents.stream().filter(i -> i.id.equals(id)).findFirst().orElse(null);
                        if (found == null) {
                            send(x, 404, Map.of("error", "Incident not found"));
                        } else {
                            send(x, 200, found);
                        }
                    }
                    return;
                }
                if ((!noteRoute && method.equals("PATCH")) || (statusRoute && method.equals("POST"))) {
                    JsonObject body = body(x);
                    String status = required(body, "status", 30), owner = required(body, "owner", 80);
                    if (!List.of("Mới", "Đang xử lý", "Đã xử lý").contains(status)) {
                        throw new IllegalArgumentException("Invalid status");
                    }
                    Incident changed = transaction(next -> {
                        Incident i = next.incidents.stream().filter(row -> row.id.equals(id)).findFirst()
                                .orElseThrow(() -> new NoSuchElementException("Incident not found"));
                        IncidentTracking.update(i, status, owner, "Dev qua API", System.currentTimeMillis());
                        return i;
                    });
                    send(x, 200, changed);
                    return;
                }
            }
            send(x, 404, Map.of("error", "Not found"));
        } catch (NoSuchElementException error) {
            send(x, 404, Map.of("error", "Not found"));
        } catch (IllegalArgumentException error) {
            send(x, 400, Map.of("error", "Invalid event, JSON or parameters"));
        } catch (Exception error) {
            send(x, 503, Map.of("error", "Server could not complete operation; retry later"));
        } finally {
            x.close();
        }
    }

    private void ingest(HttpExchange x) throws IOException {
        JsonObject body = body(x);
        Event event = new Event();
        event.eventId = required(body, "eventId", 100);
        event.service = required(body, "service", 80);
        event.environment = required(body, "environment", 20);
        event.log = required(body, "log", 262144);
        if (!List.of("Test", "Production").contains(event.environment)) {
            throw new IllegalArgumentException("Invalid environment");
        }
        event.log = LogAnalyzer.redact(event.log);
        if (!LogAnalyzer.analyze(event.log).recognized) {
            throw new IllegalArgumentException("Missing Java exception");
        }
        event.project = ProjectCatalog.normalize(optional(body, "project", 80));
        event.codeAuthor = LogAnalyzer.redact(optional(body, "codeAuthor", 80));
        event.sourceHost = LogAnalyzer.redact(optional(body, "sourceHost", 160));
        if (event.sourceHost.isEmpty()) {
            event.sourceHost = x.getRemoteAddress().getAddress().getHostAddress();
        }
        event.release = LogAnalyzer.redact(optional(body, "release", 100));
        if (body.has("occurredAt")) {
            JsonElement value = body.get("occurredAt");
            if (!value.isJsonPrimitive()) {
                throw new IllegalArgumentException("occurredAt");
            }
            if (value.getAsJsonPrimitive().isNumber()) {
                try {
                    event.occurredAt = value.getAsBigDecimal().longValueExact();
                } catch (ArithmeticException error) {
                    throw new IllegalArgumentException("occurredAt");
                }
            } else if (value.getAsJsonPrimitive().isString()) {
                event.occurredAt = timestamp(value.getAsString());
            } else {
                throw new IllegalArgumentException("occurredAt");
            }
            if (event.occurredAt <= 0 || event.occurredAt > System.currentTimeMillis() + 300000) {
                throw new IllegalArgumentException("occurredAt");
            }
        }
        if (body.has("simulated")) {
            if (!body.get("simulated").isJsonPrimitive() || !body.get("simulated").getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("simulated");
            }
            event.simulated = body.get("simulated").getAsBoolean();
        }
        accept(x, event);
    }

    private void accept(HttpExchange x, Event event) throws IOException {
        event.receivedAt = System.currentTimeMillis();
        synchronized (this) {
            Event old = state.events.get(event.eventId);
            if (old != null) {
                send(x, 200, Map.of("eventId", old.eventId, "status", old.status, "incidentId", old.incidentId));
                return;
            }
            if (!capacity.tryAcquire()) {
                send(x, 503, Map.of("error", "Diagnosis queue full; retry with same eventId"));
                return;
            }
            try {
                transaction(next -> {
                    next.events.put(event.eventId, event);
                    return null;
                });
            } catch (IOException error) {
                capacity.release();
                throw error;
            }
        }
        schedule(event.eventId);
        send(x, 202, Map.of("eventId", event.eventId, "status", "QUEUED"));
    }

    private void schedule(String eventId) {
        worker.submit(() -> {
            try {
                Event event;
                synchronized (this) {
                    event = state.events.get(eventId);
                }
                long started = System.nanoTime();
                Diagnosis.Result result = diagnosis.analyze(event.log);
                long duration = Math.max(0, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
                transaction(next -> {
                    Incident i = next.incidents.stream().filter(row -> row.service.equals(event.service)
                            && ProjectCatalog.normalize(row.project).equals(ProjectCatalog.normalize(event.project))
                            && row.simulated == event.simulated && row.environment.equals(event.environment) &&
                            row.analysis.fingerprint.equals(result.analysis().fingerprint)).findFirst().orElse(null);
                    long now = System.currentTimeMillis();
                    long at = event.receivedAt; // Legacy queued records without timestamps remain unknown.
                    long eventTime = event.occurredAt > 0 ? event.occurredAt : at;
                    if (i == null) {
                        if (next.incidents.size() >= 200) {
                            throw new IllegalStateException("Demo storage full");
                        }
                        i = new Incident();
                        i.id = "SRV-" + UUID.randomUUID();
                        i.remoteId = i.id;
                        i.service = event.service;
                        i.environment = event.environment;
                        i.owner = team(event.service);
                        i.status = "Mới";
                        i.firstSeen = at > 0 ? at : now;
                        i.simulated = event.simulated;
                        next.incidents.add(i);
                    } else if (!i.open()) {
                        IncidentTracking.update(i, "Mới", i.owner, "Hệ thống · lỗi tái diễn", now);
                    }
                    i.analysis = result.analysis();
                    i.diagnosisEngine = result.engine();
                    i.diagnosisNote = result.note();
                    i.source = event.simulated ? "Exception thử trên server" : "Server nhận exception";
                    i.project = ProjectCatalog.normalize(event.project);
                    i.codeAuthor = event.codeAuthor;
                    i.codeAuthorSource = event.codeAuthor.isEmpty() ? "" : event.simulated ? "DEMO" : "PRODUCER";
                    i.sourceHost = event.sourceHost;
                    i.release = event.release;
                    i.lastOccurredAt = event.occurredAt;
                    i.lastReceivedAt = at;
                    i.lastEventAt = Math.max(ProjectCatalog.eventTime(i), eventTime);
                    i.analysisDurationMs = duration;
                    i.occurrences++;
                    i.lastSeen = at > 0 ? at : now;
                    i.updatedAt = Math.max(now, i.updatedAt + 1);
                    IncidentTracking.occurrence(i, eventTime);
                    Event done = next.events.get(eventId);
                    done.status = "DONE";
                    done.incidentId = i.id;
                    while (next.events.size() > 2000) {
                        String oldest = next.events.entrySet().stream().filter(e -> e.getValue().status.equals("DONE"))
                                .map(Map.Entry::getKey).findFirst().orElse(null);
                        if (oldest == null) {
                            break;
                        }
                        next.events.remove(oldest);
                    }
                    return null;
                });
            } catch (Exception error) {
                try {
                    transaction(next -> {
                        next.events.get(eventId).status = "FAILED";
                        return null;
                    });
                } catch (Exception ignored) {
                    System.err.println("Event remains pending on disk; restart server to retry.");
                }
            } finally {
                capacity.release();
            }
        });
    }

    private static String team(String service) {
        if (service.contains("payment")) {
            return "Dev Payment";
        }
        if (service.contains("order")) {
            return "Dev Order";
        }
        if (service.contains("catalog")) {
            return "Dev Catalog";
        }
        return "Dev Platform";
    }

    private static JsonObject body(HttpExchange x) throws IOException {
        byte[] bytes = x.getRequestBody().readNBytes(400001);
        if (bytes.length > 400000) {
            throw new IllegalArgumentException("Body too large");
        }
        try {
            return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("Invalid JSON");
        }
    }

    private static String required(JsonObject body, String key, int limit) {
        if (!body.has(key) || !body.get(key).isJsonPrimitive() || !body.get(key).getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(key);
        }
        String value = body.get(key).getAsString().trim();
        if (value.isEmpty() || value.length() > limit) {
            throw new IllegalArgumentException(key);
        }
        return value;
    }

    private static String optional(JsonObject body, String key, int limit) {
        if (!body.has(key)) {
            return "";
        }
        if (!body.get(key).isJsonPrimitive() || !body.get(key).getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(key);
        }
        String value = body.get(key).getAsString().trim();
        if (value.length() > limit || value.matches("(?s).*\\p{Cntrl}.*")) {
            throw new IllegalArgumentException(key);
        }
        return value;
    }

    private static long timestamp(String value) {
        try {
            long time = value.matches("[0-9]+") ? Long.parseLong(value) : java.time.Instant.parse(value).toEpochMilli();
            if (time <= 0) {
                throw new IllegalArgumentException("timestamp");
            }
            return time;
        } catch (java.time.DateTimeException | NumberFormatException error) {
            throw new IllegalArgumentException("timestamp");
        }
    }

    private static Map<String, String> query(HttpExchange x) {
        Map<String, String> result = new HashMap<>();
        String query = x.getRequestURI().getRawQuery();
        if (query != null) {
            for (String part : query.split("&")) {
                String[] pair = part.split("=", 2);
                result.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                        pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "");
            }
        }
        return result;
    }

    private void send(HttpExchange x, int status, Object body) throws IOException {
        byte[] data = snapshot(body).getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.sendResponseHeaders(status, data.length);
        x.getResponseBody().write(data);
    }

    @Override
    public void close() {
        http.stop(0);
        requests.shutdownNow();
        worker.shutdownNow();
    }

    public static void main(String[] args) throws Exception {
        String mode = env("AI_MODE", "demo");
        Diagnosis ai = new Diagnosis(mode, env("OPENAI_API_KEY", ""), env("OPENAI_MODEL", "gpt-6.2-sol"),
                URI.create("https://api.openai.com/v1/chat/completions"));
        String bindHost = env("LOGLENS_BIND_HOST", "127.0.0.1");
        LogLensServer server = new LogLensServer(bindHost, Integer.parseInt(env("PORT", "8787")),
                Path.of(env("LOGLENS_DATA", "server/data/state.json")),
                env("LOGLENS_INGEST_KEY", "demo-ingest-key"), env("LOGLENS_DEV_KEY", "demo-dev-key"), ai);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        server.start();
        System.out.println(
                "LogLensApp server bind=" + bindHost + ":" + server.port() + " | AI_MODE=" + mode + " | demo backend");
    }

    static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
