package cn.ddsleep.probe;

import android.content.ClipData;
import android.content.Intent;
import android.text.Html;
import android.text.Spanned;
import android.text.style.URLSpan;

/** Read a single ShareSheet target without opening attachments or using the clipboard. */
final class SharedLink {
    private String value;

    static String read(Intent intent) {
        String type=intent.getType();
        if(!Intent.ACTION_SEND.equals(intent.getAction()) ||
                !("text/plain".equals(type) || "text/html".equals(type) || "text/uri-list".equals(type))) return null;
        try {
            SharedLink link=new SharedLink();
            link.text(intent.getCharSequenceExtra(Intent.EXTRA_TEXT));
            link.html(intent.getStringExtra(Intent.EXTRA_HTML_TEXT));
            // Android can mirror EXTRA_TEXT in ClipData. Other senders supply only ClipData.
            ClipData clip=intent.getClipData();
            if(clip!=null) {
                if(clip.getItemCount()!=1) return null;
                ClipData.Item item=clip.getItemAt(0);
                link.text(item.getText());
                link.html(item.getHtmlText());
                if(item.getUri()!=null) link.accept(item.getUri().toString());
            }
            return link.value;
        } catch(RuntimeException malformed) {
            // Invalid parcel, conflicting links, or oversized data from an external sender.
            return null;
        }
    }

    private void html(String html) {
        if(html==null) return;
        if(html.length()>4096) throw new IllegalArgumentException();
        text(Html.fromHtml(html,Html.FROM_HTML_MODE_LEGACY));
    }

    private void text(CharSequence text) {
        if(text==null) return;
        if(text.length()>4096) throw new IllegalArgumentException();
        if(text instanceof Spanned) {
            URLSpan[] links=((Spanned)text).getSpans(0,text.length(),URLSpan.class);
            if(links.length>1) throw new IllegalArgumentException();
            if(links.length==1) accept(links[0].getURL());
        }
        accept(text.toString());
    }

    private void accept(String raw) {
        String input=Target.sharedInput(raw);
        if(input==null) return;
        if(value!=null && !value.equals(input)) throw new IllegalArgumentException();
        value=input;
    }
}
