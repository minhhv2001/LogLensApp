package vn.loglens.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.Gravity;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import vn.loglens.app.monitor.*;
import static vn.loglens.app.ui.MonitorUi.*;

/** Real API dashboard. A failed request never becomes a zero or a sample chart. */
final class DashboardPanel {
  interface Actions {
    void list(String project, String environment, long from, long to, String status, String severity);
    void detail(String id);
  }
  private final Activity activity;
  private final Runnable redraw, settings;
  private final Actions actions;
  private String project = "Tất cả", environment = "Tất cả";
  private long window = 24 * 3600000L, from, to, receivedAt;
  private DashboardData data;
  private String attemptedKey = "", error = "";
  private boolean loading, closed, visible, backendConnected;
  private int generation;
  private final Handler handler = new Handler(android.os.Looper.getMainLooper());
  private final Runnable refresh = () -> { if (!closed && visible) load(true); };
  DashboardPanel(Activity activity, Runnable redraw, Runnable settings, Actions actions) {
    this.activity = activity; this.redraw = redraw; this.settings = settings; this.actions = actions;
  }
  void invalidate() { attemptedKey=""; }
  void close() { closed = true; generation++; handler.removeCallbacks(refresh); }
  void pause() { visible = false; handler.removeCallbacks(refresh); }
  void resume() { if (data != null && System.currentTimeMillis() - receivedAt > 60000) attemptedKey = ""; }
  private String key() { return ServerConfig.url(activity) + "|" + ServerConfig.key(activity) + "|" + project + "|" + environment + "|" + window; }
  private boolean configured() { return ServerConfig.configured(activity); }
  void render(LinearLayout parent) { render(parent, false); }
  void renderStatistics(LinearLayout parent) { render(parent, true); }
  private void render(LinearLayout parent, boolean statistics) {
    visible = true;
    if (data != null && !loading) { handler.removeCallbacks(refresh); handler.postDelayed(refresh,60000); }
    if (!key().equals(attemptedKey)) { data = null; error = ""; backendConnected=false; if (configured()) load(false); }
    parent.addView(label(activity, statistics ? "PHÂN TÍCH VẬN HÀNH" : "GIÁM SÁT VẬN HÀNH")); gap(parent, 6);
    LinearLayout heading = row(activity);
    heading.addView(text(activity,statistics ? "Thống kê" : "Tổng quan",28,INK,true), new LinearLayout.LayoutParams(0,-2,1));
    TextView reload = button(activity, loading ? "Đang tải…" : "Làm mới", false, () -> load(true)); reload.setEnabled(!loading); heading.addView(reload);
    parent.addView(heading); gap(parent, 8);
    parent.addView(muted(activity,statistics ? "Hiểu nhịp lỗi. Theo dõi hiệu quả xử lý." : "Theo dõi exception, mức độ ảnh hưởng và tiến độ xử lý.")); gap(parent, 18);
    LinearLayout filters = row(activity);
    String[] projects = new String[ProjectCatalog.PROJECTS.length + 1]; projects[0] = "Tất cả";
    System.arraycopy(ProjectCatalog.PROJECTS,0,projects,1,ProjectCatalog.PROJECTS.length);
    select(filters,"Dự án",project,projects,v -> { project=v; changed(); });
    select(filters,"Môi trường",environment,new String[]{"Tất cả","TEST","STAGING","PRODUCTION"},v -> { environment=v; changed(); });
    parent.addView(filters); gap(parent,8);
    LinearLayout periods = row(activity);
    for (int n=0;n<3;n++) {
      final long duration = new long[]{24 * 3600000L,7 * 86400000L,30 * 86400000L}[n];
      TextView b=button(activity,new String[]{"24 giờ","7 ngày","30 ngày"}[n],window==duration,()->{window=duration;changed();});
      LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1); if(n>0)p.leftMargin=dp(activity,6); periods.addView(b,p);
    }
    parent.addView(periods); gap(parent,15);
    LinearLayout connection=card(activity);
    connection.addView(pill(activity, loading ? "● ĐANG CẬP NHẬT" : data != null && error.isEmpty() ? "● ĐÃ KẾT NỐI API" : backendConnected ? "● ĐÃ KẾT NỐI SERVER" : "● CHƯA CÓ DỮ LIỆU MỚI",backendConnected || (data!=null&&error.isEmpty())?GREEN:AMBER,CANVAS)); gap(connection,8);
    connection.addView(muted(activity,receivedAt>0&&data!=null?"Cập nhật: "+date(receivedAt)+" · Tự làm mới mỗi phút khi mở màn này":"Số liệu được lấy từ server LogLens."));
    if (!configured()) { gap(connection,12); connection.addView(text(activity,"Kết nối server để bắt đầu",17,INK,true)); gap(connection,6);
      connection.addView(muted(activity,"Cấu hình URL backend và token tài khoản để tải số liệu thật.")); gap(connection,12);
      connection.addView(button(activity,"Cấu hình kết nối",true,settings));
    } else if (!error.isEmpty()) { gap(connection,10); connection.addView(text(activity,error,13,RED,true)); gap(connection,8);
      connection.addView(muted(activity,data==null?"Chưa thể hiển thị số liệu. Kiểm tra kết nối hoặc API dashboard.":"Đang hiển thị lần tải thành công trước; số liệu có thể đã thay đổi.")); gap(connection,10);
      connection.addView(button(activity,"Thử lại",true,()->load(true))); gap(connection,8); connection.addView(button(activity,"Cấu hình server",false,settings));
    }
    addCard(parent,connection);
    if (statistics) { statisticsContent(parent, data); return; }
    if (data == null) {
      LinearLayout c=card(activity); c.addView(text(activity,loading?"Đang lấy số liệu tổng quan…":"Chưa có số liệu để hiển thị",17,INK,true)); gap(c,8);
      c.addView(muted(activity,"Các thống kê, biểu đồ và lỗi ưu tiên sẽ xuất hiện khi API trả dữ liệu.")); addCard(parent,c); return;
    }
    DashboardData d=data;
    LinearLayout hero=card(activity); round(hero,0xFF242B57,18,false);
    hero.addView(text(activity,"TỔNG SỰ CỐ ĐÃ GOM",11,0xFFCCD4EE,true)); gap(hero,7);
    hero.addView(text(activity,number(d.total),38,WHITE,true)); gap(hero,5);
    hero.addView(text(activity,"Đã phân tích: "+number(d.analyzed)+" / "+number(d.total),13,WHITE,false)); gap(hero,7);
    hero.addView(text(activity,"Sự cố có lần phát sinh gần nhất trong khoảng đã chọn.",11,0xFFCCD4EE,false)); addCard(parent,hero);
    LinearLayout metrics=row(activity);
    metric(metrics,d.fresh,"Chưa xử lý",RED,()->open("Mới","Tất cả")); metric(metrics,d.processing,"Đang xử lý",AMBER,()->open("Đang xử lý","Tất cả")); parent.addView(metrics); gap(parent,10);
    metrics=row(activity); metric(metrics,d.resolved,"Đã xử lý",GREEN,()->open("Đã xử lý","Tất cả"));
    LinearLayout duplicate=card(activity); duplicate.addView(text(activity,d.duplicateEvents==null?"—":number(d.duplicateEvents),27,BRAND,true)); gap(duplicate,4);
    duplicate.addView(text(activity,"Lượt lỗi lặp",12,INK,true)); gap(duplicate,4); duplicate.addView(muted(activity,d.duplicateEvents==null?"Chưa có thống kê từ server":"Tổng lượt lặp của các sự cố đang lọc")); half(metrics,duplicate); parent.addView(metrics); gap(parent,12);
    if(d.total==0) { LinearLayout c=card(activity); c.addView(text(activity,"Không có lỗi trong bộ lọc này",17,GREEN,true)); gap(c,6); c.addView(muted(activity,"Thử chọn dự án, môi trường hoặc khoảng thời gian khác.")); addCard(parent,c); }
    LinearLayout severity=card(activity); severity.addView(text(activity,"Mức độ lỗi sau phân tích",17,INK,true)); gap(severity,13);
    String[] names={"Nghiêm trọng","Cao","Trung bình","Thấp","Chưa phân loại"}; int[] colors={RED,AMBER,BRAND,GREEN,MUTED};
    for(int n=0;n<names.length;n++){ final String name=names[n]; distribution(severity,name,d.levels[n],d.total,colors[n]); severity.getChildAt(severity.getChildCount()-1).setOnClickListener(v->open("Tất cả",name)); }
    addCard(parent,severity);
    chart(parent,"Sự cố theo lần phát sinh gần nhất",d.trend); chart(parent,"Lỗi theo dự án",d.projects);
    LinearLayout h=row(activity); h.addView(text(activity,"Ưu tiên xử lý",18,INK,true),new LinearLayout.LayoutParams(0,-2,1)); h.addView(button(activity,"Tất cả →",false,()->open("Tất cả","Tất cả"))); parent.addView(h); gap(parent,10);
    if(d.priority.isEmpty()) { LinearLayout c=card(activity); c.addView(muted(activity,"Không có lỗi cần ưu tiên trong bộ lọc hiện tại.")); addCard(parent,c); }
    for(DashboardData.Priority i:d.priority) {
      LinearLayout c=card(activity); c.addView(pill(activity,i.project+" · "+i.environment,BRAND,SOFT)); gap(c,10);
      c.addView(text(activity,i.summary,16,INK,true)); gap(c,7); c.addView(text(activity,levelName(i.severity)+" · "+("IN_PROGRESS".equals(i.status)?"Đang xử lý":"Chưa xử lý"),12,"CRITICAL".equals(i.severity)?RED:AMBER,true));
      if(!i.location.isEmpty()){gap(c,7);c.addView(muted(activity,i.location));} gap(c,7);
      c.addView(muted(activity,(i.assignee.isEmpty()?"Chưa có người tiếp nhận":i.assignee)+" · "+date(i.occurredAt))); gap(c,12);
      c.addView(button(activity,"Xem chẩn đoán →",false,()->actions.detail(i.id))); addCard(parent,c);
    }
  }
  private void statisticsContent(LinearLayout parent, DashboardData d) {
    LinearLayout hero = card(activity);
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFF202947, 0xFF4940A5});
    bg.setCornerRadius(dp(activity,18)); hero.setBackground(bg);
    hero.addView(text(activity,"LỖI TRONG KHOẢNG ĐÃ CHỌN",10,0xFFCCD4EE,true)); gap(hero,10);
    LinearLayout overview = row(activity);
    overview.addView(text(activity,d == null ? "—" : number(d.total),38,WHITE,true),new LinearLayout.LayoutParams(0,-2,1));
    LinearLayout rate = column(activity); rate.setGravity(Gravity.END);
    rate.addView(text(activity,d == null ? "—" : percent(d.resolved,d.total),26,WHITE,true));
    rate.addView(text(activity,"Tỉ lệ đã xử lý",11,0xFFCCD4EE,false)); overview.addView(rate); hero.addView(overview); gap(hero,14);
    hero.addView(text(activity,d == null ? "Chờ số liệu từ server" : number(d.resolved)+" đã xử lý  ·  "+number(d.fresh+d.processing)+" cần xử lý",12,WHITE,false)); addCard(parent,hero);
    LinearLayout metrics = row(activity);
    statMetric(metrics,d == null ? "—" : number(d.analyzed),"Đã phân tích",d == null ? "Chưa có số liệu" : percent(d.analyzed,d.total)+" tổng lỗi",BRAND);
    statMetric(metrics,d == null ? "—" : number(d.levels[0]+d.levels[1]),"Nghiêm trọng / Cao","Theo mức độ phân tích",RED);
    parent.addView(metrics); gap(parent,12);

    LinearLayout trend = chartCard("Xu hướng lỗi","Số lỗi theo từng mốc trong khoảng đã chọn.");
    trend.addView(new DashboardCharts.Trend(activity,d == null ? null : d.trend),lp(activity,-1,230)); gap(trend,6);
    if(d != null && d.trend != null && !d.trend.isEmpty()) {
      DashboardData.Bucket peak = d.trend.get(0); for(DashboardData.Bucket b:d.trend) if(b.count>peak.count)peak=b;
      trend.addView(pill(activity,"Đỉnh: "+peak.label+" · "+number(peak.count)+" lỗi",BRAND,SOFT)); gap(trend,8);
      trend.addView(muted(activity,"Chạm biểu đồ để xem số lỗi tại từng mốc."));
    }
    addCard(parent,trend);

    LinearLayout levels = chartCard("Cơ cấu mức độ","Phân loại theo kết quả phân tích lỗi.");
    levels.addView(new DashboardCharts.Donut(activity,d == null ? null : d.levels,d == null ? 0 : d.total),lp(activity,-1,205));
    String[] names={"Nghiêm trọng","Cao","Trung bình","Thấp","Chưa phân loại"};
    for(int n=0;n<names.length;n++) {
      final String selected=names[n]; long count=d == null ? 0 : d.levels[n];
      legend(levels,names[n],d == null ? "—" : number(count),d == null ? "" : percent(count,d.total),DashboardCharts.LEVEL_COLORS[n],d == null ? null : ()->open("Tất cả",selected));
    }
    addCard(parent,levels);

    LinearLayout status = chartCard("Tiến độ xử lý","Theo trạng thái hiện tại của các lỗi trong bộ lọc.");
    status.addView(new DashboardCharts.Status(activity,d == null ? null : new long[]{d.fresh,d.processing,d.resolved},d == null ? 0 : d.total),lp(activity,-1,26)); gap(status,14);
    String[] states={"Chưa xử lý","Đang xử lý","Đã xử lý"}, filters={"Mới","Đang xử lý","Đã xử lý"};
    long[] counts=d == null ? new long[3] : new long[]{d.fresh,d.processing,d.resolved}; int[] colors={RED,AMBER,GREEN};
    for(int n=0;n<states.length;n++){final String selected=filters[n];legend(status,states[n],d == null ? "—" : number(counts[n]),d == null ? "" : percent(counts[n],d.total),colors[n],d == null ? null : ()->open(selected,"Tất cả"));}
    addCard(parent,status);

    LinearLayout projects = chartCard("Phân bố theo dự án","So sánh số lỗi giữa các dự án trong cùng bộ lọc.");
    java.util.List<DashboardData.Bucket> sorted = null;
    if(d != null && d.projects != null) { sorted=new java.util.ArrayList<>(d.projects); sorted.sort((a,b)->Long.compare(b.count,a.count)); }
    projects.addView(new DashboardCharts.Projects(activity,sorted),lp(activity,-1,sorted == null || sorted.isEmpty() ? 145 : sorted.size()*43+10));
    addCard(parent,projects);
    parent.addView(muted(activity,"Thống kê theo bản ghi lỗi server nhận được, cùng dự án, môi trường và khoảng thời gian đã chọn. Lỗi chưa được phân loại hiển thị riêng."));
  }
  private LinearLayout chartCard(String title,String subtitle) {
    LinearLayout c=card(activity); c.addView(text(activity,title,17,INK,true));gap(c,5);c.addView(muted(activity,subtitle));gap(c,13);return c;
  }
  private void statMetric(LinearLayout parent,String value,String title,String caption,int color) {
    LinearLayout c=card(activity);c.addView(text(activity,value,27,color,true));gap(c,5);c.addView(text(activity,title,12,INK,true));gap(c,5);c.addView(muted(activity,caption));half(parent,c);
  }
  private void legend(LinearLayout parent,String title,String value,String ratio,int color,Runnable action) {
    LinearLayout r=row(activity);r.setPadding(0,dp(activity,10),0,dp(activity,10));
    android.view.View dot=new android.view.View(activity);round(dot,color,3,false);r.addView(dot,lp(activity,9,9));
    TextView name=text(activity,title,12,INK,false);name.setPadding(dp(activity,10),0,0,0);r.addView(name,new LinearLayout.LayoutParams(0,-2,1));
    r.addView(text(activity,value,14,INK,true));TextView share=text(activity,ratio,11,MUTED,false);share.setGravity(Gravity.END);r.addView(share,lp(activity,62,-2));
    if(action!=null){r.setOnClickListener(v->action.run());r.setFocusable(true);r.setContentDescription(title+", "+value+" lỗi, "+ratio+", xem danh sách");}parent.addView(r);
  }
  private String percent(long value,long total) { return total == 0 ? "0%" : String.format(Locale.forLanguageTag("vi-VN"),"%.1f%%",100.0*value/total); }
  private void changed(){ generation++; loading=false; attemptedKey=""; data=null; error=""; handler.removeCallbacks(refresh); redraw.run(); }
  private void open(String status,String severity){actions.list(project,environment,from,to,status,severity);}
  private void load(boolean force) {
    if(closed||!configured()||loading)return; String requestKey=key(); if(!force&&requestKey.equals(attemptedKey))return;
    if(!requestKey.equals(attemptedKey))data=null; attemptedKey=requestKey; loading=true; error="";
    final int request=++generation; final String p=project,e=environment; final long end=System.currentTimeMillis(),start=end-window;
    final ServerClient api;
    try{api=new ServerClient(activity);}catch(Exception ex){loading=false;error="Cấu hình server chưa hợp lệ.";return;}
    new Thread(()->{
      DashboardData result=null; String failure=""; boolean denied=false, connected=false;
      try{api.health();connected=true;result=api.dashboard(p,e,start,end);}catch(Exception ex){denied=ex instanceof ServerClient.ApiException && (((ServerClient.ApiException)ex).status==401 || ((ServerClient.ApiException)ex).status==403);failure=connected && ex instanceof ServerClient.ApiException && ((ServerClient.ApiException)ex).status==404 ? "Server đã kết nối, API dashboard chưa được triển khai (404)." : ex instanceof ServerClient.ApiException?ex.getMessage():"Không tải được dashboard. Kiểm tra kết nối hoặc cấu trúc dữ liệu API.";}
      final DashboardData response=result; final String message=failure; final boolean clear=denied; final boolean reached=connected;
      activity.runOnUiThread(()->{
        if(closed||activity.isDestroyed()||request!=generation)return;
        loading=false;
        if(!api.isCurrent(activity)||!key().equals(requestKey)){attemptedKey="";data=null;redraw.run();return;}
        backendConnected=reached; error=message; if(clear)data=null;
        if(response!=null){data=response;from=start;to=end;receivedAt=System.currentTimeMillis();}
        redraw.run(); handler.removeCallbacks(refresh);if(visible)handler.postDelayed(refresh,60000);
      });
    },"loglens-dashboard").start();
    if(force)redraw.run();
  }
  private void chart(LinearLayout parent,String title,List<DashboardData.Bucket> values){
    LinearLayout c=card(activity);c.addView(text(activity,title,17,INK,true));gap(c,13);
    if(values==null)c.addView(muted(activity,"Server chưa cung cấp dữ liệu biểu đồ."));
    else if(values.isEmpty())c.addView(muted(activity,"Không có dữ liệu trong khoảng đã chọn."));
    else{long max=1;for(DashboardData.Bucket b:values)max=Math.max(max,b.count);for(DashboardData.Bucket b:values)distribution(c,b.label,b.count,max,BRAND);}
    addCard(parent,c);
  }
  private void distribution(LinearLayout parent,String name,long count,long max,int color){
    LinearLayout item=column(activity);LinearLayout r=row(activity);r.addView(text(activity,name,12,INK,false),new LinearLayout.LayoutParams(0,-2,1));r.addView(text(activity,number(count),14,color,true));item.addView(r);gap(item,6);
    android.widget.ProgressBar bar=new android.widget.ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);bar.setProgress(max==0?0:(int)(1000.0*count/max));bar.setProgressTintList(android.content.res.ColorStateList.valueOf(color));item.addView(bar,lp(activity,-1,5));gap(item,13);parent.addView(item);
  }
  private void metric(LinearLayout row,long count,String name,int color,Runnable action){LinearLayout c=card(activity);c.addView(text(activity,number(count),27,color,true));gap(c,4);c.addView(text(activity,name,12,INK,true));gap(c,4);c.addView(muted(activity,"Xem danh sách →"));c.setOnClickListener(v->action.run());half(row,c);}
  private void half(LinearLayout row,LinearLayout child){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(row.getChildCount()>0)p.leftMargin=dp(activity,10);row.addView(child,p);}
  private void select(LinearLayout row,String label,String selected,String[] values,java.util.function.Consumer<String> pick){TextView b=button(activity,label+": "+selected+" ▾",false,()->new AlertDialog.Builder(activity).setTitle(label).setItems(values,(d,n)->pick.accept(values[n])).show());b.setTextSize(11);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(row.getChildCount()>0)p.leftMargin=dp(activity,6);row.addView(b,p);}
  private String levelName(String value){
    switch(value){case "CRITICAL":return "Nghiêm trọng";case "HIGH":return "Cao";case "MEDIUM":return "Trung bình";case "LOW":return "Thấp";default:return "Chưa phân loại";}
  }
  private String date(long at){return new SimpleDateFormat("dd/MM HH:mm",Locale.getDefault()).format(new Date(at));}
  private String number(long value){return java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value);}
}
