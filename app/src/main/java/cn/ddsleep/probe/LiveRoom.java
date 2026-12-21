package cn.ddsleep.probe;

import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;

final class LiveRoom {
    private static final String BASE = "https://api.live.bilibili.com/";
    final String id;
    final int state;
    LiveRoom(String id, int state) { this.id = id; this.state = state; }

    private static JSONObject query(String path) throws Exception {
        return request(BASE + path);
    }

    private static JSONObject request(String url) throws Exception {
        return requestData(url,false);
    }

    private static JSONObject requestData(String url,boolean allowEmpty) throws Exception {
        byte[] bytes=download(url,"application/json",1024*1024);
        JSONObject json=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        int code=json.getInt("code");
        if(code!=0) throw new IOException("API "+code);
        if(allowEmpty) {
            JSONArray list=json.optJSONArray("data");
            if(list!=null && list.length()==0) return new JSONObject();
        }
        return json.getJSONObject("data");
    }

    static byte[] avatar(String room) throws Exception {
        if(!room.equals(Room.parse(room))) throw new IOException("id");
        JSONObject data=query("live_user/v1/UserInfo/get_anchor_in_room?roomid="+room);
        String url=Anchor.thumbnail(data.getJSONObject("info").getString("face"));
        if(url==null) throw new IOException("avatar");
        return download(url,"image/webp",256*1024);
    }

    private static byte[] download(String url,String accept,int limit) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(7000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("Accept",accept);
        c.setRequestProperty("User-Agent","sleepy-dd/0.4");
        try {
            int http = c.getResponseCode();
            if (http != 200) throw new IOException("HTTP " + http);
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (bytes.size() + n > limit) throw new IOException("payload");
                    bytes.write(buf, 0, n);
                }
                return bytes.toByteArray();
            }
        } finally { c.disconnect(); }
    }

    // Resolve only the short code. Neither the original query nor an arbitrary redirect
    // destination is requested. The final link must identify a Bilibili user or room.
    static Target expand(Target target) throws Exception {
        for(int i=0;target.kind==Target.Kind.SHORT && i<2;i++) {
            HttpsURLConnection c=(HttpsURLConnection)new URL("https://b23.tv/"+target.value).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setRequestProperty("User-Agent","sleepy-dd/0.4");
                c.setConnectTimeout(4000);
                c.setReadTimeout(5000);
                int code=c.getResponseCode();
                if(code!=301 && code!=302 && code!=303 && code!=307 && code!=308)
                    throw new IOException("HTTP "+code);
                Target next=Target.fromLink(c.getHeaderField("Location"));
                if(next.kind==Target.Kind.SHORT && next.value.equals(target.value)) break;
                target=next;
            } finally {c.disconnect();}
        }
        if(target.kind!=Target.Kind.ROOM && target.kind!=Target.Kind.UID) throw new IOException("link");
        return target;
    }

    static List<Anchor> search(Target target) throws Exception {
        String q=target.value;
        List<Anchor> matches=new ArrayList<>();
        if(target.kind==Target.Kind.UID) {
            JSONObject data=requestData(BASE+"room/v1/Room/get_status_info_by_uids?uids%5B%5D="+q,true);
            JSONObject item=data.optJSONObject(q);
            if(item!=null && q.equals(item.optString("uid"))) add(matches,item);
        } else if(target.kind==Target.Kind.ROOM) {
            JSONObject data=query("xlive/web-room/v1/index/getRoomBaseInfo?room_ids="+q+"&req_biz=web_room");
            JSONObject rooms=data.optJSONObject("by_room_ids");
            if(rooms!=null) {
                Iterator<?> keys=rooms.keys();
                while(keys.hasNext()) {
                    JSONObject item=rooms.optJSONObject(keys.next().toString());
                    if(item!=null && (q.equals(item.optString("room_id")) || q.equals(item.optString("short_id")))) {
                        add(matches,item);
                        break;
                    }
                }
            }
        } else if(target.kind==Target.Kind.NAME) {
            JSONObject data=request("https://api.bilibili.com/x/web-interface/search/type?search_type=live_user&keyword="
                    + URLEncoder.encode(q,"UTF-8") + "&page=1");
            JSONArray results=data.optJSONArray("result");
            if(results!=null) for(int i=0;i<results.length() && matches.size()<15;i++) {
                JSONObject item=results.optJSONObject(i);
                if(item!=null) add(matches,item);
            }
        } else throw new IllegalArgumentException();
        return matches;
    }
    private static void add(List<Anchor> matches,JSONObject item) {
        String uid=item.optString("uid","");
        String room=item.optString("room_id",item.optString("roomid",""));
        String name=item.optString("uname","").replaceAll("<[^>]+>","").trim();
        for(Anchor a:matches) if(a.room.equals(room)) return;
        try { matches.add(new Anchor(name,uid,room)); }
        catch(IllegalArgumentException ignored) { /* Missing room or invalid result. */ }
    }

    static LiveRoom check(String input) throws Exception {
        if (!input.equals(Room.parse(input))) throw new IOException("id");
        JSONObject data = query("room/v1/Room/get_info?room_id=" + input);
        String actual = data.getString("room_id");
        if (!actual.equals(Room.parse(actual)) ||
                !(input.equals(actual) || input.equals(data.optString("short_id")))) throw new IOException("id");
        return new LiveRoom(actual, data.getInt("live_status"));
    }

    static List<String> streams(String id) throws Exception {
        JSONObject data = query("xlive/web-room/v2/index/getRoomPlayInfo?room_id=" + id +
                "&protocol=1&format=1&codec=0&qn=80&platform=web&ptype=8");
        if (data.getInt("live_status") != 1 || !id.equals(data.getString("room_id"))) throw new IOException("offline");
        JSONArray streams = data.getJSONObject("playurl_info").getJSONObject("playurl").getJSONArray("stream");
        List<String> urls = new ArrayList<>();
        for (int i=0; i<streams.length(); i++) {
            JSONObject stream = streams.getJSONObject(i);
            if (!"http_hls".equals(stream.optString("protocol_name"))) continue;
            JSONArray formats = stream.getJSONArray("format");
            for (int j=0; j<formats.length(); j++) {
                JSONObject f = formats.getJSONObject(j);
                if (!"ts".equals(f.optString("format_name"))) continue;
                JSONArray codecs = f.getJSONArray("codec");
                for (int k=0; k<codecs.length(); k++) {
                    JSONObject codec = codecs.getJSONObject(k);
                    if (!"avc".equals(codec.optString("codec_name"))) continue;
                    JSONArray servers = codec.getJSONArray("url_info");
                    for (int t=0; t<servers.length() && urls.size()<2; t++) {
                        JSONObject server = servers.getJSONObject(t);
                        String raw = server.getString("host")+codec.getString("base_url")+server.optString("extra");
                        URL target = new URL(raw);
                        String host = target.getHost().toLowerCase(Locale.ROOT);
                        if ("https".equals(target.getProtocol()) && target.getUserInfo() == null &&
                                (host.endsWith(".bilivideo.com") || host.endsWith(".bilivideo.cn") ||
                                 host.endsWith(".bilibili.com"))) urls.add(raw);
                    }
                }
            }
        }
        return urls;
    }
    static String error(Exception ex) {
        String s = ex.getMessage();
        if (s != null && s.matches("(HTTP|API) -?[0-9]+")) return s;
        return ex.getClass().getSimpleName();
    }
}
