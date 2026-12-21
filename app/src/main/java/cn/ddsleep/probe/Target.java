package cn.ddsleep.probe;

import java.util.regex.*;

/** User input and shared text. Only ROOM can be saved in Plan without a lookup. */
final class Target {
    enum Kind { ROOM, UID, NUMBER, SHORT, NAME, INVALID }
    final Kind kind;
    final String value;
    private static final Target INVALID=new Target(Kind.INVALID,"");
    private Target(Kind kind,String value) {this.kind=kind;this.value=value;}

    private static final String TAIL="/?(?:[?&#=].*)?";
    private static final String UID_DIGITS="([1-9][0-9]{0,18})";
    private static final Pattern PROFILE=Pattern.compile(
            "(?i)(?:(?:https?://)?(?:space\\.bilibili\\.com/|m\\.bilibili\\.com/space/)|bilibili://space/)"
            +UID_DIGITS+"(?:/[a-zA-Z][a-zA-Z0-9_/-]*)?"+TAIL);
    private static final Pattern PROFILE_QUERY=Pattern.compile(
            "(?i)(?:(?:https?://)?(?:space\\.bilibili\\.com|m\\.bilibili\\.com/space)|bilibili://space)/?\\?([^#]+)(?:#.*)?");
    private static final Pattern ROOM_QUERY=Pattern.compile(
            "(?i)(?:(?:https?://)?live\\.bilibili\\.com(?:/h5)?|bilibili://live)/?\\?([^#]+)(?:#.*)?");
    private static final Pattern SHORT=Pattern.compile(
            "(?i)(?:https?://)?b23\\.tv/([a-z0-9_-]{4,32})"+TAIL);
    private static final Pattern LINK=Pattern.compile(
            "(?i)(?:^|[\\s\\u3000，。；：:、【】（）()<>《》「」,;\"'！!])"
            +"((?:(?:https?|bilibili)://|(?:space|live|m)\\.bilibili\\.com[/?]|b23\\.tv/)"
            +"[^\\s\\u3000，。；：【】（）()<>《》「」\"'！!]+)");
    private static final Pattern UID_LABEL=Pattern.compile(
            "(?i)(?:uid|mid|用户\\s*(?:id|号))\\s*[:：=#]?\\s*"+UID_DIGITS+TAIL);
    private static final Pattern ROOM_LABEL=Pattern.compile(
            "(?i)(?:room(?:_?id)?|(?:直播间|房间)\\s*(?:id|号)?|房号)\\s*[:：=#]?\\s*([1-9][0-9]{0,14})"+TAIL);
    private static final Pattern DIGITS=Pattern.compile(UID_DIGITS+TAIL);

    // Saving can resolve an identifier, but must never search arbitrary pasted text.
    boolean needsLookupOnSave() {
        return kind==Kind.UID || kind==Kind.SHORT;
    }

    // Only these canonical values may enter an editor from another app. Never import
    // arbitrary shared prose as a search term, a nickname or a URL to fetch.
    static String sharedInput(String text) {
        Target target=parse(text);
        switch(target.kind) {
            case ROOM: return "房间号 "+target.value;
            case UID: return "UID "+target.value;
            case SHORT: return "https://b23.tv/"+target.value;
            case NUMBER: return target.value;
            default: return null;
        }
    }

    static Target parse(String input) {
        if(input==null || input.length()>4096) return INVALID;
        String q=input.replace('\u3000',' ').trim();
        if(q.isEmpty()) return INVALID;
        Matcher urls=LINK.matcher(q);
        if(urls.find()) {
            String url=urls.group(1).replaceFirst("[.,;]+$","");
            if(urls.find()) return INVALID;
            return fromLink(url);
        }
        Matcher m=ROOM_LABEL.matcher(q);
        if(m.matches()) return new Target(Kind.ROOM,m.group(1));
        m=UID_LABEL.matcher(q);
        if(m.matches()) return new Target(Kind.UID,m.group(1));
        m=DIGITS.matcher(q);
        if(m.matches()) {
            String digits=m.group(1);
            // Some UIDs are just as short as a room number. Never guess from those.
            return new Target(Room.parse(digits)==null ? Kind.UID : Kind.NUMBER,digits);
        }
        if(q.length()>48 || q.matches("(?s).*[/?#&=:\\\\：\\p{Cntrl}].*")
                || q.matches("(?i)(?:(?:uid|mid|room_?id|房间号|直播间号)\\s*)?[+-]?[0-9]+")
                || q.matches("(?i).*(?:bilibili\\.com|b23\\.tv).*")) return INVALID;
        return new Target(Kind.NAME,q);
    }

    // Redirects are parsed as a whole. Never scan an arbitrary Location for embedded URLs.
    static Target fromLink(String url) {
        if(url==null || url.length()>4096 || url.matches("(?s).*\\p{Cntrl}.*")) return INVALID;
        if(url.startsWith("//")) url="https:"+url;
        if(url.matches("[0-9]+")) return INVALID;
        String room=Room.parse(url);
        if(room!=null && !url.trim().equals(room)) return new Target(Kind.ROOM,room);
        Matcher m=PROFILE.matcher(url);
        if(m.matches()) return new Target(Kind.UID,m.group(1));
        m=PROFILE_QUERY.matcher(url);
        if(m.matches()) return parameter(m.group(1),Kind.UID);
        m=ROOM_QUERY.matcher(url);
        if(m.matches()) return parameter(m.group(1),Kind.ROOM);
        m=SHORT.matcher(url);
        if(m.matches()) return new Target(Kind.SHORT,m.group(1));
        return INVALID;
    }

    private static Target parameter(String query,Kind kind) {
        Target result=INVALID;
        for(String pair:query.split("&")) {
            int index=pair.indexOf('=');
            if(index<1) continue;
            String key=pair.substring(0,index);
            if(!key.matches(kind==Kind.UID ? "(?i)uid|mid" : "(?i)room_?id")) continue;
            String id=pair.substring(index+1);
            if(!id.matches("[1-9][0-9]{0,18}") || (kind==Kind.ROOM && Room.parse(id)==null)) return INVALID;
            if(result!=INVALID && !result.value.equals(id)) return INVALID;
            result=new Target(kind,id);
        }
        return result;
    }
}
