package vn.loglens.app.monitor;

import java.util.ArrayList;
import java.util.List;

public final class Incident {
  public String id, service, environment, owner, status, source;
  public String assignedDeveloperId="",resolutionNote="";
  public long resolvedAt;
  public boolean read,readKnown;
  public long readAt;
  public String readScope="";
  public String previousIncidentId="",readThroughId="";
  public long latestSpikeAt,latestSpikeCount,statusChangedAt,lastReminderAt;
  public int spikeWindowSeconds;
  public String project = "", codeAuthor = "", codeAuthorSource = "", sourceHost = "", release = "";
  public long lastOccurredAt, lastReceivedAt, lastEventAt, analysisDurationMs, analyzedAt;
  public String analysisProvider = "", analysisModel = "", analysisStatus = "";
  public long firstSeen, lastSeen, updatedAt;
  public long occurrences, sampleOccurredAt;
  public boolean simulated, previewOnly;
  public List<Long> occurrenceTimes = new ArrayList<>();
  public List<ActivityEntry> activity = new ArrayList<>();
  public static final class ActivityEntry {
    public String id, type, actor, text;
    public long at;
  }
  public LogAnalyzer.Analysis analysis;
  public String remoteId = "", remoteBaseUrl = "", diagnosisEngine = "Quy tắc offline", diagnosisNote = "";

  public boolean hasAnalysisResult() {
    return (analysisStatus.isEmpty() || "SUCCEEDED".equals(analysisStatus)) && !"PENDING".equals(diagnosisEngine);
  }
  public boolean open() { return !"Đã xử lý".equals(status); }
  public boolean critical() { return "Nghiêm trọng".equals(analysis.severity); }
}
