package cn.ddsleep.probe;

import java.time.*;
import java.util.*;

/** A room is tracked until confirmed offline, even after its player has stopped. */
final class Monitor {
    static final class Session {
        final String id, name;
        final long firstSeen;
        long lastSeen;
        long remainingMs=90*60_000L;
        boolean claimed, playable=true;
        private int startFailures;
        private long retryStartAt;
        Session(String id,String name,long now) {
            this.id=id; this.name=name; this.firstSeen=this.lastSeen=now;
        }
        void started() { startFailures=0; retryStartAt=0; }
    }
    final List<Plan> plans;
    private final Map<String,String> aliases=new HashMap<>();
    private final Map<String,Session> live=new LinkedHashMap<>();
    private final Map<String,Long> retryAt=new HashMap<>();
    private final Map<String,Integer> failures=new HashMap<>();
    Monitor(List<Plan> plans) { this.plans=new ArrayList<>(plans); }
    String key(Plan p) { return aliases.getOrDefault(p.room,p.room); }
    int count() { return live.size(); }
    int errors() { return failures.size(); }
    private Session paused;

    void pauseForWifi(Session s,long remainingMs) {
        if(s==null || live.get(s.id)!=s || remainingMs<=0) return;
        s.remainingMs=remainingMs;
        s.claimed=false;
        s.playable=false;
        paused=s;
    }
    void reconnect() {
        retryAt.clear();
        failures.clear();
        for(Session s:live.values()) s.playable=false;
    }
    List<String> requests(long now,ZoneId zone) {
        Set<String> result=new LinkedHashSet<>();
        for(Plan p:plans) if(p.includes(now,zone)) result.add(key(p));
        result.addAll(live.keySet());
        result.removeIf(k -> retryAt.getOrDefault(k,0L)>now);
        return new ArrayList<>(result);
    }
    long nextWake(long now,ZoneId zone) {
        long next=Long.MAX_VALUE;
        for(Plan p:plans) {
            next=Math.min(next,p.boundary(now,zone));
            if(p.includes(now,zone)) next=Math.min(next,Math.max(now+60_000,retryAt.getOrDefault(key(p),0L)));
        }
        for(String id:live.keySet()) next=Math.min(next,Math.max(now+60_000,retryAt.getOrDefault(id,0L)));
        return next;
    }
    void failed(String request,long now) {
        int n=Math.min(5,failures.getOrDefault(request,0)+1);
        failures.put(request,n);
        retryAt.put(request,now+60_000L*n);
        Session s=live.get(request);
        if(s!=null) s.playable=false;
    }
    // A non-null return is the sole source of actual end notifications.
    Session update(String request,String canonical,int state,long now,ZoneId zone) {
        if(state!=0 && state!=1 && state!=2) { failed(request,now); return null; }
        aliases.put(request,canonical);
        retryAt.remove(request); failures.remove(request);
        Session session=live.get(canonical);
        if(state!=1) {
            if(paused==session) paused=null;
            return live.remove(canonical);
        }
        if(session!=null) { session.lastSeen=now; session.playable=true; }
        else for(Plan p:plans) {
            if(key(p).equals(canonical) && p.includes(now,zone)) {
                live.put(canonical,new Session(canonical,p.label(),now));
                break;
            }
        }
        return null;
    }
    boolean eligible(Session s,long now,ZoneId zone) {
        if(s==null || live.get(s.id)!=s) return false;
        for(Plan p:plans) if(key(p).equals(s.id) && p.includes(now,zone)) return true;
        return false;
    }
    // A failed start must not consume the entire broadcast. Keep polling normally,
    // and require fresh live status before acquiring another set of stream URLs.
    boolean deferStart(Session s,long now,ZoneId zone) {
        if(!eligible(s,now,zone) || !s.claimed) return false;
        s.claimed=false;
        s.playable=false;
        s.startFailures=Math.min(5,s.startFailures+1);
        s.retryStartAt=Math.max(now+15_000L,s.lastSeen+60_000L*s.startFailures);
        return true;
    }
    boolean waitingForSource(long now,ZoneId zone) {
        for(Session s:live.values())
            if(!s.claimed && s.startFailures>0 && eligible(s,now,zone)) return true;
        return false;
    }
    Session claim(long now,ZoneId zone) {
        return claim(now,zone,Collections.emptySet());
    }
    private boolean ready(Session s,long now) {
        return s!=null && !s.claimed && s.playable && now>=s.retryStartAt && now-s.lastSeen<=120_000;
    }

    // Only an unanswered query with a higher priority can block the next choice.
    Session claim(long now,ZoneId zone,Set<String> pending) {
        if(paused!=null) {
            if(eligible(paused,now,zone)) {
                if(pending.contains(paused.id)) return null;
                if(ready(paused,now)) {
                    Session next=paused;
                    paused=null;
                    next.claimed=true;
                    return next;
                }
            } else paused=null;
        }
        for(Plan p:plans) {
            if(!p.includes(now,zone)) continue;
            String id=key(p);
            Session s=live.get(id);
            if(s!=null && s.claimed) continue;
            if(pending.contains(id)) return null;
            if(ready(s,now)) {
                s.claimed=true;
                return s;
            }
        }
        return null;
    }
}
