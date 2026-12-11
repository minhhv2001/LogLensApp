package vn.loglens.app.monitor;

import java.util.ArrayList;
import java.util.List;

public final class Incident {
  public String id, service, environment, owner, status, source;
  public String project = "", codeAuthor = "", codeAuthorSource = "", sourceHost = "", release = "";
  public long lastOccurredAt, lastReceivedAt, lastEventAt, analysisDurationMs;
  public long firstSeen, lastSeen, updatedAt;
  public int occurrences;
  public boolean simulated;
  public List<Long> occurrenceTimes = new ArrayList<>();
  public List<ActivityEntry> activity = new ArrayList<>();
  public static final class ActivityEntry {
    public String id, type, actor, text;
    public long at;
  }
  public LogAnalyzer.Analysis analysis;
  public String remoteId = "", remoteBaseUrl = "", diagnosisEngine = "Quy tắc offline", diagnosisNote = "";

  public boolean open() { return !"Đã xử lý".equals(status); }
  public boolean critical() { return "Nghiêm trọng".equals(analysis.severity); }
}
