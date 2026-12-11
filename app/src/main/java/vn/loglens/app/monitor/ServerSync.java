package vn.loglens.app.monitor;

import android.content.Context;
import java.util.*;
import org.json.JSONArray;

/** Fetch off the main thread, apply on the main thread. A failed page never replaces the cache. */
public final class ServerSync {
  public static final class Batch {
    public String base;
    ServerClient api;
    public List<Incident> incidents;
    public List<MonitorStore.Alert> notifications;
    public List<String> projects;
  }
  public static Batch fetch(Context c) throws Exception {
    ServerClient api = new ServerClient(c); Batch batch = new Batch(); batch.base = api.baseUrl(); batch.api = api;
    flushReads(c, api);
    batch.incidents = api.fetch();
    if (ServerConfig.inbox(c)) batch.notifications = api.notifications();
    if (ServerConfig.projects(c)) batch.projects = api.projects();
    PushSupport.registerIfNeeded(c, api);
    return batch;
  }
  public static void flushReads(Context c, ServerClient api) throws Exception {
    if (!ServerConfig.inbox(c)) return;
    for (MonitorStore.Alert a : new MonitorStore(c).alerts()) if (a.pendingRead && a.remoteBaseUrl.equals(api.baseUrl())) {
      api.read(a);
      new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> new MonitorStore(c).readConfirmed(a.id, a.remoteBaseUrl));
    }
  }
  public static int apply(Context c, Batch b) {
    if (!b.api.isCurrent(c)) return 0;
    MonitorStore store = new MonitorStore(c);
    for (Incident i : b.incidents) {
      boolean fresh = store.upsertRemote(i, b.notifications == null);
      if (fresh && b.notifications == null) IncidentNotifications.post(c, i);
    }
    if (b.notifications != null) for (MonitorStore.Alert a : b.notifications) {
      boolean known = false; for (MonitorStore.Alert old : store.alerts()) if (old.remoteId.equals(a.remoteId) && old.remoteBaseUrl.equals(a.remoteBaseUrl)) known = true;
      store.upsertAlert(a);
      if (!known && !a.read) {
        Incident incident = store.incident(a.incidentId);
        if (incident != null) IncidentNotifications.post(c, incident); else IncidentNotifications.pending(c, a.incidentId, b.base);
      }
    }
    if (b.projects != null) ServerConfig.prefs(c).edit().putString("projectsCache", new JSONArray(b.projects).toString()).apply();
    ServerConfig.prefs(c).edit().putString("error", "").putLong("lastSync", System.currentTimeMillis()).apply(); return b.incidents.size();
  }
  private ServerSync() {}
}
