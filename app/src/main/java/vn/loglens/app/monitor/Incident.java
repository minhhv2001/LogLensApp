package vn.loglens.app.monitor;

import java.util.ArrayList;
import java.util.List;

public final class Incident {
    public String id;
    public String service;
    public String environment;
    public String owner;
    public String status;
    public String source;
    public String assignedDeveloperId = "";
    public String resolutionNote = "";
    public long resolvedAt;
    public boolean read;
    public boolean readKnown;
    public long readAt;
    public String readScope = "";
    public String previousIncidentId = "";
    public String readThroughId = "";
    public long latestSpikeAt;
    public long latestSpikeCount;
    public long statusChangedAt;
    public long lastReminderAt;
    public int spikeWindowSeconds;
    public String project = "";
    public String codeAuthor = "";
    public String codeAuthorSource = "";
    public String sourceHost = "";
    public String release = "";
    public long lastOccurredAt;
    public long lastReceivedAt;
    public long lastEventAt;
    public long analysisDurationMs;
    public long analyzedAt;
    public String analysisProvider = "";
    public String analysisModel = "";
    public String analysisStatus = "";
    public long firstSeen;
    public long lastSeen;
    public long updatedAt;
    public long occurrences;
    public long sampleOccurredAt;
    public boolean simulated;
    public boolean previewOnly;
    public List<Long> occurrenceTimes = new ArrayList<>();
    public List<ActivityEntry> activity = new ArrayList<>();

    public static final class ActivityEntry {
        public String id, type, actor, text;
        public long at;
    }

    public LogAnalyzer.Analysis analysis;
    public String remoteId = "";
    public String remoteBaseUrl = "";
    public String diagnosisEngine = "Quy t\u1eafc offline";
    public String diagnosisNote = "";

    public boolean hasAnalysisResult() {
        return (analysisStatus.isEmpty() || "SUCCEEDED".equals(analysisStatus)) && !"PENDING".equals(diagnosisEngine);
    }

    public boolean open() {
        return !"Đã xử lý".equals(status);
    }

    public boolean critical() {
        return "Nghiêm trọng".equals(analysis.severity);
    }
}
