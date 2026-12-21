package cn.ddsleep.probe;

import java.util.*;
import java.util.regex.*;

final class Anchor {
    final String name, uid, room;
    static List<Plan> initialPlans() {
        Plan first=new Plan("1978985021","鸢尾尾Ayame",true,true,Collections.emptyList());
        return Collections.singletonList(first);
    }

    Anchor(String name,String uid,String room) {
        this.name=name.trim();
        this.uid=uid;
        this.room=room;
        if(this.name.isEmpty() || !uid.matches("[1-9][0-9]{0,18}") || !room.matches("[1-9][0-9]{0,14}"))
            throw new IllegalArgumentException("Invalid anchor");
    }

    private static final Pattern FACE=Pattern.compile(
            "(?:https?:)?//(i[0-9]+\\.hdslb\\.com/bfs/face/(?:[\\w-]+/)*[\\w-]+\\.(?:jpg|jpeg|gif|png|webp))",
            Pattern.CASE_INSENSITIVE);
    static String thumbnail(String url) {
        Matcher face=FACE.matcher(url);
        return face.matches() ? "https://"+face.group(1)+"@144w_144h_1c.webp" : null;
    }
    static String initials(Plan p) {
        if(p.alias.isEmpty()) return p.room.substring(Math.max(0,p.room.length()-2));
        return p.alias.substring(0,p.alias.offsetByCodePoints(0,1));
    }
}
