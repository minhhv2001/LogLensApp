package vn.loglens.app.monitor;

import org.json.*;

public final class IncidentJson {
    private IncidentJson() {
    }

    public static JSONObject encode(Incident i) throws JSONException {
        JSONObject diagnosis = new JSONObject().put("summary", i.analysis.summary).put("cause", i.analysis.cause)
                .put("steps", new JSONArray(i.analysis.steps)).put("severity", i.analysis.severity)
                .put("provider", i.analysisProvider).put("model", i.analysisModel).put("analyzedAt", i.analyzedAt)
                .put("durationMs", i.analysisDurationMs);
        diagnosis.put("exception", i.analysis.exception).put("message", i.analysis.message)
                .put("recognized", i.analysis.recognized).put("evidence", i.analysis.evidence)
                .put("fingerprint", i.analysis.fingerprint);
        JSONArray activity = new JSONArray();
        for (Incident.ActivityEntry e : i.activity) {
            activity.put(new JSONObject().put("id", e.id).put("type", e.type)
                    .put("actor", e.actor).put("text", e.text).put("at", e.at));
        }
        return new JSONObject().put("analysisSnapshotVersion", 1).put("id", i.id).put("service", i.service)
                .put("environment", i.environment)
                .put("project", i.project).put("codeAuthor", i.codeAuthor).put("codeAuthorSource", i.codeAuthorSource)
                .put("sourceHost", i.sourceHost).put("release", i.release).put("lastOccurredAt", i.lastOccurredAt)
                .put("lastReceivedAt", i.lastReceivedAt).put("lastEventAt", i.lastEventAt)
                .put("analysisDurationMs", i.analysisDurationMs).put("analysisStatus", i.analysisStatus)
                .put("assignedDeveloperId", i.assignedDeveloperId).put("resolutionNote", i.resolutionNote)
                .put("resolvedAt", i.resolvedAt).put("read", i.read).put("readKnown", i.readKnown)
                .put("readAt", i.readAt).put("readScope", i.readScope).put("statusChangedAt", i.statusChangedAt)
                .put("lastReminderAt", i.lastReminderAt).put("readThroughId", i.readThroughId)
                .put("latestSpikeAt", i.latestSpikeAt).put("latestSpikeCount", i.latestSpikeCount)
                .put("spikeWindowSeconds", i.spikeWindowSeconds).put("previousIncidentId", i.previousIncidentId)
                .put("isRecurring", !i.previousIncidentId.isEmpty()).put("owner", i.owner).put("status", i.status)
                .put("source", i.source).put("previewOnly", i.previewOnly)
                .put("firstSeen", i.firstSeen).put("lastSeen", i.lastSeen).put("updatedAt", i.updatedAt)
                .put("sampleOccurredAt", i.sampleOccurredAt).put("occurrences", i.occurrences)
                .put("log", i.analysis.log).put("analysis", diagnosis)
                .put("simulated", i.simulated).put("occurrenceTimes", new JSONArray(i.occurrenceTimes))
                .put("activity", activity)
                .put("remoteId", i.remoteId).put("remoteBaseUrl", i.remoteBaseUrl)
                .put("diagnosisEngine", i.diagnosisEngine).put("diagnosisNote", i.diagnosisNote)
                .put("codeLocation",
                        new JSONObject().put("className", i.analysis.className).put("method", i.analysis.method)
                                .put("file", i.analysis.file).put("line", i.analysis.line));
    }

    private static String serverSeverity(String value) {
        switch (value.toUpperCase(java.util.Locale.ROOT)) {
            case "CRITICAL":
                return "Nghiêm trọng";
            case "HIGH":
                return "Cao";
            case "MEDIUM":
                return "Trung bình";
            case "LOW":
                return "Thấp";
            default:
                return java.util.Arrays.asList("Nghiêm trọng", "Cao", "Trung bình", "Thấp")
                        .contains(value) ? value : "Chưa phân loại";
        }
    }

    public static Incident decode(JSONObject row) throws JSONException {
        Incident i = new Incident();
        i.id = row.getString("id");
        i.service = row.getString("service");
        i.environment = row.getString("environment");
        i.owner = row.getString("owner");
        i.status = row.getString("status");
        i.source = row.optString("source", "Server nhận exception");
        i.firstSeen = row.getLong("firstSeen");
        i.lastSeen = row.getLong("lastSeen");
        i.updatedAt = row.optLong("updatedAt", i.lastSeen);
        i.occurrences = row.getLong("occurrences");
        i.sampleOccurredAt = row.optLong("sampleOccurredAt", 0);
        if (i.occurrences < 1) {
            throw new JSONException("Invalid occurrence count");
        }
        i.assignedDeveloperId = row.isNull("assignedDeveloperId") ? "" : row.optString("assignedDeveloperId", "");
        i.read = row.optBoolean("read", false);
        i.readKnown = row.optBoolean("readKnown", row.has("read"));
        i.readAt = row.optLong("readAt", 0);
        i.readScope = row.optString("readScope", "");
        i.statusChangedAt = row.optLong("statusChangedAt", 0);
        i.lastReminderAt = row.optLong("lastReminderAt", 0);
        i.readThroughId = row.isNull("readThroughId") ? "" : row.optString("readThroughId", "");
        i.latestSpikeAt = row.optLong("latestSpikeAt", 0);
        i.latestSpikeCount = row.optLong("latestSpikeCount", 0);
        i.spikeWindowSeconds = row.optInt("spikeWindowSeconds", 0);
        i.previousIncidentId = row.isNull("previousIncidentId") ? "" : row.optString("previousIncidentId", "");
        if (!i.previousIncidentId.isEmpty() &&
                (!i.previousIncidentId.matches("[1-9][0-9]{0,18}") || i.previousIncidentId.equals(i.id))) {
            throw new JSONException("Invalid previous incident link");
        }
        i.resolutionNote = row.optString("resolutionNote", "");
        i.resolvedAt = row.optLong("resolvedAt", 0);
        i.project = ProjectCatalog.normalize(row.optString("project", ""));
        i.codeAuthor = row.optString("codeAuthor", "");
        i.codeAuthorSource = row.optString("codeAuthorSource", "");
        i.sourceHost = row.optString("sourceHost", "");
        i.release = row.optString("release", "");
        i.lastOccurredAt = row.optLong("lastOccurredAt");
        i.lastReceivedAt = row.optLong("lastReceivedAt");
        i.lastEventAt = row.optLong("lastEventAt");
        i.analysisDurationMs = row.optLong("analysisDurationMs");
        ProjectCatalog.migrateSample(i);
        JSONObject diagnosis = row.optJSONObject("analysis");
        if (!row.has("log") && diagnosis == null) {
            throw new JSONException("Missing log evidence");
        }
        String log = row.has("log") ? row.getString("log") : diagnosis.getString("log");
        boolean snapshot =
                row.optInt("analysisSnapshotVersion", 0) == 1 && diagnosis != null && diagnosis.has("exception") &&
                        diagnosis.has("recognized") && row.optJSONObject("codeLocation") != null;
        if (snapshot) {
            // The local snapshot already contains the redacted log and parsed analysis. Do not rescan every saved log.
            i.analysis = new LogAnalyzer.Analysis();
            i.analysis.log = log;
            i.analysis.exception = diagnosis.getString("exception");
            i.analysis.message = diagnosis.optString("message", "");
            i.analysis.recognized = diagnosis.getBoolean("recognized");
            i.analysis.evidence = diagnosis.optString("evidence", "");
            i.analysis.fingerprint = diagnosis.optString("fingerprint", "");
        } else {
            i.analysis = LogAnalyzer.analyze(log);
        }
        // Code location is always extracted from evidence, never copied from model-generated fields.
        if (diagnosis != null) {
            i.analysisProvider = diagnosis.isNull("provider") ? "" : diagnosis.optString("provider", "");
            i.analysisModel = diagnosis.isNull("model") ? "" : diagnosis.optString("model", "");
            i.analyzedAt = diagnosis.optLong("analyzedAt", 0);
            i.analysisDurationMs = row.optLong("analysisDurationMs", diagnosis.optLong("durationMs", 0));
            if (diagnosis.has("severity")) {
                i.analysis.severity = serverSeverity(diagnosis.optString("severity"));
            }
            i.analysis.summary = diagnosis.optString("summary", i.analysis.summary);
            i.analysis.cause = diagnosis.optString("cause", i.analysis.cause);
            JSONArray steps = diagnosis.optJSONArray("steps");
            if (steps != null && steps.length() > 0) {
                i.analysis.steps.clear();
                for (int n = 0; n < steps.length(); n++) {
                    i.analysis.steps.add(steps.getString(n));
                }
            }
        }
        i.analysisStatus = row.optString("analysisStatus", "");
        i.previewOnly = row.optBoolean("previewOnly", false);
        JSONObject location = row.optJSONObject("codeLocation");
        if (location != null) {
            i.analysis.className = location.optString("className", "");
            i.analysis.method = location.optString("method", "");
            i.analysis.file = location.optString("file", "");
            long line = location.optLong("line", -1);
            i.analysis.line = line > 0 && line <= Integer.MAX_VALUE ? (int) line : -1;
            if (!snapshot) {
                i.analysis.evidence = "Vị trí lấy từ stack trace tại server; cần đối chiếu source đúng phiên bản.";
            }
        }
        i.remoteId = row.optString("remoteId", "");
        i.remoteBaseUrl = row.optString("remoteBaseUrl", "");
        i.diagnosisEngine = row.optString("diagnosisEngine", "Quy tắc offline");
        i.diagnosisNote = row.optString("diagnosisNote", "");
        i.simulated = row.optBoolean("simulated", false);
        JSONArray times = row.optJSONArray("occurrenceTimes");
        if (times != null) {
            for (int n = 0; n < times.length(); n++) {
                IncidentTracking.occurrence(i, times.getLong(n));
            }
        }
        if (times == null && "Dữ liệu mẫu".equals(i.source)) {
            IncidentTracking.sampleTimes(i);
        }
        JSONArray history = row.optJSONArray("activity");
        if (history != null) {
            for (int n = Math.max(0, history.length() - IncidentTracking.MAX_ACTIVITY); n < history.length(); n++) {
                JSONObject e = history.getJSONObject(n);
                Incident.ActivityEntry entry = new Incident.ActivityEntry();
                entry.id = e.getString("id");
                entry.type = e.getString("type");
                entry.actor = e.getString("actor");
                entry.text = e.getString("text");
                entry.at = e.getLong("at");
                i.activity.add(entry);
            }
        }
        return i;
    }
}
