package cn.ddsleep.probe;

import android.content.Context;
import org.json.*;
import java.util.*;

final class Plans {
    static List<Plan> read(Context c) {
        // Persist an empty list too. Removing the last host must survive a restart.
        if(!Probe.prefs(c).contains("plans")) {
            List<Plan> defaults=Anchor.initialPlans();
            save(c,defaults);
            return defaults;
        }
        List<Plan> result=new ArrayList<>();
        String json=Probe.prefs(c).getString("plans","[]");
        try {
            JSONArray items=new JSONArray(json);
            for(int i=0;i<items.length();i++) {
                JSONObject item=items.getJSONObject(i);
                JSONArray times=item.getJSONArray("times");
                List<Plan.Span> spans=new ArrayList<>();
                for(int j=0;j<times.length();j++) {
                    JSONArray t=times.getJSONArray(j);
                    spans.add(new Plan.Span(t.getString(0),t.getString(1)));
                }
                result.add(new Plan(item.getString("room"),item.optString("alias",""),
                        item.getBoolean("all"),item.optBoolean("on",true),spans));
            }
        } catch(JSONException | IllegalArgumentException e) {
            throw new IllegalStateException("无法读取主播设置",e);
        }
        return result;
    }
    static void save(Context c,List<Plan> list) {
        JSONArray items=new JSONArray();
        try {
            for(Plan p:list) {
                JSONArray times=new JSONArray();
                for(Plan.Span t:p.spans) times.put(new JSONArray().put(t.from).put(t.to));
                items.put(new JSONObject().put("room",p.room).put("alias",p.alias).put("all",p.allDay)
                        .put("on",p.enabled).put("times",times));
            }
        } catch(JSONException e) { throw new IllegalStateException(e); }
        Probe.prefs(c).edit().putString("plans",items.toString()).apply();
    }
}
