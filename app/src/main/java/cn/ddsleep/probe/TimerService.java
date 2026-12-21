package cn.ddsleep.probe;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.net.*;
import android.os.*;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.*;

public final class TimerService extends Service {
    static volatile boolean previewing;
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
    private int generation,attempt;
    private final Set<String> pending=new HashSet<>();
    private long expectedPoll;
    private boolean wifiOnly, refreshAfterBatch;
    private volatile boolean connected;
    private long lastEnd;
    private ConnectivityManager network;
    private ConnectivityManager.NetworkCallback watcher;

    private static boolean usableWifi(NetworkCapabilities c) {
        return c!=null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && !c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    private boolean canPlay() { return !wifiOnly || (connected && allowed()); }

    private boolean allowed() {
        if(!wifiOnly) return true;
        try {
            Network n=network.getActiveNetwork();
            return n!=null && usableWifi(network.getNetworkCapabilities(n));
        } catch(SecurityException ignored) { return false; }
    }

    private void startWatcher() {
        network=getSystemService(ConnectivityManager.class);
        connected=allowed();
        watcher=new ConnectivityManager.NetworkCallback() {
            @Override public void onLost(Network n) { networkChanged(false); }
            @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities c) { networkChanged(usableWifi(c)); }
        };
        network.registerDefaultNetworkCallback(watcher,main);
    }

    private void networkChanged(boolean now) {
        if(!active || !wifiOnly) return;
        if(now==connected) return;
        connected=now;
        if(!now) {
            pauseForWifi();
        } else if(!preview) {
            // A query launched before the network changed cannot confirm a resume.
            if(!pending.isEmpty()) refreshAfterBatch=true;
            else {monitor.reconnect(); poll();}
        }
    }

    private void pauseForWifi() {
        connected=false;
        if(preview) { finish("试听需要 Wi-Fi"); return; }
        if(current!=null && internal) {
            long left=stopAt==0 ? current.remainingMs : stopAt-SystemClock.elapsedRealtime();
            monitor.pauseForWifi(current,left);
            drop("Wi-Fi 已断开，暂停播放");
        }
        showIdle();
    }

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
        previewing=preview;
        status=label;
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,TimerService.class).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(this,"night").setContentTitle(getString(R.string.app_name))
                .setContentText(label).setSmallIcon(R.drawable.moon).setContentIntent(Notices.open(this))
                .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(new Notification.Action.Builder(null,preview?"停止试听":"停止监听",stop).build()).build();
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
            if(!active) stopSelf(); else poll();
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
            alarms=getSystemService(AlarmManager.class);
            tick=PendingIntent.getService(this,2,new Intent(this,TimerService.class).setAction("tick"),PendingIntent.FLAG_IMMUTABLE);
            polling=wake("poll"); buffering=wake("buffer");
            active=true; muted=false;
            show(preview ? "正在试听 · "+plans.get(0).label() : "开始监听 "+plans.size()+" 位主播");
            if(internal) {
                IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
                if(Build.VERSION.SDK_INT>=33) registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
                else registerReceiver(receiver,filter);
                registered=true;
            }
            wifiOnly=prefs.getBoolean("wifiOnly",false);
            if(wifiOnly) startWatcher();
            if(!preview) prefs.edit().putBoolean("monitorArmed",true).apply();
            Probe.note(this,status);
            if(preview && !canPlay()) finish("请连接 Wi-Fi 后再试听");
            else if(preview && !internal) {
                Probe.open(this,plans.get(0).room,web);
                finish(null);
            } else poll();
        } catch(RuntimeException e) { finish("监听启动失败 · "+e.getClass().getSimpleName()); }
        return START_NOT_STICKY;
    }
    private void cancelTick() {
        main.removeCallbacks(poll);
        if(alarms!=null && tick!=null) alarms.cancel(tick);
    }
    private void schedule() {
        if(!active || !pending.isEmpty()) return;
        cancelTick();
        long now=System.currentTimeMillis();
        long ms=Math.max(1L,monitor.nextWake(now,ZoneId.systemDefault())-now);
        expectedPoll=SystemClock.elapsedRealtime()+ms;
        main.postDelayed(poll,ms);
        try {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,SystemClock.elapsedRealtime()+ms,tick);
        } catch(SecurityException ignored) { }
    }
    private void poll() {
        if(!active || !pending.isEmpty()) return;
        cancelTick();
        long now=System.currentTimeMillis();
        long delay=SystemClock.elapsedRealtime()-expectedPoll;
        if(expectedPoll!=0 && delay>120_000) Probe.note(this,"检查延迟 "+delay/60_000+" 分钟，请检查后台限制");
        expectedPoll=0;
        if(current!=null && !monitor.eligible(current,now,ZoneId.systemDefault())) drop("监听时段已结束");
        if(wifiOnly) {
            boolean online=allowed();
            if(!online && internal && current!=null) {pauseForWifi();if(!active)return;}
            if(online && !connected) monitor.reconnect();
            connected=online;
        }
        List<String> ids=monitor.requests(now,ZoneId.systemDefault());
        if(ids.isEmpty()) { showIdle(); schedule(); return; }
        polling.acquire(55_000);
        pending.addAll(ids);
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
        if(!active || generation!=epoch || !pending.remove(id)) return;
        long now=System.currentTimeMillis();
        if(result==null) {
            monitor.failed(id,now);
            if(preview && current==null) {finish("查询失败 · "+error);return;}
        } else {
            int before=monitor.count();
            Monitor.Session ended=monitor.update(id,result.id,result.state,now,ZoneId.systemDefault());
            if(ended!=null) {
                Notices.ended(this,ended,now);
                if(ended==current) {
                    lastEnd=SystemClock.elapsedRealtime();
                    drop(null);
                }
                if(preview) {finish(null);return;}
            } else if(monitor.count()>before) Probe.note(this,"检测到开播 · "+result.id+" · "+Probe.deviceState(this));
            if(preview && result.state!=1 && current==null) {finish("这位主播还没开播");return;}
        }
        if(pending.isEmpty()) {
            release(polling);
            if(refreshAfterBatch) {
                refreshAfterBatch=false;
                monitor.reconnect();
                poll();
                return;
            }
        }
        if(!refreshAfterBatch) select();
        if(pending.isEmpty()) schedule();
    }
    private void showIdle() {
        if(!active || current!=null) return;
        if(muted) {show("仅记录下播 · 重启监听恢复播放"); return;}
        String text;
        if(monitor.errors()>0) text=monitor.errors()+" 个房间查询失败，正在重试";
        else if(!canPlay() && monitor.count()>0) text="等待 Wi-Fi · 继续监听";
        else if(monitor.waitingForSource(System.currentTimeMillis(),ZoneId.systemDefault())) text="音源暂时不可用，稍后重试";
        else if(monitor.count()>0) text="继续监听 · "+monitor.count()+" 场未下播";
        else if(monitor.requests(System.currentTimeMillis(),ZoneId.systemDefault()).isEmpty()) text="等待监听时段";
        else text="等待开播 · "+monitor.plans.size()+" 位主播";
        show(text);
    }
    private void select() {
        if(!active || current!=null || refreshAfterBatch) return;
        if(muted || !canPlay()) {
            if(preview && !muted) {finish("请连接 Wi-Fi 后再试听");return;}
            if(pending.isEmpty()) showIdle();
            return;
        }
        final Monitor.Session session=monitor.claim(System.currentTimeMillis(),ZoneId.systemDefault(),pending);
        if(session==null) {if(pending.isEmpty())showIdle();return;}
        current=session;
        final int ticket=++attempt;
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
                if(!canPlay()) {main.post(()->{if(attempt==ticket) pauseForWifi();});return;}
                List<String> urls=LiveRoom.streams(session.id);
                main.post(() -> {if(attempt==ticket) prepare(session,urls);});
            } catch(Exception ex) {
                main.post(() -> {if(attempt==ticket) failed(session,"音源不可用 · "+LiveRoom.error(ex));});
            }
        });
    }
    private void prepare(Monitor.Session session,List<String> urls) {
        if(!active || session!=current) return;
        if(!monitor.eligible(session,System.currentTimeMillis(),ZoneId.systemDefault())) { failed(session,"时段已结束"); return; }
        if(!canPlay()) {pauseForWifi();return;}
        if(urls.isEmpty()) {failed(session,"没有可用的公开音源");return;}
        try {
            sound=new Sound(this,urls,this::canPlay,() -> {
                if(!active || session!=current) return;
                release(buffering);
                session.started();
                stopAt=SystemClock.elapsedRealtime()+session.remainingMs;
                enforceLimit();
                if(session!=current) return;
                long wait=SystemClock.elapsedRealtime()-lastEnd;
                String switchTime=lastEnd!=0 && wait<120_000 ? " · 下播确认后 "+wait+" 毫秒" : "";
                lastEnd=0;
                Probe.note(this,"开始播放 · "+session.name+switchTime+" · "+Probe.deviceState(this));
                show("正在播放 · "+session.name);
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
        if(!canPlay()) {pauseForWifi();return;}
        if(preview) {finish(message==null && stopAt==0?"试听失败，请检查音源或网络":message);return;}
        // Only retry before playback has started. A completed stream stays consumed.
        if(stopAt==0 && monitor.deferStart(session,System.currentTimeMillis(),ZoneId.systemDefault()))
            Probe.note(this,"起播失败，确认仍在直播后重试");
        drop(message);
        // End of the player (including a network error) is not proof the host went offline.
        showIdle();
        main.post(this::select);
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
            main.post(this::select);
            return;
        }
        for(Plan p:monitor.plans) if(monitor.key(p).equals(current.id)) {
            remaining=Math.min(remaining,p.boundary(now,zone)-now);
        }
        if(remaining!=Long.MAX_VALUE) main.postDelayed(limit,Math.max(1L,remaining));
    }
    private void drop(String reason) {
        main.removeCallbacks(limit);
        attempt++;
        current=null;
        stopAt=0;
        if(sound!=null) {sound.close();sound=null;}
        release(buffering);
        if(reason!=null) Probe.note(this,reason);
    }
    private void finish(String message) {
        if(!preview) Probe.prefs(this).edit().remove("monitorArmed").apply();
        if(message!=null) {
            Probe.note(this,message);
            if(preview && !"已手动停止".equals(message))
                android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_SHORT).show();
        }
        releaseAll();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    private void releaseAll() {
        active=false; generation++; pending.clear();
        refreshAfterBatch=false;
        if(watcher!=null) {
            try {network.unregisterNetworkCallback(watcher);} catch(IllegalArgumentException ignored) {}
            watcher=null;
        }
        previewing=false; status="";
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
