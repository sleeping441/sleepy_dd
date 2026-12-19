package cn.ddsleep.probe;

import android.app.*;
import android.content.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class Notices {
    static final String ENDS = "ended_v1";
    static void channels(Context ctx) {
        NotificationManager nm=ctx.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("night","监听与播放",NotificationManager.IMPORTANCE_LOW));
        NotificationChannel ended=new NotificationChannel(ENDS,"下播回顾",NotificationManager.IMPORTANCE_LOW);
        ended.setSound(null,null);
        ended.enableVibration(false);
        ended.setDescription("记录监听期间发现的直播。默认静音，保留到手动清除。");
        nm.createNotificationChannel(ended);
    }
    static boolean enabled(Context ctx) {
        NotificationManager nm=ctx.getSystemService(NotificationManager.class);
        NotificationChannel channel=nm.getNotificationChannel(ENDS);
        return nm.areNotificationsEnabled() && channel!=null && channel.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static String time(long ms) {
        return DateTimeFormatter.ofPattern("MM-dd HH:mm",Locale.ROOT).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()));
    }
    static PendingIntent open(Context c) {
        return PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP |
                Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE);
    }
    static void ended(Context c,Monitor.Session result,long now) {
        String line="首次发现 "+time(result.firstSeen)+"  ·  确认下播 "+time(now);
        SharedPreferences p=Probe.prefs(c);
        String rows=result.name+"   "+line+"\n"+p.getString("recap","");
        String[] items=rows.split("\n");
        StringBuilder text=new StringBuilder();
        for(int i=0;i<Math.min(30,items.length);i++) text.append(items[i]).append('\n');
        int id=p.getInt("nextNotice",1000);
        p.edit().putInt("nextNotice",id==Integer.MAX_VALUE ? 1000 : id+1).putString("recap",text.toString()).apply();
        boolean posted=send(c,id,result.name+" 已下播",line);
        Probe.note(c,result.name+" 已下播"+(posted ? " · 已发送回顾" : " · 通知不可用，已保存回顾"));
    }
    static boolean demo(Context c) {
        // Exercise the same transition and notification path without recording fictitious history.
        Plan sample=new Plan("1","示例主播",true,true,java.util.Collections.emptyList());
        Monitor test=new Monitor(java.util.Collections.singletonList(sample));
        long now=System.currentTimeMillis();
        ZoneId zone=ZoneId.systemDefault();
        test.update("1","1",1,now-60_000L,zone);
        Monitor.Session ended=test.update("1","1",0,now,zone);
        return ended!=null && send(c,99,"下播回顾测试 · "+ended.name,"这是模拟下播通知，不会写入真实回顾。");
    }
    private static boolean send(Context c,int id,String title,String text) {
        if(!enabled(c)) return false;
        Intent detail=new Intent(c,MainActivity.class).setAction("cn.ddsleep.probe.RECAP")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open=PendingIntent.getActivity(c,3,detail,PendingIntent.FLAG_IMMUTABLE);
        Notification safe=new Notification.Builder(c,ENDS).setSmallIcon(R.drawable.moon)
                .setContentTitle(c.getString(R.string.app_name)).setContentText("有一条新的直播回顾").build();
        Notification notification=new Notification.Builder(c,ENDS)
                .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setSmallIcon(R.drawable.moon).setContentIntent(open).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(safe).setOnlyAlertOnce(true).build();
        try {
            c.getSystemService(NotificationManager.class).notify(id,notification);
            return true;
        } catch(SecurityException ex) { return false; }
    }
}
