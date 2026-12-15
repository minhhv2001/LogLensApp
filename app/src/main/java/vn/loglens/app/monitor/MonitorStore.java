package vn.loglens.app.monitor;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Local cache for server incidents. Legacy demo storage stays separate.
 */
public final class MonitorStore {
    public static final class Alert {
        public String id, incidentId, recipient, body;
        public long createdAt, readAt;
        public boolean read;
        public String remoteId = "", remoteBaseUrl = "";
        public String title = "", project = "", environment = "", codeAuthor = "", severity = "UNKNOWN", analysisStatus = "", previousIncidentId = "", recipientId = "", accountScope = "";
        public String notificationType = "INCIDENT";
        public long spikeCount, spikeAt;
        public int spikeWindowSeconds;
        public String reminderReason = "", assignedDeveloper = "";
        public long reminderAt, reminderSince;
        public boolean reminderActive = true;
        public boolean pendingRead;
    }

    private final SharedPreferences prefs;
    private final List<Incident> incidents = new ArrayList<>();
    private final List<Alert> alerts = new ArrayList<>();
    public boolean autoAlerts = true;
    public boolean criticalAlerts = true;
    public boolean highAlerts = true;
    public boolean loadFailed;

    public MonitorStore(Context context) {
        this(context, "loglens_live_v1");
        // Keep genuine server records from existing installs, without bringing demo rows into the live cache.
        if (!prefs.contains("incidents") && !loadFailed) {
            MonitorStore legacy = new MonitorStore(context, "loglens_demo_v1");
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (Incident i : legacy.incidents) {
                if (!i.remoteId.isEmpty() && !i.remoteBaseUrl.isEmpty() && !i.simulated &&
                        !"Dữ liệu mẫu".equals(i.source)) {
                    incidents.add(i);
                    ids.add(i.id);
                }
            }
            for (Alert a : legacy.alerts) {
                if (!a.remoteId.isEmpty() && ids.contains(a.incidentId)) {
                    alerts.add(a);
                }
            }
            if (!incidents.isEmpty() || !alerts.isEmpty()) {
                save();
            }
        }
    }

    public MonitorStore(Context context, String preferenceName) {
        prefs = context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE);
        if (!prefs.contains("incidents")) {
            return;
        }
        try {
            JSONArray rows = new JSONArray(prefs.getString("incidents", "[]"));
            for (int n = 0; n < rows.length(); n++) {
                JSONObject row = rows.getJSONObject(n);
                incidents.add(IncidentJson.decode(row));
            }
            rows = new JSONArray(prefs.getString("alerts", "[]"));
            for (int n = 0; n < rows.length(); n++) {
                JSONObject row = rows.getJSONObject(n);
                Alert a = new Alert();
                a.id = row.getString("id");
                a.incidentId = row.getString("incidentId");
                a.recipient = row.getString("recipient");
                a.body = row.getString("body");
                a.createdAt = row.getLong("createdAt");
                a.read = row.getBoolean("read");
                a.readAt = row.optLong("readAt", 0);
                a.remoteId = row.optString("remoteId", "");
                a.remoteBaseUrl = row.optString("remoteBaseUrl", "");
                a.pendingRead = row.optBoolean("pendingRead");
                a.codeAuthor = row.optString("codeAuthor");
                a.title = row.optString("title");
                a.project = row.optString("project");
                a.environment = row.optString("environment");
                a.severity = row.optString("severity", "UNKNOWN");
                a.analysisStatus = row.optString("analysisStatus", "");
                a.previousIncidentId = row.isNull("previousIncidentId") ? "" : row.optString("previousIncidentId", "");
                a.recipientId = row.optString("recipientId");
                a.accountScope = row.optString("accountScope");
                a.notificationType = row.optString("notificationType", "INCIDENT");
                a.spikeCount = row.optLong("spikeCount", 0);
                a.spikeAt = row.optLong("spikeAt", 0);
                a.spikeWindowSeconds = row.optInt("spikeWindowSeconds", 0);
                a.reminderActive = row.optBoolean("reminderActive", true);
                a.reminderReason = row.optString("reminderReason", "");
                a.reminderAt = row.optLong("reminderAt", 0);
                a.reminderSince = row.optLong("reminderSince", 0);
                a.assignedDeveloper = row.optString("assignedDeveloper", "");
                alerts.add(a);
            }
            autoAlerts = prefs.getBoolean("auto", true);
            criticalAlerts = prefs.getBoolean("critical", true);
            highAlerts = prefs.getBoolean("high", true);
        } catch (JSONException error) {
            // Never overwrite unreadable local data silently with fresh demo data.
            loadFailed = true;
            incidents.clear();
            alerts.clear();
        }
    }

    public void seed() {
        loadFailed = false;
        incidents.clear();
        incidents.addAll(DemoData.incidents());
        alerts.clear();
        autoAlerts = true;
        criticalAlerts = true;
        highAlerts = true;
        createAlert(incidents.get(0));
        createAlert(incidents.get(1));
        save();
    }

    public List<Incident> incidents() {
        List<Incident> rows = new ArrayList<>(incidents);
        rows.sort(Comparator.comparingLong(ProjectCatalog::eventTime).reversed()
                .thenComparing(Comparator.comparingLong((Incident i) -> i.lastSeen).reversed()));
        return rows;
    }

    public Incident incident(String id) {
        for (Incident i : incidents) {
            if (i.id.equals(id)) {
                return i;
            }
        }
        return null;
    }

    public List<Alert> alerts() {
        return new ArrayList<>(alerts);
    }

    public int unread() {
        int n = 0;
        for (Alert a : alerts) {
            if (!a.read) {
                n++;
            }
        }
        return n;
    }

    public Incident add(String service, String environment, LogAnalyzer.Analysis analysis) {
        return add("", "", service, environment, analysis);
    }

    public Incident add(String project, String codeAuthor, String service, String environment,
            LogAnalyzer.Analysis analysis) {
        project = ProjectCatalog.normalize(project);
        codeAuthor = codeAuthor.trim();
        if (project.length() > 80 || codeAuthor.length() > 80) {
            throw new IllegalArgumentException("Thông tin vượt 80 ký tự");
        }
        if (!analysis.recognized) {
            throw new IllegalArgumentException("Log chưa có exception hợp lệ.");
        }
        Incident found = null;
        for (Incident i : incidents) {
            if ("Log nhập thủ công".equals(i.source) && i.remoteId.isEmpty() &&
                    ProjectCatalog.normalize(i.project).equals(project)
                    && i.service.equals(service) && i.environment.equals(environment)
                    && i.analysis.fingerprint.equals(analysis.fingerprint)) {
                found = i;
                break;
            }
        }
        long now = System.currentTimeMillis();
        if (found == null) {
            found = new Incident();
            found.id = "LG-" + java.util.UUID.randomUUID();
            found.service = service;
            found.environment = environment;
            found.owner = teamFor(service);
            found.status = "Mới";
            found.source = "Log nhập thủ công";
            found.firstSeen = now;
            found.occurrences = 1;
            found.analysis = analysis;
            incidents.add(found);
        } else {
            found.occurrences++;
            found.analysis = analysis;
            if (!found.open()) {
                IncidentTracking.update(found, "Mới", found.owner, "Hệ thống", now);
            }
        }
        found.lastSeen = now;
        found.updatedAt = Math.max(now, found.updatedAt);
        found.project = project;
        found.codeAuthor = LogAnalyzer.redact(codeAuthor);
        found.codeAuthorSource = codeAuthor.isEmpty() ? "" : "MANUAL";
        found.lastReceivedAt = now;
        found.lastEventAt = now;
        IncidentTracking.occurrence(found, now);
        if (autoAlerts && ((found.critical() && criticalAlerts)
                || ("Cao".equals(analysis.severity) && highAlerts))) {
            createAlert(found);
        }
        save();
        return found;
    }

    public void update(Incident i, String status, String owner) {
        i = incident(i.id);
        if (i == null) {
            throw new IllegalArgumentException("Không còn sự cố này");
        }
        IncidentTracking.update(i, status, owner, "Dev trên thiết bị", System.currentTimeMillis());
        save();
    }

    public void addNote(Incident i, String actor, String text) {
        i = incident(i.id);
        if (i == null) {
            throw new IllegalArgumentException("Không còn sự cố này");
        }
        if (actor.trim().isEmpty() || actor.length() > 80 || text.trim().isEmpty() || text.length() > 2000) {
            throw new IllegalArgumentException("Nhập tên (tối đa 80 ký tự) và ghi chú (tối đa 2.000 ký tự).");
        }
        IncidentTracking.entry(i, java.util.UUID.randomUUID().toString(), "NOTE", actor.trim(), text.trim(),
                System.currentTimeMillis());
        save();
    }

    public Alert createAlert(Incident i) {
        for (Alert a : alerts) {
            if (a.incidentId.equals(i.id) && a.recipient.equals(i.owner) && !a.read) {
                return a;
            }
        }
        Alert a = new Alert();
        a.id = "AL-" + Long.toString(System.nanoTime(), 36);
        a.incidentId = i.id;
        a.recipient = i.owner;
        a.createdAt = System.currentTimeMillis();
        a.previousIncidentId = i.previousIncidentId;
        a.project = i.project;
        a.environment = i.environment;
        a.codeAuthor = i.codeAuthor;
        a.severity = i.analysis == null ? "UNKNOWN" : i.analysis.severity;
        a.analysisStatus = i.analysisStatus;
        a.body = report(i);
        alerts.add(0, a);
        save();
        return a;
    }

    private void read(Alert a) {
        if (!a.read && !a.remoteId.isEmpty()) {
            a.pendingRead = true;
        }
        a.read = true;
    }

    public void markRead(Alert alert) {
        for (Alert a : alerts) {
            if (a.id.equals(alert.id)) {
                read(a);
            }
        }
        save();
    }

    public void markAllRead() {
        for (Alert a : alerts) {
            read(a);
        }
        save();
    }

    public void readConfirmed(String id, String base) {
        for (Alert a : alerts) {
            if (a.id.equals(id) && a.remoteBaseUrl.equals(base)) {
                a.pendingRead = false;
            }
        }
        save();
    }

    public void upsertAlert(Alert received) {
        for (int n = 0; n < alerts.size(); n++) {
            Alert old = alerts.get(n);
            if (old.remoteId.equals(received.remoteId) && old.remoteBaseUrl.equals(received.remoteBaseUrl) &&
                    old.accountScope.equals(received.accountScope)) {
                received.read |= old.read;
                // Local read remains pending until the explicit read endpoint succeeds.
                received.pendingRead = old.pendingRead;
                alerts.set(n, received);
                save();
                return;
            }
        }
        alerts.add(received);
        alerts.sort(Comparator.comparingLong((Alert a) -> a.createdAt).reversed());
        save();
    }

    public boolean upsertRemote(Incident received) {
        return upsertRemote(received, true);
    }

    public boolean upsertRemote(Incident received, boolean createLocalAlert) {
        if (loadFailed) {
            throw new IllegalStateException("Local data cannot be read");
        }
        Incident old = incident(received.id);
        if (old != null && old.remoteBaseUrl.equals(received.remoteBaseUrl) && received.updatedAt < old.updatedAt) {
            return false;
        }
        if (old != null && old.statusChangedAt == received.statusChangedAt &&
                old.lastReminderAt == received.lastReminderAt && old.readThroughId.equals(received.readThroughId) &&
                old.latestSpikeAt == received.latestSpikeAt && old.latestSpikeCount == received.latestSpikeCount &&
                old.previousIncidentId.equals(received.previousIncidentId) && old.read == received.read &&
                old.readKnown == received.readKnown && old.readAt == received.readAt &&
                old.readScope.equals(received.readScope) && old.updatedAt == received.updatedAt &&
                old.occurrences == received.occurrences
                && old.status.equals(received.status) && old.owner.equals(received.owner)
                && old.remoteBaseUrl.equals(received.remoteBaseUrl) && (!old.previewOnly || received.previewOnly)) {
            return false;
        }
        boolean occurrence = old == null; // Repeat counts update the existing card without notifying again.
        boolean analysisReady = received.hasAnalysisResult();
        boolean notify = analysisReady && (occurrence || (old != null && !old.hasAnalysisResult()));
        if (old != null) {
            incidents.remove(old);
        }
        incidents.add(0, received);
        if (notify && createLocalAlert) {
            createAlert(received);
        }
        save();
        return notify;
    }

    public void readIncidentAlerts(String id) {
        for (Alert a : alerts) {
            if (a.incidentId.equals(id)) {
                read(a);
            }
        }
        save();
    }

    public String report(Incident i) {
        LogAnalyzer.Analysis a = i.analysis;
        return "[LOGLENS · PHÂN TÍCH SỰ CỐ]\n" + i.id + " | " + a.severity + "\n"
                + "Dự án: " + ProjectCatalog.display(i) + "\n" + i.service + " · " + i.environment
                + "\nNgười code (metadata log gần nhất): " + ProjectCatalog.author(i)
                + "\nMáy nguồn: " + (i.sourceHost.isEmpty() ? ProjectCatalog.UNKNOWN : i.sourceHost)
                + "\nPhiên bản: " + (i.release.isEmpty() ? ProjectCatalog.UNKNOWN : i.release)
                + "\nThời điểm phát sinh (nguồn cung cấp): " +
                (i.lastOccurredAt > 0 ? formatTime(i.lastOccurredAt) : "Chưa xác định")
                + "\nNhận log gần nhất: " + formatTime(i.lastReceivedAt > 0 ? i.lastReceivedAt : i.lastSeen)
                + "\nTác giả là metadata được cung cấp; chưa đối chiếu Git.\nNgười tiếp nhận: " + i.owner
                + "\nException: " + a.exception + "\nVị trí: " + a.location()
                + "\n\nDiễn giải: " + a.summary + "\n\nNguyên nhân cần kiểm tra: " + a.cause
                + "\n\nHướng kiểm tra:\n• " + String.join("\n• ", a.steps)
                + "\n\nNguồn phân tích: " + i.diagnosisEngine + ". " + i.diagnosisNote
                +
                (i.remoteId.isEmpty() ? "\nPhân tích theo quy tắc offline; chưa gọi AI hoặc gửi tới nhóm Dev thực tế." : "\nKết quả chẩn đoán cần Dev xác minh.");
    }

    private String teamFor(String service) {
        if (service.contains("payment")) {
            return DemoData.TEAMS[0];
        }
        if (service.contains("order")) {
            return DemoData.TEAMS[2];
        }
        if (service.contains("catalog")) {
            return DemoData.TEAMS[3];
        }
        return DemoData.TEAMS[1];
    }

    private static String formatTime(long time) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss XXX", Locale.getDefault()).format(
                new java.util.Date(time));
    }

    public void save() {
        if (loadFailed) {
            return;
        }
        try {
            long chars = 0;
            for (int n = 0; n < incidents.size(); ) {
                Incident value = incidents.get(n);
                long length = value.analysis == null || value.analysis.log == null ? 0 : value.analysis.log.length();
                if (n > 0 && (n >= 32 || chars + length > 2000000)) {
                    incidents.remove(n);
                    continue;
                }
                chars += length;
                n++;
            }
            while (alerts.size() > 100) {
                alerts.remove(alerts.size() - 1);
            }
            JSONArray rows = new JSONArray(), notices = new JSONArray();
            for (Incident i : incidents) {
                rows.put(IncidentJson.encode(i));
            }
            for (Alert a : alerts) {
                notices.put(new JSONObject().put("id", a.id)
                        .put("incidentId", a.incidentId).put("recipient", a.recipient).put("body", a.body)
                        .put("createdAt", a.createdAt).put("read", a.read).put("readAt", a.readAt)
                        .put("remoteId", a.remoteId).put("remoteBaseUrl", a.remoteBaseUrl)
                        .put("pendingRead", a.pendingRead).put("title", a.title).put("project", a.project)
                        .put("environment", a.environment)
                        .put("codeAuthor", a.codeAuthor).put("severity", a.severity)
                        .put("analysisStatus", a.analysisStatus).put("previousIncidentId", a.previousIncidentId)
                        .put("recipientId", a.recipientId).put("accountScope", a.accountScope)
                        .put("notificationType", a.notificationType).put("spikeCount", a.spikeCount)
                        .put("spikeAt", a.spikeAt).put("spikeWindowSeconds", a.spikeWindowSeconds)
                        .put("reminderActive", a.reminderActive).put("reminderReason", a.reminderReason)
                        .put("reminderAt", a.reminderAt).put("reminderSince", a.reminderSince)
                        .put("assignedDeveloper", a.assignedDeveloper));
            }
            prefs.edit().putString("incidents", rows.toString()).putString("alerts", notices.toString())
                    .putBoolean("auto", autoAlerts).putBoolean("critical", criticalAlerts)
                    .putBoolean("high", highAlerts).apply();
        } catch (JSONException error) {
            throw new IllegalStateException("Không lưu được dữ liệu LogLensApp", error);
        }
    }
}
