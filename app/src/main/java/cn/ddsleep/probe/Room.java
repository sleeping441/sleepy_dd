package cn.ddsleep.probe;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Room {
    private static final Pattern LINK = Pattern.compile(
        "(?:(?:https?://)?live\\.bilibili\\.com/(?:blanc/|h5/)?|bilibili://live/)([1-9][0-9]{0,14})/?(?:[?#&=].*)?",
        Pattern.CASE_INSENSITIVE);

    static String parse(String value) {
        String text = value.trim();
        if (text.matches("[1-9][0-9]{0,14}")) return text;
        Matcher m = LINK.matcher(text);
        return m.matches() ? m.group(1) : null;
    }

    static String uri(String id, boolean web) {
        if (!id.matches("[1-9][0-9]{0,14}")) throw new IllegalArgumentException();
        return (web ? "https://live.bilibili.com/" : "bilibili://live/") + id;
    }
}
