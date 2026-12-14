package vn.loglens.app.monitor;

import android.content.Context;
import java.io.IOException;
import java.util.*;
import org.json.JSONArray;

/** Poll only new inbox rows. Incidents/full logs are fetched by their screens, never as a full-history background scan. */
public final class ServerSync {
  public static final class Batch {
    public String base,scope,expectedAfter,nextAfter;
    ServerClient api;
    public List<Incident> incidents=Collections.emptyList();
    public List<MonitorStore.Alert> notifications;
    public List<String> projects;
    public boolean silent,hasMore;
    public long unread;
    public String registrationWarning="";
  }
  private static String cursorKey(String scope){return "notificationCursor:"+scope;}
  public static Batch fetch(Context c)throws Exception{
    if(!ServerConfig.hasSession(c))throw new IOException("Đăng nhập Dev để nhận thông báo");
    ServerClient api=new ServerClient(c);Batch batch=new Batch();batch.base=api.baseUrl();batch.api=api;batch.scope=ServerConfig.notificationScope(c);
    try{flushReads(c,api);}catch(ServerClient.ApiException failure){if(failure.status==401||failure.status==403)throw failure;}catch(Exception ignored){/* The durable acknowledgement stays queued. New inbox delivery can continue. */}
    batch.expectedAfter=ServerConfig.prefs(c).getString(cursorKey(batch.scope),null);
    if(batch.expectedAfter==null){
      ServerClient.NotificationPage page=api.notificationPage(Collections.singletonMap("read","false"),"");
      batch.notifications=page.notifications;batch.nextAfter=page.latestId.isEmpty()?"0":page.latestId;batch.unread=page.unreadCount;batch.silent=true;
    }else{
      ServerClient.NotificationChanges changes=api.notificationChanges(batch.expectedAfter);
      batch.notifications=changes.page.notifications;batch.nextAfter=changes.nextAfterId;batch.unread=changes.page.unreadCount;batch.hasMore=changes.hasMore;
    }
    long lastCatalog=ServerConfig.prefs(c).getLong("projectsFetchedAt",0);
    if(!ServerConfig.prefs(c).contains("projectsCache")||lastCatalog==0||System.currentTimeMillis()-lastCatalog>3600000)batch.projects=api.projects();
    try{PushSupport.registerIfNeeded(c,api);}catch(Exception failure){batch.registrationWarning="Chưa đăng ký được FCM; tiếp tục nhận thông báo bằng polling.";}
    return batch;
  }
  public static void flushReads(Context c,ServerClient api)throws Exception{NotificationReadQueue.flush(c,api);}
  public static int apply(Context c,Batch batch){
    if(!batch.api.isCurrent(c)||!batch.scope.equals(ServerConfig.notificationScope(c)))return 0;
    String current=ServerConfig.prefs(c).getString(cursorKey(batch.scope),null);
    if(!Objects.equals(current,batch.expectedAfter))return 0; // An overlapping manual/background batch already advanced this inbox.
    for(MonitorStore.Alert notice:batch.notifications){
      if(!batch.silent&&!notice.read&&!NotificationReadQueue.wasViewed(c,batch.scope,notice.incidentId))IncidentNotifications.postAlert(c,notice);
    }
    if(batch.projects!=null)ServerConfig.prefs(c).edit().putString("projectsCache",new JSONArray(batch.projects).toString()).putLong("projectsFetchedAt",System.currentTimeMillis()).apply();
    ServerConfig.unreadNotifications(c,batch.unread);
    ServerConfig.prefs(c).edit().putString(cursorKey(batch.scope),batch.nextAfter).putBoolean("syncHasMore",batch.hasMore)
        .putString("error","").putString("registrationWarning",batch.registrationWarning).putLong("lastSync",System.currentTimeMillis()).apply();
    return batch.notifications.size();
  }
  private ServerSync(){}
}
