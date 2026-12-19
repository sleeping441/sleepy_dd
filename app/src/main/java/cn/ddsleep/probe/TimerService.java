package cn.ddsleep.probe;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.*;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.*;

public final class TimerService extends Service {
    static volatile long due;
    static volatile String status="";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService checks=Executors.newFixedThreadPool(3);
    private final ExecutorService streams=Executors.newSingleThreadExecutor();
    private final Runnable poll=this::poll;
    private final Runnable limit=this::enforceLimit;
    private Monitor monitor;
    private Monitor.Session current;
    private Sound sound;
    private boolean internal,web,active,preview,muted,registered;
    private long stopAt;
    private int level,pending,generation;
    private PowerManager.WakeLock polling,buffering;
    private AlarmManager alarms;
    private PendingIntent tick;
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i) {
            if(AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())) silence("音频设备断开");
        }
    };
    @Override public IBinder onBind(Intent i) { return null; }

    private void show(String label) {
        if(!active) return;
        status=label;
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,TimerService.class).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(this,"night").setContentTitle(getString(R.string.app_name))
                .setContentText(label).setSmallIcon(R.drawable.moon).setContentIntent(Notices.open(this))
                .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(new Notification.Action.Builder(null,"停止监听",stop).build()).build();
        if(Build.VERSION.SDK_INT>=34) {
            int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
            if(sound!=null) type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK;
            startForeground(42,n,type);
        } else startForeground(42,n);
    }

    private PowerManager.WakeLock wake(String key) {
        PowerManager.WakeLock w=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"sleepydd:"+key);
        w.setReferenceCounted(false);
        return w;
    }
    private void release(PowerManager.WakeLock w) { if(w!=null && w.isHeld()) w.release(); }

    @Override public int onStartCommand(Intent i,int flags,int id) {
        if(i==null || "stop".equals(i.getAction())) { finish("已手动停止"); return START_NOT_STICKY; }
        if("tick".equals(i.getAction())) {
            if(!active) stopSelf(); else if(due==0) poll();
            return START_NOT_STICKY;
        }
        if(active) return START_NOT_STICKY;
        try {
            Notices.channels(this);
            List<Plan> plans=new ArrayList<>();
            String chosen=i.getStringExtra("preview");
            preview=chosen!=null;
            for(Plan p:Plans.read(this)) {
                if(preview && p.room.equals(chosen)) plans.add(p.always());
                if(!preview && p.enabled) plans.add(p);
            }
            if(plans.isEmpty()) throw new IllegalArgumentException();
            monitor=new Monitor(plans);
            SharedPreferences prefs=Probe.prefs(this);
            internal=prefs.getBoolean("internal",true);
            web=prefs.getBoolean("web",false);
            level=prefs.getInt("level",35);
            alarms=getSystemService(AlarmManager.class);
            tick=PendingIntent.getService(this,2,new Intent(this,TimerService.class).setAction("tick"),PendingIntent.FLAG_IMMUTABLE);
            polling=wake("poll"); buffering=wake("buffer");
            active=true; muted=false;
            boolean delayed=preview && i.getBooleanExtra("delay",false);
            show(delayed ? "60 秒后模拟开播" : preview ? "正在试听" : "开始监听 "+plans.size()+" 位主播");
            if(internal) {
                IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
                if(Build.VERSION.SDK_INT>=33) registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
                else registerReceiver(receiver,filter);
                registered=true;
            }
            Probe.note(this,status);
            if(delayed) {
                due=SystemClock.elapsedRealtime()+60_000;
                polling.acquire(80_000);
                main.postDelayed(this::startPreview,60_000);
            } else startPreview();
        } catch(RuntimeException e) { finish("监听启动失败 · "+e.getClass().getSimpleName()); }
        return START_NOT_STICKY;
    }
    private void startPreview() {
        if(!active) return;
        if(due!=0 && SystemClock.elapsedRealtime()-due>10_000) {finish("倒计时延迟过长，已取消");return;}
        due=0;
        if(preview && !internal) {Probe.open(this,monitor.plans.get(0).room,web);finish(null);}
        else poll();
    }
    private void cancelTick() {
        main.removeCallbacks(poll);
        if(alarms!=null && tick!=null) alarms.cancel(tick);
    }
    private void schedule() {
        if(!active || pending>0) return;
        cancelTick();
        long now=System.currentTimeMillis();
        long ms=Math.max(1L,monitor.nextWake(now,ZoneId.systemDefault())-now);
        main.postDelayed(poll,ms);
        try {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,SystemClock.elapsedRealtime()+ms,tick);
        } catch(SecurityException ignored) { }
    }
    private void poll() {
        if(!active || pending>0) return;
        cancelTick();
        long now=System.currentTimeMillis();
        if(current!=null && !monitor.eligible(current,now,ZoneId.systemDefault())) drop("监听时段已结束");
        List<String> ids=monitor.requests(now,ZoneId.systemDefault());
        if(ids.isEmpty()) { showIdle(); schedule(); return; }
        polling.acquire(55_000);
        pending=ids.size();
        final int epoch=generation;
        for(String id:ids) checks.execute(() -> {
            try {
                LiveRoom room=LiveRoom.check(id);
                main.post(() -> checked(epoch,id,room,null));
            } catch(Exception e) {
                main.post(() -> checked(epoch,id,null,LiveRoom.error(e)));
            }
        });
    }
    private void checked(int epoch,String id,LiveRoom result,String error) {
        if(!active || generation!=epoch) return;
        long now=System.currentTimeMillis();
        if(result==null) {
            monitor.failed(id,now);
            if(preview && current==null) {finish("查询失败 · "+error);return;}
        } else {
            int before=monitor.count();
            Monitor.Session ended=monitor.update(id,result.id,result.state,now,ZoneId.systemDefault());
            if(ended!=null) {
                Notices.ended(this,ended,now);
                if(ended==current) drop(null);
                if(preview) {finish(null);return;}
            } else if(monitor.count()>before) Probe.note(this,"检测到开播 · "+result.id+" · "+Probe.deviceState(this));
            if(preview && result.state!=1 && current==null) {finish("请选择正在直播的房间试听");return;}
        }
        if(--pending>0) return;
        release(polling);
        select();
        schedule();
    }
    private void showIdle() {
        if(!active || current!=null) return;
        if(muted) {show("仅记录下播 · 重启监听可恢复声音");return;}
        String text="监听中 · "+monitor.plans.size()+" 位主播";
        if(monitor.errors()>0) text+=" · "+monitor.errors()+" 个房间待重试";
        else if(monitor.count()>0) text+=" · "+monitor.count()+" 场直播未结束";
        else if(monitor.requests(System.currentTimeMillis(),ZoneId.systemDefault()).isEmpty()) text="等待时段 · "+monitor.plans.size()+" 位主播";
        show(text);
    }
    private void select() {
        if(!active || current!=null || pending>0) return;
        if(muted) {showIdle();return;}
        final Monitor.Session session=monitor.claim(System.currentTimeMillis(),ZoneId.systemDefault());
        if(session==null) {showIdle();return;}
        current=session;
        stopAt=0;
        enforceLimit();
        if(current!=session) return;
        if(!internal) {
            Probe.open(this,session.id,web);
            show("已请求打开 B 站 · 继续监听");
            return;
        }
        show("正在获取音源 · "+session.name);
        buffering.acquire(65_000);
        streams.execute(() -> {
            try {
                List<String> urls=LiveRoom.streams(session.id);
                main.post(() -> prepare(session,urls));
            } catch(Exception ex) {
                main.post(() -> failed(session,"音源不可用 · "+LiveRoom.error(ex)));
            }
        });
    }
    private void prepare(Monitor.Session session,List<String> urls) {
        if(!active || session!=current) return;
        if(!monitor.eligible(session,System.currentTimeMillis(),ZoneId.systemDefault())) { failed(session,"时段已结束"); return; }
        if(urls.isEmpty()) {failed(session,"没有可用的公开音源");return;}
        try {
            sound=new Sound(this,urls,level,() -> {
                if(!active || session!=current) return;
                release(buffering);
                stopAt=SystemClock.elapsedRealtime()+90*60_000L;
                enforceLimit();
                if(session!=current) return;
                Probe.note(this,"开始播放 · "+session.name+" · "+Probe.deviceState(this));
                show("正在听 · "+session.name);
            }, () -> failed(session,null), () -> {if(session==current) silence("音频焦点已转移");});
            show("正在缓冲 · "+session.name);
            sound.begin();
        } catch(RuntimeException e) {failed(session,"播放器不可用 · "+LiveRoom.error(e));}
    }
    private void silence(String reason) {
        if(!active) return;
        if(preview) {finish(reason);return;}
        muted=true;
        drop(reason+"，暂停自动播放");
        showIdle();
    }
    private void failed(Monitor.Session session,String message) {
        if(!active || current!=session) return;
        if(preview) {finish(message);return;}
        drop(message);
        // End of the player (including a network error) is not proof the host went offline.
        showIdle();
        if(pending==0) main.post(this::select);
    }
    private void enforceLimit() {
        main.removeCallbacks(limit);
        if(!active || current==null) return;
        long now=System.currentTimeMillis();
        ZoneId zone=ZoneId.systemDefault();
        long remaining=stopAt==0 ? Long.MAX_VALUE : stopAt-SystemClock.elapsedRealtime();
        if(!monitor.eligible(current,now,zone) || remaining<=0) {
            String reason=remaining<=0 ? "已达 90 分钟播放上限" : "监听时段已结束";
            if(preview) {finish(reason);return;}
            drop(reason);
            showIdle();
            return;
        }
        for(Plan p:monitor.plans) if(monitor.key(p).equals(current.id)) {
            remaining=Math.min(remaining,p.boundary(now,zone)-now);
        }
        if(remaining!=Long.MAX_VALUE) main.postDelayed(limit,Math.max(1L,remaining));
    }
    private void drop(String reason) {
        main.removeCallbacks(limit);
        current=null;
        stopAt=0;
        if(sound!=null) {sound.close();sound=null;}
        release(buffering);
        if(reason!=null) Probe.note(this,reason);
    }
    private void finish(String message) {
        if(message!=null) Probe.note(this,message);
        releaseAll();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    private void releaseAll() {
        active=false; generation++; pending=0;
        due=0; status="";
        cancelTick();
        main.removeCallbacksAndMessages(null);
        if(registered) {unregisterReceiver(receiver); registered=false;}
        drop(null);
        release(polling);
    }
    @Override public void onDestroy() {
        if(active) Probe.note(this,"监听服务被中断");
        releaseAll();
        checks.shutdownNow();
        streams.shutdownNow();
        super.onDestroy();
    }
}
