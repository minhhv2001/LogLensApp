package vn.loglens.app.monitor;

import org.json.*;

public final class IncidentJson {
  private IncidentJson() {}
  public static JSONObject encode(Incident i) throws JSONException {
    JSONObject diagnosis = new JSONObject().put("summary", i.analysis.summary).put("cause", i.analysis.cause)
        .put("steps", new JSONArray(i.analysis.steps));
    JSONArray activity = new JSONArray();
    for (Incident.ActivityEntry e : i.activity) activity.put(new JSONObject().put("id", e.id).put("type", e.type)
        .put("actor", e.actor).put("text", e.text).put("at", e.at));
    return new JSONObject().put("id", i.id).put("service", i.service).put("environment", i.environment)
        .put("project", i.project).put("codeAuthor", i.codeAuthor).put("codeAuthorSource", i.codeAuthorSource)
        .put("sourceHost", i.sourceHost).put("release", i.release).put("lastOccurredAt", i.lastOccurredAt)
        .put("lastReceivedAt", i.lastReceivedAt).put("lastEventAt", i.lastEventAt).put("analysisDurationMs", i.analysisDurationMs)
        .put("owner", i.owner).put("status", i.status).put("source", i.source)
        .put("firstSeen", i.firstSeen).put("lastSeen", i.lastSeen).put("updatedAt", i.updatedAt)
        .put("occurrences", i.occurrences).put("log", i.analysis.log).put("analysis", diagnosis)
        .put("simulated", i.simulated).put("occurrenceTimes", new JSONArray(i.occurrenceTimes)).put("activity", activity)
        .put("remoteId", i.remoteId).put("remoteBaseUrl", i.remoteBaseUrl)
        .put("diagnosisEngine", i.diagnosisEngine).put("diagnosisNote", i.diagnosisNote);
  }
  public static Incident decode(JSONObject row) throws JSONException {
    Incident i = new Incident(); i.id = row.getString("id"); i.service = row.getString("service");
    i.environment = row.getString("environment"); i.owner = row.getString("owner"); i.status = row.getString("status");
    i.source = row.optString("source", "Server nhận exception"); i.firstSeen = row.getLong("firstSeen");
    i.lastSeen = row.getLong("lastSeen"); i.updatedAt = row.optLong("updatedAt", i.lastSeen); i.occurrences = row.getInt("occurrences");
    i.project = ProjectCatalog.normalize(row.optString("project", "")); i.codeAuthor = row.optString("codeAuthor", "");
    i.codeAuthorSource = row.optString("codeAuthorSource", ""); i.sourceHost = row.optString("sourceHost", ""); i.release = row.optString("release", "");
    i.lastOccurredAt = row.optLong("lastOccurredAt"); i.lastReceivedAt = row.optLong("lastReceivedAt");
    i.lastEventAt = row.optLong("lastEventAt"); i.analysisDurationMs = row.optLong("analysisDurationMs");
    ProjectCatalog.migrateSample(i);
    JSONObject diagnosis = row.optJSONObject("analysis");
    if (!row.has("log") && diagnosis == null) throw new JSONException("Missing log evidence");
    String log = row.has("log") ? row.getString("log") : diagnosis.getString("log");
    i.analysis = LogAnalyzer.analyze(log);
    // Code location is always extracted from evidence, never copied from model-generated fields.
    if (diagnosis != null) {
      i.analysis.summary = diagnosis.optString("summary", i.analysis.summary);
      i.analysis.cause = diagnosis.optString("cause", i.analysis.cause);
      JSONArray steps = diagnosis.optJSONArray("steps");
      if (steps != null && steps.length() > 0) {
        i.analysis.steps.clear(); for (int n = 0; n < steps.length(); n++) i.analysis.steps.add(steps.getString(n));
      }
    }
    i.remoteId = row.optString("remoteId", ""); i.remoteBaseUrl = row.optString("remoteBaseUrl", "");
    i.diagnosisEngine = row.optString("diagnosisEngine", "Quy tắc offline"); i.diagnosisNote = row.optString("diagnosisNote", "");
    i.simulated = row.optBoolean("simulated", false);
    JSONArray times = row.optJSONArray("occurrenceTimes");
    if (times != null) for (int n = 0; n < times.length(); n++) IncidentTracking.occurrence(i, times.getLong(n));
    if (times == null && "Dữ liệu mẫu".equals(i.source)) IncidentTracking.sampleTimes(i);
    JSONArray history = row.optJSONArray("activity");
    if (history != null) for (int n = Math.max(0, history.length() - IncidentTracking.MAX_ACTIVITY); n < history.length(); n++) {
      JSONObject e = history.getJSONObject(n); Incident.ActivityEntry entry = new Incident.ActivityEntry();
      entry.id = e.getString("id"); entry.type = e.getString("type"); entry.actor = e.getString("actor");
      entry.text = e.getString("text"); entry.at = e.getLong("at"); i.activity.add(entry);
    }
    return i;
  }
}
