package vn.loglens.app.monitor;

import android.content.Context;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

import org.json.*;

/**
 * HTTP adapter. Field mapping is IncidentJson; paths and limits are ApiSettings.
 */
public final class ServerClient {
    public static final class ApiException extends IOException {
        public final int status;
        public final int retrySeconds;
        private String serverMessage = "";
        public String errorCode = "";

        @Override
        public String getMessage() {
            return serverMessage.isEmpty() ? super.getMessage() : serverMessage;
        }

        ApiException(int status, String retryAfter) {
            super(status == 401 ? "Token hết hạn hoặc không hợp lệ (401)" :
                    status == 403 ? "Không có quyền gọi API (403)"
                            : status == 404 ? "Không tìm thấy API / dữ liệu (404)" :
                            status == 429 ? "Server giới hạn tần suất (429); thử lại sau" : "Server HTTP " + status);
            this.status = status;
            int seconds = 0;
            try {
                seconds = Integer.parseInt(retryAfter);
            } catch (NumberFormatException ignored) { /* Normal network backoff if absent or an HTTP date. */ }
            retrySeconds = Math.min(3600, Math.max(0, seconds));
        }
    }

    private static final String PROCESS_INSTALLATION = UUID.randomUUID().toString();
    private final String base;
    private final String key;
    private final String deviceId;
    private Context context;
    private String accountScope;
    private final ApiSettings settings;

    public String baseUrl() {
        return base;
    }

    public ServerClient(Context c) {
        this(ServerConfig.snapshot(c), ApiSettings.load(c), ServerConfig.installationId(c));
        context = c.getApplicationContext();
        accountScope = ServerConfig.notificationScope(c);
    }

    private ServerClient(String[] config, ApiSettings settings, String deviceId) {
        this(config[0], config[1], settings, deviceId);
    }

    public boolean isCurrent(Context c) {
        String[] config = ServerConfig.snapshot(c);
        return base.equals(config[0]) && key.equals(config[1]) && deviceId.equals(ServerConfig.installationId(c)) &&
                (context == null || accountScope.equals(ServerConfig.notificationScope(c)));
    }

    public ServerClient(String base, String key) {
        this(base, key, new ApiSettings());
    }

    public ServerClient(String base, String key, ApiSettings settings) {
        this(base, key, settings, PROCESS_INSTALLATION);
    }

    public ServerClient(String base, String key, ApiSettings settings, String deviceId) {
        if (deviceId == null || !deviceId.matches("[A-Za-z0-9_-]{8,255}")) {
            throw new IllegalArgumentException("Mã thiết bị không hợp lệ");
        }
        this.deviceId = deviceId;
        this.base = ServerConfig.resolveLocalhost(ServerConfig.validateUrl(base));
        this.key = key.trim();
        this.settings = settings;
        this.accountScope = ServerConfig.notificationScope(this.base, this.key, deviceId);
        if (key.contains("\r") || key.contains("\n")) {
            throw new IllegalArgumentException("Bearer token không hợp lệ");
        }
    }

    private JSONObject request(String method, String path, JSONObject body, int... expected) throws Exception {
        HttpURLConnection connection = openConnection(method, path, settings.readTimeoutMs, "application/json");
        try {
            boolean sendsEmail =
                    path.equals(settings.path("passwordCode")) || path.equals(settings.path("emailCode")) ||
                            path.equals(settings.path("passwordForgot"));
            if (sendsEmail) {
                connection.setReadTimeout(Math.max(40000, settings.readTimeoutMs));
            }
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = connection.getResponseCode();
            boolean accepted = false;
            for (int status : expected) {
                if (code == status) {
                    accepted = true;
                    break;
                }
            }
            if (!accepted) {
                throw responseFailure(connection, code,
                        !path.equals(settings.path("login")) && !path.equals(settings.path("passwordForgot")) &&
                                !path.equals(settings.path("passwordReset")));
            }
            if (code == 204) {
                return new JSONObject();
            }
            int maximum = (path.startsWith(settings.path("incidents") + "/") ? 8 : 4) * 1024 * 1024;
            try (InputStream in = connection.getInputStream()) {
                try {
                    return new JSONObject(
                            new String(readBytes(in, maximum, "Mỗi trang API vượt giới hạn; giảm pageSize"),
                                    StandardCharsets.UTF_8));
                } catch (JSONException invalid) {
                    throw new IOException("API trả JSON khác hợp đồng LogLensApp");
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    public DeveloperTopData developerTop(int year, int month, String fromDate, String toDate, String metric,
            String project, String environment) throws Exception {
        String query = "?metric=" + ApiSettings.encode(metric) + "&limit=20";
        if (!fromDate.isEmpty()) {
            query += "&fromDate=" + ApiSettings.encode(fromDate) + "&toDate=" + ApiSettings.encode(toDate);
        } else {
            query += "&year=" + year;
            if (month > 0) {
                query += "&month=" + month;
            }
        }
        if (!"Tất cả".equals(project)) {
            query += "&project=" + ApiSettings.encode(project);
        }
        if (!"Tất cả".equals(environment)) {
            query += "&environment=" + ApiSettings.encode(environment);
        }
        DeveloperTopData result = new DeveloperTopData(
                request("GET", settings.path("developerTop") + query, null, 200));
        if (!result.metric.equals(metric) ||
                (!fromDate.isEmpty() && (!result.fromDate.equals(fromDate) || !result.toDate.equals(toDate)))) {
            throw new IOException("API trả bộ lọc xếp hạng khác yêu cầu");
        }
        return result;
    }

    public StatisticsData statistics(int year, String project, String environment, String exceptionType,
            String projectOrder) throws Exception {
        String query = "?year=" + year + "&projectOrder=" + ApiSettings.encode(projectOrder);
        if (!"Tất cả".equals(project)) {
            query += "&project=" + ApiSettings.encode(project);
        }
        if (!"Tất cả".equals(environment)) {
            query += "&environment=" + ApiSettings.encode(environment);
        }
        if (!exceptionType.isEmpty()) {
            query += "&exceptionType=" + ApiSettings.encode(exceptionType);
        }
        return new StatisticsData(request("GET", settings.path("statistics") + query, null, 200));
    }

    public DashboardData dashboard(String project, String environment, long from, long to) throws Exception {
        String query = "?from=" + from + "&to=" + to;
        if (!"Tất cả".equals(project)) {
            query += "&project=" + ApiSettings.encode(project);
        }
        if (!"Tất cả".equals(environment)) {
            query += "&environment=" + ApiSettings.encode(environment);
        }
        return new DashboardData(request("GET", settings.path("dashboard") + query, null, 200));
    }

    public JSONObject connectionInfo() throws Exception {
        JSONObject info = request("GET", settings.path("health"), null, 200);
        if (!"LogLensBE".equals(info.optString("application")) && !"ok".equals(info.optString("status"))) {
            throw new IOException("Server không trả thông tin nhận diện LogLensBE. Kiểm tra URL và context path.");
        }
        return info;
    }

    public void health() throws Exception {
        connectionInfo();
    }

    private JSONArray pages(String endpoint, String arrayKey) throws Exception {
        JSONArray all = new JSONArray();
        Set<String> seen = new HashSet<>();
        String cursor = "";
        for (int page = 0; page < settings.maxPages; page++) {
            JSONObject response = request("GET",
                    settings.path(endpoint) + "?limit=" + Math.min(100, settings.pageSize) +
                            (cursor.isEmpty() ? "" : "&cursor=" + ApiSettings.encode(cursor)), null, 200);
            if ("notifications".equals(endpoint)) {
                deviceResponse(response);
            }
            JSONArray rows = response.getJSONArray(arrayKey);
            for (int n = 0; n < rows.length(); n++) {
                all.put(rows.get(n));
            }
            if (!response.has("nextCursor") || rows.length() > Math.min(100, settings.pageSize)) {
                throw new IOException("API phân trang không đúng hợp đồng");
            }
            if (response.isNull("nextCursor") || response.optString("nextCursor").isEmpty()) {
                return all;
            }
            cursor = response.getString("nextCursor");
            if (!seen.add(cursor)) {
                throw new IOException("API lặp nextCursor; chưa áp dụng kết quả dở dang");
            }
        }
        throw new IOException("API vượt giới hạn số trang; tăng maxPages sau khi kiểm tra backend");
    }

    private Incident incident(JSONObject row) throws JSONException {
        Incident i = IncidentJson.decode(row);
        i.remoteId = i.id;
        i.remoteBaseUrl = base;
        i.readScope = accountScope == null ? "" : accountScope;
        return i;
    }

    public List<Incident> fetch() throws Exception {
        JSONArray rows = pages("incidents", "incidents");
        List<Incident> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int n = 0; n < rows.length(); n++) {
            Incident i = incident(rows.getJSONObject(n));
            if (!ids.add(i.id)) {
                throw new IOException("API trùng incident ID giữa các trang");
            }
            result.add(i);
        }
        return result;
    }

    public static final class IncidentPage {
        public final List<Incident> incidents;
        public final String nextCursor;

        IncidentPage(List<Incident> incidents, String nextCursor) {
            this.incidents = Collections.unmodifiableList(incidents);
            this.nextCursor = nextCursor;
        }
    }

    /**
     * One page for the incident screen; background polling retains its own fetch flow.
     */
    public IncidentPage fetchPage(Map<String, String> filters, String cursor) throws Exception {
        StringBuilder path = new StringBuilder(settings.path("incidents")).append("?limit=")
                .append(Math.min(30, settings.pageSize));
        for (Map.Entry<String, String> entry : filters.entrySet()) {
            path.append('&').append(ApiSettings.encode(entry.getKey())).append('=')
                    .append(ApiSettings.encode(entry.getValue()));
        }
        if (cursor != null && !cursor.isEmpty()) {
            path.append("&cursor=").append(ApiSettings.encode(cursor));
        }
        JSONObject response = request("GET", path.toString(), null, 200);
        JSONArray rows = response.getJSONArray("incidents");
        if (rows.length() > Math.min(30, settings.pageSize)) {
            throw new IOException("API trả quá số lỗi trong một trang");
        }
        List<Incident> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int n = 0; n < rows.length(); n++) {
            Incident row = incident(rows.getJSONObject(n));
            if (row.id.isEmpty() || !ids.add(row.id)) {
                throw new IOException("API trả incident ID thiếu hoặc trùng");
            }
            result.add(row);
        }
        if (!response.has("nextCursor")) {
            throw new IOException("API thiếu nextCursor");
        }
        String next = response.isNull("nextCursor") ? "" : response.getString("nextCursor");
        if (!next.isEmpty() && (next.equals(cursor) || result.isEmpty() || !next.matches("[1-9][0-9]{0,18}"))) {
            throw new IOException("API trả nextCursor không hợp lệ");
        }
        return new IncidentPage(result, next);
    }

    public Incident get(String id) throws Exception {
        return incident(request("GET", settings.path("incident", id), null, 200));
    }

    public List<String> projects() throws Exception {
        JSONArray rows = pages("projects", "projects");
        List<String> names = new ArrayList<>();
        for (int n = 0; n < rows.length(); n++) {
            String p = ProjectCatalog.normalize(rows.getString(n));
            if (!p.isEmpty() && !names.contains(p)) {
                names.add(p);
            }
        }
        return names;
    }

    private void sameServer(Incident i) throws IOException {
        if (!base.equals(i.remoteBaseUrl)) {
            throw new IOException("Sự cố thuộc server khác. Đổi lại cấu hình trước khi cập nhật.");
        }
    }

    public Incident update(Incident i, String status, String owner) throws Exception {
        sameServer(i);
        return incident(
                request("POST", settings.path("status", i.remoteId), new JSONObject().put("status", status), 200));
    }

    public Incident note(Incident i, String noteId, String actor, String text) throws Exception {
        sameServer(i);
        return incident(request("POST", settings.path("notes", i.remoteId),
                new JSONObject().put("text", text).put("previousText", i.resolutionNote), 200, 201));
    }

    public void demo(String kind, String eventId, String project) throws Exception {
        request("POST", settings.path("demoEvents"),
                new JSONObject().put("kind", kind).put("eventId", eventId).put("project", project), 200, 202);
    }

    private MonitorStore.Alert alert(JSONObject row) throws JSONException {
        MonitorStore.Alert a = new MonitorStore.Alert();
        a.remoteId = row.getString("id");
        a.remoteBaseUrl = base;
        a.id = "API:" + a.remoteId;
        a.incidentId = row.getString("incidentId");
        a.recipient = row.getString("recipient");
        a.body = row.getString("body");
        a.notificationType = row.optString("notificationType", "INCIDENT");
        a.spikeCount = row.optLong("spikeCount", 0);
        a.spikeAt = row.optLong("spikeAt", 0);
        a.spikeWindowSeconds = row.optInt("spikeWindowSeconds", 0);
        a.reminderActive = row.optBoolean("reminderActive", true);
        a.reminderReason = row.optString("reminderReason", "");
        a.reminderAt = row.optLong("reminderAt", 0);
        a.reminderSince = row.optLong("reminderSince", 0);
        a.assignedDeveloper = row.optString("assignedDeveloper", "");
        a.createdAt = row.getLong("createdAt");
        a.read = row.getBoolean("read");
        a.readAt = row.optLong("readAt", 0);
        a.codeAuthor = row.optString("codeAuthor", "");
        a.title = row.optString("title", a.incidentId);
        a.project = row.optString("project");
        a.environment = row.optString("environment");
        a.severity = row.optString("severity", "UNKNOWN");
        a.analysisStatus = row.optString("analysisStatus", "");
        a.previousIncidentId = row.isNull("previousIncidentId") ? "" : row.optString("previousIncidentId", "");
        a.recipientId = row.optString("recipientId");
        a.accountScope = accountScope;
        return a;
    }

    public static final class NotificationPage {
        public final List<MonitorStore.Alert> notifications;
        public final String nextCursor, latestId, developerId;
        public final long unreadCount;

        NotificationPage(List<MonitorStore.Alert> rows, String next, String latest, String developer, long unread) {
            notifications = Collections.unmodifiableList(rows);
            nextCursor = next;
            latestId = latest;
            developerId = developer;
            unreadCount = unread;
        }
    }

    public NotificationPage notificationPage(Map<String, String> filters, String cursor) throws Exception {
        StringBuilder path = new StringBuilder(settings.path("notifications")).append("?limit=")
                .append(Math.min(30, settings.pageSize));
        for (Map.Entry<String, String> filter : filters.entrySet()) {
            path.append('&').append(ApiSettings.encode(filter.getKey())).append('=')
                    .append(ApiSettings.encode(filter.getValue()));
        }
        if (cursor != null && !cursor.isEmpty()) {
            path.append("&cursor=").append(ApiSettings.encode(cursor));
        }
        JSONObject response = deviceResponse(request("GET", path.toString(), null, 200));
        return decodeNotificationPage(response, Math.min(30, settings.pageSize), cursor);
    }

    private NotificationPage decodeNotificationPage(JSONObject response, int limit, String cursor) throws Exception {
        JSONArray rows = response.getJSONArray("notifications");
        long unread = response.getLong("unreadCount");
        String developer = response.getString("developerId");
        if (context != null && !developer.equals(ServerConfig.profile(context).optString("id"))) {
            throw new IOException("API trả hộp thư của tài khoản khác");
        }
        if (unread < 0 || developer.isEmpty() || rows.length() > limit) {
            throw new IOException("API hộp thư không đúng định dạng");
        }
        List<MonitorStore.Alert> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int n = 0; n < rows.length(); n++) {
            MonitorStore.Alert a = alert(rows.getJSONObject(n));
            if (!a.recipientId.equals(developer) || a.remoteId.isEmpty() || !ids.add(a.remoteId)) {
                throw new IOException("API hộp thư trả sai người nhận hoặc trùng ID");
            }
            result.add(a);
        }
        if (!response.has("nextCursor") || !response.has("latestId")) {
            throw new IOException("API hộp thư thiếu cursor");
        }
        String next = response.isNull("nextCursor") ? "" : response.getString("nextCursor");
        String latest = response.isNull("latestId") ? "" : response.getString("latestId");
        if (!next.isEmpty() && (next.equals(cursor) || result.isEmpty() || !next.matches("[1-9][0-9]{0,18}"))) {
            throw new IOException("API hộp thư lặp cursor");
        }
        if (!latest.isEmpty() && !latest.matches("[1-9][0-9]{0,18}")) {
            throw new IOException("API hộp thư trả latestId không hợp lệ");
        }
        return new NotificationPage(result, next, latest, developer, unread);
    }

    public static final class NotificationChanges {
        public final NotificationPage page;
        public final String nextAfterId;
        public final boolean hasMore;
        public List<MonitorStore.Alert> updates;

        NotificationChanges(NotificationPage page, String nextAfterId, boolean hasMore) {
            this.page = page;
            this.nextAfterId = nextAfterId;
            this.hasMore = hasMore;
        }
    }

    public NotificationChanges notificationChanges(String afterId) throws Exception {
        return notificationChanges(afterId, Collections.emptyList());
    }

    public NotificationChanges notificationChanges(String afterId, Collection<String> pendingIds) throws Exception {
        if (pendingIds.size() > 50) {
            throw new IOException("Quá nhiều thông báo chờ cập nhật");
        }
        for (String id : pendingIds) {
            if (!id.matches("[1-9][0-9]{0,18}")) {
                throw new IOException("ID thông báo không hợp lệ");
            }
        }
        if (!afterId.matches("0|[1-9][0-9]{0,18}")) {
            throw new IOException("Mốc đồng bộ không hợp lệ");
        }
        JSONObject response = deviceResponse(request("GET",
                settings.path("notificationChanges") + "?limit=100&afterId=" + ApiSettings.encode(afterId) +
                        (pendingIds.isEmpty() ? "" : "&pendingIds=" + ApiSettings.encode(String.join(",", pendingIds))),
                null, 200));
        NotificationPage page = decodeNotificationPage(response, 100, "");
        String next = response.getString("nextAfterId");
        long previous = Long.parseLong(afterId), last = previous;
        for (MonitorStore.Alert notice : page.notifications) {
            long current = Long.parseLong(notice.remoteId);
            if (current <= last) {
                throw new IOException("API changes không tăng dần ID");
            }
            last = current;
        }
        if (!Long.toString(last).equals(next)) {
            throw new IOException("API changes trả sai mốc kế tiếp");
        }
        NotificationChanges result = new NotificationChanges(page, next, response.getBoolean("hasMore"));
        JSONArray updates = response.optJSONArray("updatedNotifications");
        if (updates != null) {
            if (updates.length() > 50) {
                throw new IOException("Quá nhiều cập nhật thông báo");
            }
            List<MonitorStore.Alert> received = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (int n = 0; n < updates.length(); n++) {
                MonitorStore.Alert notice = alert(updates.getJSONObject(n));
                if (!pendingIds.contains(notice.remoteId) || !seen.add(notice.remoteId) ||
                        !notice.recipientId.equals(page.developerId)) {
                    throw new IOException("Cập nhật thông báo không hợp lệ");
                }
                received.add(notice);
            }
            result.updates = received;
        }
        return result;
    }

    public List<MonitorStore.Alert> notifications() throws Exception {
        JSONArray rows = pages("notifications", "notifications");
        List<MonitorStore.Alert> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int n = 0; n < rows.length(); n++) {
            MonitorStore.Alert a = alert(rows.getJSONObject(n));
            if (!ids.add(a.remoteId)) {
                throw new IOException("API hộp thư trùng ID");
            }
            result.add(a);
        }
        return result;
    }

    public void read(MonitorStore.Alert a) throws Exception {
        if (!base.equals(a.remoteBaseUrl) || !accountScope.equals(a.accountScope)) {
            throw new IOException("Thông báo thuộc phiên tài khoản khác");
        }
        readNotification(a.remoteId);
    }

    public JSONObject readNotification(String id) throws Exception {
        return deviceResponse(
                request("POST", settings.path("notificationRead", id), new JSONObject().put("read", true), 200));
    }

    public JSONObject readAllNotifications(String latestId) throws Exception {
        return deviceResponse(request("POST", settings.path("notificationReadAll"),
                new JSONObject().put("upToId", Long.parseLong(latestId)), 200));
    }

    private JSONObject deviceResponse(JSONObject response) throws Exception {
        if (context != null &&
                !ServerConfig.profile(context).optString("id").equals(response.optString("developerId"))) {
            throw new IOException("API trả hộp thư của tài khoản khác");
        }
        return response;
    }

    public JSONObject auth(String endpoint, JSONObject body) throws Exception {
        return request("POST", settings.path(endpoint), body, 200, 202);
    }

    public JSONObject noteImages(String incident) throws Exception {
        return request("GET", settings.path("noteImages", incident), null, 200);
    }

    public JSONObject removeNoteImage(String incident, String image) throws Exception {
        imageId(image);
        return request("DELETE", settings.path("noteImages", incident) + "/" + ApiSettings.encode(image), null, 200);
    }

    public JSONObject uploadNoteImage(String incident, String uploadId, File image) throws Exception {
        imageId(uploadId);
        if (!image.isFile() || image.length() < 1 || image.length() > 10 * 1024 * 1024) {
            throw new IOException("Ảnh tải lên quá lớn hoặc không còn trên máy");
        }
        String boundary = "LogLens" + UUID.randomUUID().toString().replace("-", "");
        String prefix = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"uploadId\"\r\n\r\n" + uploadId +
                "\r\n--" + boundary +
                "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"evidence.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n";
        byte[] before = prefix.getBytes(StandardCharsets.UTF_8), after = ("\r\n--" + boundary + "--\r\n").getBytes(
                StandardCharsets.UTF_8);
        HttpURLConnection connection = imageConnection("POST", settings.path("noteImages", incident));
        try {
            connection.setReadTimeout(Math.max(30000, settings.readTimeoutMs));
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(before.length + image.length() + after.length);
            try (OutputStream out = connection.getOutputStream(); InputStream in = new FileInputStream(image)) {
                out.write(before);
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    out.write(buffer, 0, n);
                }
                out.write(after);
            }
            int code = connection.getResponseCode();
            if (code != 200 && code != 201) {
                throw responseFailure(connection, code, true);
            }
            try (InputStream in = connection.getInputStream()) {
                return new JSONObject(
                        new String(readBytes(in, 262144, "Dữ liệu ảnh vượt giới hạn"), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    public byte[] noteImageBytes(String incident, String image, boolean thumbnail) throws Exception {
        imageId(image);
        HttpURLConnection connection = imageConnection("GET",
                settings.path("noteImages", incident) + "/" + ApiSettings.encode(image) +
                        (thumbnail ? "?thumbnail=true" : ""));
        try {
            int code = connection.getResponseCode();
            if (code != 200) {
                throw responseFailure(connection, code, true);
            }
            String type = connection.getContentType();
            if (type == null || !(type.startsWith("image/jpeg") || type.startsWith("image/png"))) {
                throw new IOException("Server chưa trả dữ liệu ảnh hợp lệ");
            }
            try (InputStream in = connection.getInputStream()) {
                return readBytes(in, thumbnail ? 1024 * 1024 : 10 * 1024 * 1024, "Dữ liệu ảnh vượt giới hạn");
            }
        } finally {
            connection.disconnect();
        }
    }

    private HttpURLConnection imageConnection(String method, String path) throws IOException {
        return openConnection(method, path, Math.max(20000, settings.readTimeoutMs),
                "application/json,image/jpeg,image/png");
    }

    private HttpURLConnection openConnection(String method, String path, int timeout,
            String accept) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(base + path).openConnection();
        try {
            connection.setConnectTimeout(settings.connectTimeoutMs);
            connection.setReadTimeout(timeout);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod(method);
            if (!key.isEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer " + key);
            }
            connection.setRequestProperty("X-Device-Id", deviceId);
            connection.setRequestProperty("X-LogLens-Contract", "1.0");
            connection.setRequestProperty("Accept", accept);
            return connection;
        } catch (IOException | RuntimeException failure) {
            connection.disconnect();
            throw failure;
        }
    }

    private ApiException responseFailure(HttpURLConnection connection, int code, boolean expireSession) {
        ApiException failure = new ApiException(code, connection.getHeaderField("Retry-After"));
        try (InputStream in = connection.getErrorStream()) {
            if (in != null) {
                JSONObject body = new JSONObject(
                        new String(readBytes(in, 16384, "Error response too large"), StandardCharsets.UTF_8));
                String message = body.optString("message", "");
                if (message.length() <= 500) {
                    failure.serverMessage = message;
                }
                failure.errorCode = body.optString("code", "");
            }
        } catch (Exception ignored) {/* Keep the safe HTTP status fallback. */}
        if (code == 401 && expireSession && context != null) {
            ServerConfig.expireSession(context, base, key);
        }
        return failure;
    }

    private byte[] readBytes(InputStream in, int maximum, String error) throws IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (out.size() + read > maximum) {
                    throw new IOException(error);
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private void imageId(String value) throws IOException {
        try {
            if (!UUID.fromString(value).toString().equals(value)) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException bad) {
            throw new IOException("Mã ảnh không hợp lệ");
        }
    }

    public JSONObject me() throws Exception {
        return request("GET", settings.path("me"), null, 200);
    }

    public JSONObject developerProfile() throws Exception {
        return request("GET", settings.path("profile"), null, 200);
    }

    public JSONObject updateDeveloperProfile(String name, String phone, String email) throws Exception {
        return request("PUT", settings.path("profile"),
                new JSONObject().put("name", name).put("phoneNumber", phone).put("email", email), 200);
    }

    public JSONObject updateDeveloperProfile(String name, String phone) throws Exception {
        return request("PUT", settings.path("profile"), new JSONObject().put("name", name).put("phoneNumber", phone),
                200);
    }

    public JSONObject updateDeveloperAvatar(String image) throws Exception {
        return request("PUT", settings.path("profileAvatar"), new JSONObject().put("image", image), 200);
    }

    public JSONObject readIncidentNotifications(String incidentId) throws Exception {
        return readIncidentNotifications(incidentId, null);
    }

    public JSONObject readIncidentNotifications(String incidentId, Long upToId) throws Exception {
        JSONObject body = new JSONObject().put("read", true);
        if (upToId != null) {
            body.put("upToId", upToId);
        }
        return deviceResponse(request("POST", settings.path("notificationReadIncident", incidentId), body, 200));
    }

    public void registerDevice(String id, String token) throws Exception {
        request("POST", settings.path("devices"),
                new JSONObject().put("installationId", id).put("token", token).put("platform", "android")
                        .put("provider", "fcm"), 200, 201, 204);
    }

    public void removeDevice(String id) throws Exception {
        request("DELETE", settings.path("device", id), null, 200, 204);
    }
}
