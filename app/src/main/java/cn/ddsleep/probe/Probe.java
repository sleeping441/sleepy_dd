package cn.ddsleep.probe;

import android.app.KeyguardManager;
import android.content.*;
import android.net.Uri;
import android.os.PowerManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class Probe {
    static final String[] PACKAGES = {"tv.danmaku.bili", "com.bilibili.app.blue", "tv.danmaku.bilibilihd"};
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("test", Context.MODE_PRIVATE);
    }

    static String deviceState(Context c) {
        boolean locked = c.getSystemService(KeyguardManager.class).isKeyguardLocked();
        boolean awake = c.getSystemService(PowerManager.class).isInteractive();
        return (locked ? "锁屏" : "未锁屏") + (awake ? " · 亮屏" : " · 熄屏");
    }

    static void note(Context c, String message) {
        String time = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT).format(new Date());
        String history = time + "  " + message + "\n" + prefs(c).getString("history", "");
        String[] rows = history.split("\n");
        StringBuilder lines = new StringBuilder();
        for (int i = 0; i < Math.min(16, rows.length); i++) lines.append(rows[i]).append('\n');
        prefs(c).edit().putString("history", lines.toString()).apply();
    }

    static void open(Context c, String room, boolean web) {
        note(c, "触发 " + room + " · " + deviceState(c));
        for (int attempt = 0; attempt < 2; attempt++) {
            boolean useWeb = attempt == 0 ? web : !web;
            for (String pkg : PACKAGES) {
                Intent link = new Intent(Intent.ACTION_VIEW, Uri.parse(Room.uri(room, useWeb)))
                        .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    c.startActivity(link);
                    note(c, (useWeb ? "网页链接" : "客户端链接") + " · 已请求打开，播放待确认");
                    return;
                } catch (ActivityNotFoundException ignored) {
                    // Only try explicit Bilibili clients. Do not launch a browser.
                } catch (SecurityException ex) {
                    note(c, "系统拒绝跳转，请检查应用权限");
                    return;
                }
            }
        }
        note(c, "未找到可处理此链接的 B 站客户端");
    }
}
