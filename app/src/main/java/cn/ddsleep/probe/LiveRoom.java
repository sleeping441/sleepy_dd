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
        HttpsURLConnection c = (HttpsURLConnection)new URL(BASE + path).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(7000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("Accept","application/json");
        try {
            int http = c.getResponseCode();
            if (http != 200) throw new IOException("HTTP " + http);
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (bytes.size() + n > 1024*1024) throw new IOException("payload");
                    bytes.write(buf, 0, n);
                }
                JSONObject json = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                int code = json.getInt("code");
                if (code != 0) throw new IOException("API " + code);
                return json.getJSONObject("data");
            }
        } finally { c.disconnect(); }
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
