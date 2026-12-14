package vn.loglens.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.JSONObject;
import vn.loglens.app.monitor.*;
import static vn.loglens.app.ui.MonitorUi.*;

/** Personal server inbox. Push delivery and the developer's read state are separate. */
final class NotificationListPanel {
  private final Activity activity;
  private final Runnable settings, badge;
  private final Consumer<String> open;
  private final Handler handler=new Handler(Looper.getMainLooper());
  private final ExecutorService executor=Executors.newFixedThreadPool(2);
  private final List<MonitorStore.Alert> rows=new ArrayList<>();
  private final Set<String> cursors=new HashSet<>();
  private LinearLayout target;
  private ServerClient api;
  private String project="Tất cả", environment="Tất cả", readFilter="Tất cả";
  private String nextCursor="",latestId="",error="";
  private long unread;
  private boolean loading,loaded,attempted,closed,markingAll,dirty,countKnown;
  private int generation;
  private Future<?> fetchTask;
  NotificationListPanel(Activity activity,Runnable settings,Runnable badge,Consumer<String> open) {
    this.activity=activity;this.settings=settings;this.badge=badge;this.open=open;
  }
  void invalidate(){dirty=true;}
  void close(){closed=true;cancel();target=null;executor.shutdownNow();}
  void pause(){target=null;if(loading){cancel();loading=false;dirty=true;}}
  private void cancel(){generation++;if(fetchTask!=null)fetchTask.cancel(true);fetchTask=null;}
  void render(LinearLayout parent){
    if(closed)return;target=parent;
    if(api==null||!api.isCurrent(activity)) {
      cancel();api=new ServerClient(activity);rows.clear();cursors.clear();
      nextCursor=latestId=error="";loading=loaded=attempted=markingAll=countKnown=false;dirty=false;
    }
    draw();if((!attempted||dirty)&&!loading&&ServerConfig.configured(activity))load(true);
  }
  private void changed(){cancel();rows.clear();cursors.clear();nextCursor=error="";loaded=loading=attempted=false;load(true);}
  private void choose(String title,String[] choices,String selected,Consumer<String> action){
    new AlertDialog.Builder(activity).setTitle(title).setSingleChoiceItems(choices,Arrays.asList(choices).indexOf(selected),(dialog,n)->{
      dialog.dismiss();action.accept(choices[n]);changed();
    }).setNegativeButton("Hủy",null).show();
  }
  private Map<String,String> filters(){
    Map<String,String> values=new LinkedHashMap<>();
    if(!project.equals("Tất cả"))values.put("project",project);
    if(!environment.equals("Tất cả"))values.put("environment",environment);
    if(!readFilter.equals("Tất cả"))values.put("read",Boolean.toString(readFilter.equals("Đã xem")));
    return values;
  }
  private void load(boolean refresh){
    if(closed||target==null||!ServerConfig.configured(activity)||(!refresh&&(loading||nextCursor.isEmpty())))return;
    cancel();final int ticket=generation;final ServerClient client=api;final String cursor=refresh?"":nextCursor;
    final Map<String,String> filters=filters();
    if(refresh){nextCursor="";cursors.clear();}loading=attempted=true;dirty=false;error="";draw();
    fetchTask=executor.submit(()->{
      try {
        ServerClient.NotificationPage page=client.notificationPage(filters,cursor);
        handler.post(()->{
          if(!current(client)||ticket!=generation)return;
          loading=false;Set<String> ids=new HashSet<>();if(!refresh)for(MonitorStore.Alert a:rows)ids.add(a.remoteId);
          for(MonitorStore.Alert a:page.notifications)if(!ids.add(a.remoteId)){error="API trả trùng thông báo. Thử làm mới.";draw();return;}
          if(!page.nextCursor.isEmpty()&&cursors.contains(page.nextCursor)){error="API lặp trang thông báo. Thử làm mới.";draw();return;}
          if(refresh)rows.clear();rows.addAll(page.notifications);nextCursor=page.nextCursor;
          if(!cursor.isEmpty())cursors.add(cursor);if(!nextCursor.isEmpty())cursors.add(nextCursor);
          latestId=page.latestId;loaded=true;setUnread(page.unreadCount);draw();
        });
      }catch(Exception failure){handler.post(()->{if(!current(client)||ticket!=generation)return;loading=false;error=message(failure);draw();});}
    });
  }
  private boolean current(ServerClient client){return !closed&&!activity.isDestroyed()&&client.isCurrent(activity);}
  private void setUnread(long value){unread=Math.max(0,value);countKnown=true;ServerConfig.unreadNotifications(activity,unread);badge.run();}
  private String message(Exception failure){
    if(failure instanceof ServerClient.ApiException){
      int code=((ServerClient.ApiException)failure).status;
      if(code==401||code==403)return "Phiên đăng nhập đã hết hạn hoặc không có quyền xem hộp thư. Đăng nhập lại bằng tài khoản Dev.";
      if(code==503)return "Hộp thư chưa sẵn sàng. Kiểm tra cấu hình đăng nhập hoặc kết nối dữ liệu trên server.";
      return failure.getMessage();
    }
    return "Chưa tải được thông báo. Kiểm tra kết nối và thử lại.";
  }
  private String date(long value){return new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale.getDefault()).format(new java.util.Date(value));}
  private void opened(MonitorStore.Alert notice){
    open.accept(notice.incidentId);
  }
  private void readAll(){
    if(markingAll||latestId.isEmpty()||loading)return;
    final ServerClient client=api;final String upTo=latestId;markingAll=true;draw();
    executor.submit(()->{
      try {
        JSONObject result=client.readAllNotifications(upTo);final long unreadCount=result.getLong("unreadCount");
        handler.post(()->{
          if(!current(client))return;markingAll=false;setUnread(unreadCount);dirty=true;
          if(target!=null)load(true);
        });
      }catch(Exception failure){handler.post(()->{if(!current(client))return;markingAll=false;error="Chưa xác nhận đọc tất cả. Thử lại sau.";draw();});}
    });
  }
  private void draw(){
    if(target==null||closed)return;target.removeAllViews();
    LinearLayout heading=row(activity);heading.addView(text(activity,countKnown?"Hộp thư · "+unread+" chưa xem":"Hộp thư của bạn",17,INK,true),new LinearLayout.LayoutParams(0,-2,1));
    TextView refresh=button(activity,loading?"Đang tải…":"Làm mới",false,()->load(true));refresh.setEnabled(!loading&&!markingAll);heading.addView(refresh);target.addView(heading);gap(target,8);target.addView(muted(activity,"Thông báo được đánh dấu đã xem theo tài khoản Dev."));gap(target,12);
    if(!ServerConfig.configured(activity)){target.addView(muted(activity,"Kết nối server để nhận danh sách thông báo."));gap(target,10);target.addView(button(activity,"Cấu hình server",true,settings));return;}
    LinearLayout status=row(activity);
    for(String state:new String[]{"Tất cả","Chưa xem","Đã xem"}){
      TextView choice=button(activity,state,readFilter.equals(state),()->{readFilter=state;changed();});
      LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);if(status.getChildCount()>0)params.leftMargin=dp(activity,5);status.addView(choice,params);
    }
    target.addView(status);gap(target,8);LinearLayout filters=row(activity);
    TextView projects=button(activity,"Dự án: "+project+" ▾",false,()->{
      String[] choices=new String[ProjectCatalog.PROJECTS.length+1];choices[0]="Tất cả";System.arraycopy(ProjectCatalog.PROJECTS,0,choices,1,ProjectCatalog.PROJECTS.length);
      choose("Dự án",choices,project,value->project=value);
    });
    filters.addView(projects,new LinearLayout.LayoutParams(0,-2,1));
    TextView environments=button(activity,"Môi trường: "+environment+" ▾",false,()->choose("Môi trường",new String[]{"Tất cả","TEST","STAGING","PRODUCTION"},environment,value->environment=value));
    LinearLayout.LayoutParams envParams=new LinearLayout.LayoutParams(0,-2,1);envParams.leftMargin=dp(activity,5);filters.addView(environments,envParams);target.addView(filters);gap(target,10);
    TextView all=button(activity,markingAll?"Đang cập nhật…":"Đánh dấu tất cả đã xem",false,this::readAll);
    all.setEnabled(countKnown&&unread>0&&!latestId.isEmpty()&&!loading&&!markingAll);target.addView(all,lp(activity,-1,-2));gap(target,12);
    if(!error.isEmpty()){
      LinearLayout warning=card(activity);warning.addView(text(activity,error,13,RED,true));gap(warning,8);
      if(!rows.isEmpty()){warning.addView(muted(activity,"Đang hiển thị lần tải trước."));gap(warning,8);}
      warning.addView(button(activity,"Thử lại",true,()->load(!loaded||nextCursor.isEmpty())));warning.addView(button(activity,"Cấu hình server",false,settings));addCard(target,warning);
    }
    for(MonitorStore.Alert notice:rows){
      LinearLayout item=card(activity);item.addView(pill(activity,notice.read?"Đã xem":"● Chưa xem",notice.read?MUTED:BRAND,notice.read?CANVAS:SOFT));gap(item,10);
      item.addView(text(activity,notice.title.isEmpty()?"Sự cố #"+notice.incidentId:notice.title,17,INK,true));gap(item,6);
      item.addView(text(activity,notice.project+" · "+notice.environment,12,BRAND,true));gap(item,6);
      TextView preview=muted(activity,notice.body);preview.setMaxLines(3);item.addView(preview);gap(item,8);
      item.addView(muted(activity,"Gửi đến "+notice.recipient+" · "+date(notice.createdAt)));
      if(notice.read && notice.readAt>0){gap(item,5);item.addView(muted(activity,"Đã xem lúc: "+date(notice.readAt)));}gap(item,10);
      item.addView(button(activity,"Mở chi tiết lỗi & AI",true,()->opened(notice)));item.setOnClickListener(v->opened(notice));item.setFocusable(true);
      item.setContentDescription("Thông báo "+notice.remoteId+", "+notice.title+", "+(notice.read?"đã xem":"chưa xem"));addCard(target,item);
    }
    if(loaded&&rows.isEmpty()&&!loading&&error.isEmpty()){
      LinearLayout empty=card(activity);empty.addView(text(activity,"Chưa có thông báo",17,INK,true));gap(empty,8);empty.addView(muted(activity,"Thông báo xuất hiện ngay khi server nhận lỗi, kể cả khi chưa có phân tích AI. Kiểm tra bộ lọc nếu chưa thấy kết quả."));addCard(target,empty);
    }
    if(!nextCursor.isEmpty()){
      TextView more=button(activity,loading?"Đang tải…":"Tải thêm thông báo",false,()->load(false));more.setEnabled(!loading&&!markingAll);target.addView(more,lp(activity,-1,-2));
    }else if(loaded&&!rows.isEmpty()&&!loading&&error.isEmpty())target.addView(muted(activity,"Đã hiển thị hết kết quả theo bộ lọc."));
  }
}
