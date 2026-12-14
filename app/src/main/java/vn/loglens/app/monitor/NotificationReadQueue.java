package vn.loglens.app.monitor;

import android.content.Context;
import org.json.*;

/** Durable, device/account-scoped acknowledgements, independent of whether an incident was cached. */
public final class NotificationReadQueue {
  private static final String KEY="pendingNotificationReads";
  private NotificationReadQueue(){}
  private static JSONArray rows(Context c)throws JSONException{return new JSONArray(ServerConfig.prefs(c).getString(KEY,"[]"));}
  public static synchronized void incident(Context c,String id)throws JSONException{
    String scope=ServerConfig.notificationScope(c);JSONArray rows=rows(c);
    for(int n=0;n<rows.length();n++){JSONObject row=rows.getJSONObject(n);if(scope.equals(row.getString("scope"))&&id.equals(row.getString("incidentId")))return;}
    if(rows.length()>=1000)throw new JSONException("Quá nhiều xác nhận chưa đồng bộ");
    rows.put(new JSONObject().put("scope",scope).put("incidentId",id));save(c,rows);
    JSONArray seen=new JSONArray(ServerConfig.prefs(c).getString("viewedIncidents:"+scope,"[]"));JSONArray recent=new JSONArray();
    for(int n=Math.max(0,seen.length()-511);n<seen.length();n++)if(!id.equals(seen.getString(n)))recent.put(seen.getString(n));recent.put(id);
    ServerConfig.prefs(c).edit().putString("viewedIncidents:"+scope,recent.toString()).commit();
  }
  public static synchronized boolean wasViewed(Context c,String scope,String id) {
    try{JSONArray seen=new JSONArray(ServerConfig.prefs(c).getString("viewedIncidents:"+scope,"[]"));for(int n=0;n<seen.length();n++)if(id.equals(seen.getString(n)))return true;
      JSONArray pending=rows(c);for(int n=0;n<pending.length();n++){JSONObject row=pending.getJSONObject(n);if(scope.equals(row.getString("scope"))&&id.equals(row.getString("incidentId")))return true;}
    }catch(JSONException invalid){return false;}return false;
  }
  private static void save(Context c,JSONArray rows)throws JSONException{if(!ServerConfig.prefs(c).edit().putString(KEY,rows.toString()).commit())throw new JSONException("Chưa lưu được trạng thái đã xem trên máy");}
  private static synchronized void confirmed(Context c,String scope,String id)throws JSONException{
    JSONArray current=rows(c),kept=new JSONArray();for(int n=0;n<current.length();n++){JSONObject row=current.getJSONObject(n);if(!scope.equals(row.getString("scope"))||!id.equals(row.getString("incidentId")))kept.put(row);}save(c,kept);
  }
  public static void flush(Context c,ServerClient api)throws Exception{
    if(!ServerConfig.hasSession(c)||!api.isCurrent(c))return;
    final String scope=ServerConfig.notificationScope(c);JSONArray pending;
    synchronized(NotificationReadQueue.class){pending=rows(c);}
    int sent=0;
    for(int n=0;n<pending.length()&&sent<20;n++){
      JSONObject row=pending.getJSONObject(n);if(!scope.equals(row.getString("scope")))continue;
      if(!api.isCurrent(c))return;
      JSONObject response=api.readIncidentNotifications(row.getString("incidentId"));
      if(!api.isCurrent(c))return;
      confirmed(c,scope,row.getString("incidentId"));sent++;
      final long unread=response.getLong("unreadCount");
      new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{if(api.isCurrent(c))ServerConfig.unreadNotifications(c,unread);});
    }
  }
}
