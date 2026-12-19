package cn.ddsleep.probe;

import java.time.*;
import java.util.*;

final class Plan {
    static final class Span {
        final String from, to;
        Span(String from, String to) {
            this.from=clock(from);
            this.to=clock(to);
            if(this.from.equals(this.to)) throw new IllegalArgumentException("起止时间相同，请改选全天监听");
        }
        static String clock(String value) {
            String raw=value.trim().replace('：', ':');
            if(!raw.matches("[0-9]{1,2}:?[0-9]{2}")) throw new IllegalArgumentException("请填写时间，例如 2330");
            String digits=raw.replace(":","");
            int h=Integer.parseInt(digits.substring(0,digits.length()-2));
            int m=Integer.parseInt(digits.substring(digits.length()-2));
            if(h>23 || m>59) throw new IllegalArgumentException("时间范围为 00:00 至 23:59");
            return String.format(Locale.ROOT,"%02d:%02d",h,m);
        }
        Night next(long when, ZoneId zone) { return Night.next(when,zone,from,to); }
        @Override public String toString() { return from+" – "+(to.compareTo(from)<0 ? "次日 " : "")+to; }
    }
    final String room, alias;
    final boolean allDay, enabled;
    final List<Span> spans;
    Plan(String number,String name,boolean allDay,boolean enabled,List<Span> spans) {
        room=Room.parse(number);
        if(room==null) throw new IllegalArgumentException("请输入直播间号或 live.bilibili.com 链接");
        alias=name.replace('\n',' ').replace('\r',' ').trim();
        this.allDay=allDay;
        this.enabled=enabled;
        if(spans.isEmpty() && !allDay) throw new IllegalArgumentException("请至少设置一个监听时段");
        this.spans=Collections.unmodifiableList(new ArrayList<>(spans));
    }
    Plan enabled(boolean on) { return new Plan(room,alias,allDay,on,spans); }
    Plan always() { return new Plan(room,alias,true,true,spans); }
    String label() { return alias.isEmpty() ? "直播间 "+room : alias; }
    String schedule() {
        if(allDay) return "全天监听";
        StringJoiner out=new StringJoiner("   ·   ");
        for(Span span:spans) out.add(span.toString());
        return out.toString();
    }
    boolean includes(long now,ZoneId zone) {
        if(!enabled) return false;
        if(allDay) return true;
        for(Span span:spans) if(span.next(now,zone).contains(now)) return true;
        return false;
    }
    long boundary(long now,ZoneId zone) {
        long best=Long.MAX_VALUE;
        if(enabled && !allDay) for(Span span:spans) {
            Night n=span.next(now,zone);
            best=Math.min(best,n.contains(now) ? n.end : n.start);
        }
        return best;
    }
}
