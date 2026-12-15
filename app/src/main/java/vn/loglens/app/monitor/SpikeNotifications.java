package vn.loglens.app.monitor;

import android.app.*;
import android.content.Context;
import android.graphics.drawable.Icon;
import org.json.*;
import vn.loglens.app.AppPreferences;
import vn.loglens.app.R;

/** A fresh spike can notify after the incident was viewed. Polling/FCM retries share one presentation fence. */
public final class SpikeNotifications {
  private SpikeNotifications(){}
  public static String summary(Context context,long count,int seconds){
    Context localized=AppPreferences.wrap(context);
    String period=localized.getString(seconds%60==0?R.string.spike_minutes:R.string.spike_seconds,seconds%60==0?seconds/60:seconds);
    return localized.getString(R.string.spike_count_window,count,period);
  }
  public static synchronized void post(Context c,String id,String base,String project,String environment,String author,String severity,String analysisStatus,String previous,long count,int seconds,long at){
    IncidentNotifications.channels(c);if(!IncidentNotifications.allowed(c)||count<2||seconds<1||seconds>86400||at<=0)return;
    if(!claim(c,id,base,at))return;
    Context localized=AppPreferences.wrap(c);String system=compact(project,35),env=compact(environment,15).toUpperCase(java.util.Locale.ROOT),dev=compact(author,55);
    if(env.equals("PRO")||env.equals("PROD"))env="PRODUCTION";if(!(env.equals("TEST")||env.equals("STAGING")||env.equals("PRODUCTION")))env="";
    String normal=localized.getString(R.string.notification_banner_title,IncidentNotifications.severityLabel(localized,severity,analysisStatus),system.isEmpty()?localized.getString(R.string.notification_banner_system):system)+(env.isEmpty()?"":" · "+env);
    String title=localized.getString(R.string.spike_banner_title,normal);
    String developer=dev.isEmpty()||dev.equalsIgnoreCase(ProjectCatalog.UNKNOWN)?localized.getString(R.string.notification_banner_unknown_dev):localized.getString(R.string.notification_banner_dev,dev);
    String body=summary(localized,count,seconds)+" · "+developer;
    Notification alert=new Notification.Builder(c,IncidentNotifications.ALERTS).setSmallIcon(R.drawable.ic_notification).setLargeIcon(Icon.createWithResource(c,R.drawable.ic_loglens)).setColor(0xFFB66C1F)
        .setContentTitle(title).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body)).setWhen(at).setShowWhen(true).setCategory(Notification.CATEGORY_ERROR).setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setOnlyAlertOnce(false)
        .setContentIntent(IncidentNotifications.contentIntent(c,id,base==null||base.isEmpty()?ServerConfig.url(c):base)).build();
    c.getSystemService(NotificationManager.class).notify(id+":spike",0,alert);
  }
  private static boolean claim(Context c,String id,String base,long at){
    String key=ServerConfig.notificationScope(c)+"|"+(base==null?"":base)+"|"+id;
    try{JSONArray old=new JSONArray(ServerConfig.prefs(c).getString("spikePresentation","[]")),kept=new JSONArray();for(int n=0;n<old.length();n++){JSONObject item=old.getJSONObject(n);if(key.equals(item.optString("key"))){if(item.optLong("at")>=at)return false;}else kept.put(item);}while(kept.length()>=512)kept.remove(0);kept.put(new JSONObject().put("key",key).put("at",at));ServerConfig.prefs(c).edit().putString("spikePresentation",kept.toString()).apply();}catch(JSONException ignored){}return true;
  }
  private static String compact(String value,int max){if(value==null)return "";String text=value.replaceAll("\\s+"," ").trim();int count=text.codePointCount(0,text.length());return count<=max?text:text.substring(0,text.offsetByCodePoints(0,max-1))+"…";}
}
