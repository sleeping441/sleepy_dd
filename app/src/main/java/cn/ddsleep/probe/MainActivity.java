package cn.ddsleep.probe;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity {
    static final int BG=0xff101326,CARD=0xff1c213c,SUB=0xff2b3256,FIELD=0xff10152b;
    static final int INK=0xfff5f4ff,SOFT=0xffbdc4e0,ACCENT=0xffc1bfff,GOLD=0xffffdeaa,TEAL=0xff99e4d3;
    final Handler handler=new Handler(Looper.getMainLooper());
    private final Avatars avatars=new Avatars(this);
    final List<Plan> plans=new ArrayList<>();
    private ScrollView scroll;
    private LinearLayout roster,shareBar;
    private String pendingShare;
    private Editor editor;
    private TextView summary,report,events,permission,levelLabel,modeHint,sortHint;
    private Button monitor,addButton,settings,notifyTest;
    private Switch inside,wifi;
    private CheckBox web;
    private SeekBar level;
    private boolean running;
    private Runnable then;
    private SharedPreferences prefs;
    int dp(int n) {return Math.round(getResources().getDisplayMetrics().density*n);}
    GradientDrawable shape(int color,int radius) {
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    <T extends View> T add(LinearLayout host,T v,int gap) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(gap);host.addView(v,lp);return v;
    }
    <T extends View> T weight(T v,float share,int left) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(share>0?0:-2,-2,share);
        lp.leftMargin=dp(left);v.setLayoutParams(lp);return v;
    }
    LinearLayout column() {
        LinearLayout ll=new LinearLayout(this);ll.setOrientation(LinearLayout.VERTICAL);return ll;
    }
    LinearLayout row(LinearLayout host,int gap) {
        LinearLayout r=add(host,new LinearLayout(this),gap);r.setGravity(Gravity.CENTER_VERTICAL);return r;
    }
    LinearLayout card(LinearLayout host,int gap) {
        LinearLayout c=add(host,column(),gap);c.setPadding(dp(16),dp(14),dp(16),dp(16));
        c.setBackground(shape(CARD,20));return c;
    }
    TextView text(LinearLayout host,String value,int size,int color,boolean bold,int gap) {
        TextView t=add(host,new TextView(this),gap);
        t.setText(value);t.setTextColor(color);t.setTextSize(size);t.setLineSpacing(dp(2),1.04f);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    Button btn(LinearLayout host,String label,int color,int ink,int gap,View.OnClickListener listener) {
        Button b=add(host,new Button(this),gap);
        b.setText(label);b.setTextSize(15);b.setTextColor(ink);
        b.setAllCaps(false);b.setMinimumWidth(0);b.setMinWidth(0);
        b.setMinimumHeight(dp(46));b.setMinHeight(dp(46));
        b.setPadding(dp(10),dp(7),dp(10),dp(7));b.setStateListAnimator(null);
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x406c78ca),shape(color,14),shape(INK,14)));
        b.setOnClickListener(listener);return b;
    }
    Switch toggle(LinearLayout host,String title,boolean checked) {
        Switch s=add(host,new Switch(this),0);s.setText(title);s.setTextSize(16);
        s.setTextColor(INK);s.setMinHeight(dp(46));s.setChecked(checked);return s;
    }
    void toast(String s) {Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void enable(View v,boolean on) {
        v.setEnabled(on);
        if(v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++) enable(g.getChildAt(i),on);
        }
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        Notices.channels(this);
        prefs=Probe.prefs(this);
        try {plans.addAll(Plans.read(this));}
        catch(IllegalStateException bad) {toast("配置无法读取，已保留原始数据");finish();return;}
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            int bottom=insets.getSystemWindowInsetBottom();
            if(Build.VERSION.SDK_INT>=30) bottom=insets.getInsets(WindowInsets.Type.ime()|WindowInsets.Type.systemBars()).bottom;
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),bottom);
            return insets;
        });
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        LinearLayout page=column();
        page.setPadding(dp(18),dp(21),dp(18),dp(32));
        scroll.addView(page,new ScrollView.LayoutParams(-1,-2));
        TextView title=text(page,"dd睡眠室",24,INK,true,0);
        title.setGravity(Gravity.CENTER_VERTICAL);
        Drawable icon=getDrawable(getApplicationInfo().icon);
        if(icon!=null) {
            icon.setBounds(0,0,dp(48),dp(48));
            title.setCompoundDrawables(icon,null,null,null);
            title.setCompoundDrawablePadding(dp(10));
        }
        summary=text(page,"",14,TEAL,false,16);
        monitor=btn(page,"开始监听",ACCENT,FIELD,8,v -> {
            if(!TimerService.status.isEmpty()) startService(new Intent(this,TimerService.class).setAction("stop"));
            else launch(null);
        });
        monitor.setTextSize(17);monitor.setMinHeight(dp(54));monitor.setMinimumHeight(dp(54));
        text(page,"如果遇到开播无反应的情况，请检查应用后台权限/省电策略！否则熄屏后可能无法按时唤醒！",14,GOLD,false,8);
        shareBar=row(page,8);
        weight(text(shareBar,"已收到分享，停止监听或试听后可添加。",14,GOLD,false,0),1,0);
        weight(btn(shareBar,"忽略",SUB,SOFT,0,v->{
            pendingShare=null;
            shareBar.setVisibility(View.GONE);
        }),0,6);
        shareBar.setVisibility(View.GONE);

        LinearLayout head=row(page,18);
        weight(text(head,"我的主播",19,INK,true,0),1,0);
        addButton=weight(btn(head,"＋ 添加主播",SUB,ACCENT,0,v->edit(-1,null)),0,4);
        roster=add(page,column(),0);
        sortHint=text(page,"拖动头像调整顺序，也可以点头像选位置。排在前面的优先。",13,SOFT,false,10);
        render();
        LinearLayout controls=card(page,16);
        inside=toggle(controls,"熄屏听直播",prefs.getBoolean("internal",true));
        wifi=toggle(controls,"仅 Wi-Fi 自动播放",prefs.getBoolean("wifiOnly",false));
        wifi.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("wifiOnly",on).apply();mode();});
        modeHint=text(controls,"",13,SOFT,false,0);
        levelLabel=text(controls,"",14,ACCENT,false,10);
        level=add(controls,new SeekBar(this),3);
        level.setMax(100);level.setMin(Sound.MIN_LEVEL);
        level.setProgress(prefs.getInt(Sound.LEVEL,Sound.DEFAULT_LEVEL));
        level.setContentDescription("播放音量");
        level.setMinimumHeight(dp(42));
        level.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int n,boolean user) {
                levelLabel.setText("播放音量  "+n+"%");
                if(user)prefs.edit().putInt(Sound.LEVEL,n).apply();
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        web=add(controls,new CheckBox(this),4);web.setText("优先用网页链接唤起 B 站");
        web.setTextColor(SOFT);web.setMinHeight(dp(44));web.setChecked(prefs.getBoolean("web",false));
        web.setOnCheckedChangeListener((v,b)->prefs.edit().putBoolean("web",b).apply());
        inside.setOnCheckedChangeListener((v,b)->{prefs.edit().putBoolean("internal",b).apply();mode();});
        mode();

        LinearLayout notices=card(page,16);
        text(notices,"直播回顾",18,INK,true,0);
        permission=text(notices,"",14,SOFT,false,5);
        LinearLayout actions=row(notices,10);
        notifyTest=weight(btn(actions,"试发通知",SUB,INK,0,v->withPermission(()->{
            if(Notices.demo(this)) toast("已发送测试通知");
            else toast("请先在设置中允许直播回顾通知");
        })),1,0);
        settings=weight(btn(actions,"通知设置",SUB,ACCENT,0,v->notificationSettings()),1,8);
        report=text(notices,"",14,SOFT,false,12);report.setTextIsSelectable(true);
        LinearLayout rec=row(page,18);
        weight(text(rec,"运行记录",17,INK,true,0),1,0);
        weight(btn(rec,"清除记录",SUB,SOFT,0,v->clearRecords()),0,4);
        events=text(page,"",13,SOFT,false,6);
        events.setTextIsSelectable(true);
        text(page,"sleepy dd  0.4.8  ·  仅支持公开直播",12,SOFT,false,18);
        setContentView(scroll);
        if(saved!=null) pendingShare=saved.getString("pendingShare");
        Intent launch=getIntent();
        if(Intent.ACTION_SEND.equals(launch.getAction()) && (saved!=null ||
                (launch.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)!=0)) {
            setIntent(new Intent(this,MainActivity.class));
        } else handleIntent(launch);
    }
    private void edit(int index,String input) {
        Editor next=new Editor(this,index);
        editor=next;
        next.open(input,()->{if(editor==next) editor=null;});
    }
    void render() {
        roster.removeAllViews();
        avatars.retain(plans);
        sortHint.setVisibility(plans.size()>1 ? View.VISIBLE : View.GONE);
        if(plans.isEmpty()) {
            LinearLayout blank=card(roster,10);
            text(blank,"想听谁的直播？",17,INK,true,0);
            text(blank,"点「添加主播」，选择想听的时间。",14,SOFT,false,6);
        }
        for(int i=0;i<plans.size();i++) {
            final int index=i;
            Plan p=plans.get(i);
            LinearLayout box=card(roster,10), line=row(box,0);
            FrameLayout grip=avatars.addTo(line,p,index,plans.size()>1);
            if(plans.size()>1) {
                grip.setOnClickListener(v->{
                    String[] positions=new String[plans.size()];
                    for(int j=0;j<positions.length;j++) positions[j]="第 "+(j+1)+" 位";
                    new AlertDialog.Builder(this).setTitle("移动到").setItems(positions,
                            (d,to)->reorder(index,to)).show();
                });
                grip.setOnTouchListener(new RosterDrag(scroll,roster,box,index,to->reorder(index,to)));
            }
            Switch on=weight(toggle(line,p.label(),p.enabled),1,0);
            on.setTypeface(Typeface.DEFAULT,Typeface.BOLD);on.setSwitchPadding(dp(12));
            on.setOnCheckedChangeListener((v,b)->{plans.set(index,p.enabled(b));save();});
            if(!p.alias.isEmpty()) text(box,"房间 "+p.room,13,SOFT,false,0);
            text(box,p.schedule(),15,p.allDay ? GOLD : ACCENT,true,4);
            LinearLayout buttons=row(box,10);
            Button play=weight(btn(buttons,"立刻试听",SUB,TEAL,0,v->launch(plans.get(index))),1.65f,0);
            play.setContentDescription("立刻试听"+p.label());
            weight(btn(buttons,"编辑",SUB,INK,0,v->edit(index,null)),1,7);
            if(i!=0) weight(btn(buttons,"置顶",SUB,ACCENT,0,v->{
                reorder(index,0);scroll.smoothScrollTo(0,0);
            }),1,7);
            weight(btn(buttons,"移除",SUB,SOFT,0,v->new AlertDialog.Builder(this)
                    .setMessage("移除「"+p.label()+"」和对应时段？")
                    .setNegativeButton("取消",null).setPositiveButton("移除",(d,k)->{
                        plans.remove(index);save();render();
                    }).show()),1,7);
            for(int j=0;j<buttons.getChildCount();j++)
                buttons.getChildAt(j).setPadding(dp(3),dp(7),dp(3),dp(7));
        }
    }
    private void reorder(int from,int to) {
        if(!TimerService.status.isEmpty() || from==to) return;
        plans.add(to,plans.remove(from));
        save();
        render();
    }
    void save() {Plans.save(this,plans);}
    private void mode() {
        boolean listen=inside.isChecked();
        String hint=listen?"音量渐入 20 秒，每场最多听 90 分钟。":"锁屏可能无法打开 B 站。跳转后的播放由 B 站控制。";
        if(wifi.isChecked()) hint+=listen?"\n断开 Wi-Fi 暂停，恢复后在时段内续听。监听仍可能用流量。"
                :"\n仅在 Wi-Fi 下跳转。跳转后请留意移动流量。";
        modeHint.setText(hint);
        levelLabel.setText("播放音量  "+level.getProgress()+"%");
        levelLabel.setVisibility(listen?View.VISIBLE:View.GONE);level.setVisibility(levelLabel.getVisibility());
        web.setVisibility(listen?View.GONE:View.VISIBLE);
    }
    private int count() {int n=0;for(Plan p:plans)if(p.enabled)n++;return n;}
    private void launch(Plan p) {
        if(p==null && count()==0){toast("请先启用一位主播");return;}
        withPermission(()-> {
            if(!TimerService.status.isEmpty())return;
            if(!Notices.enabled(this)) toast("通知已关闭，可在应用内看回顾");
            Intent i=new Intent(this,TimerService.class);
            if(p!=null) {
                i.putExtra("preview",p.room);
                scroll.smoothScrollTo(0,0);
            }
            try {startForegroundService(i);}
            catch(RuntimeException ex) {Probe.note(this,"启动失败 · "+ex.getClass().getSimpleName());}
        });
    }
    private void withPermission(Runnable action) {
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                !=android.content.pm.PackageManager.PERMISSION_GRANTED && !prefs.getBoolean("asked",false)) {
            then=action;prefs.edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},11);
        } else action.run();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==11 && then!=null){ Runnable pending=then;then=null;pending.run(); updatePermissions(); }
    }
    private void notificationSettings() {
        boolean all=getSystemService(NotificationManager.class).areNotificationsEnabled();
        Intent i=new Intent(all ? Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS : Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,Notices.ENDS);
        try {startActivity(i);}
        catch(ActivityNotFoundException e) {startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
    }
    private void clearRecords() {
        new AlertDialog.Builder(this).setMessage("清除回顾和运行记录？保留主播与时段。")
                .setNegativeButton("取消",null).setPositiveButton("清除",(d,k)->{
                    prefs.edit().remove("history").remove("recap").apply();
                    NotificationManager nm=getSystemService(NotificationManager.class);
                    for(android.service.notification.StatusBarNotification n:nm.getActiveNotifications())
                        if(n.getId()!=42) nm.cancel(n.getId());
                }).show();
    }
    private void handleIntent(Intent intent) {
        if(Intent.ACTION_SEND.equals(intent.getAction())) {
            setIntent(new Intent(this,MainActivity.class));
            String input=SharedLink.read(intent);
            if(input==null) {
                toast("请分享一位主播的主页或直播间链接");
                return;
            }
            pendingShare=input;
            if(!TimerService.status.isEmpty()) scroll.post(()->scroll.scrollTo(0,0));
        } else if("cn.ddsleep.probe.RECAP".equals(intent.getAction())) {
            scroll.post(()->scroll.smoothScrollTo(0,((View)report.getParent()).getTop()));
        }
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handleIntent(i);}
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        String target=pendingShare;
        if(target==null && editor!=null) target=editor.sharedDraft();
        if(target!=null) out.putString("pendingShare",target);
    }
    private void update(TextView v,String s){if(!s.contentEquals(v.getText()))v.setText(s);}
    private final Runnable refresh=new Runnable(){
        @Override public void run() {
            boolean on=!TimerService.status.isEmpty();
            if(pendingShare!=null) {
                shareBar.setVisibility(on?View.VISIBLE:View.GONE);
                if(!on) {
                    String input=pendingShare;
                    pendingShare=null;
                    if(editor==null) edit(-1,input);
                    else editor.offer(input);
                }
            }
            if(running!=on) {
                running=on;
                enable(roster,!on);addButton.setEnabled(!on);
                inside.setEnabled(!on);wifi.setEnabled(!on);web.setEnabled(!on);
                roster.setAlpha(on?.68f:1f);
                addButton.setAlpha(on?.5f:1f);
                monitor.setBackgroundTintList(android.content.res.ColorStateList.valueOf(on?GOLD:ACCENT));
            }
            update(summary,on?TimerService.status:prefs.getBoolean("monitorArmed",false)?"监听已中断，请重新开始":"未监听 · 已启用 "+count()+" 位主播");
            update(monitor,on?(TimerService.previewing?"停止试听":"停止监听"):"开始监听");
            update(report,prefs.getString("recap","还没有下播记录").trim());
            update(events,prefs.getString("history","开始监听后可在这里查看结果").trim());
            handler.postDelayed(this,500);
        }
    };
    @Override protected void onResume() {
        super.onResume();
        updatePermissions();
        refresh.run();
    }
    private void updatePermissions(){
        permission.setText(Notices.enabled(this)?"下播后静默通知":"通知已关闭，回顾保存在这里。");
    }
    @Override protected void onDestroy(){avatars.close();super.onDestroy();}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
}
