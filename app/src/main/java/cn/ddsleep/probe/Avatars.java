package cn.ddsleep.probe;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import static cn.ddsleep.probe.MainActivity.*;

/** A visible room keeps its portrait when the roster is reordered. */
final class Avatars {
    private final MainActivity a;
    private final ExecutorService workers=Executors.newFixedThreadPool(2);
    private final Map<String,TextView> portraits=new HashMap<>();

    Avatars(MainActivity a) {this.a=a;}

    void retain(List<Plan> plans) {
        Set<String> ids=new HashSet<>();
        for(Plan p:plans) ids.add(p.room);
        portraits.keySet().retainAll(ids);
    }

    FrameLayout addTo(LinearLayout row,Plan p,int index,boolean sortable) {
        FrameLayout grip=new FrameLayout(a);
        LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(a.dp(56),a.dp(56));
        layout.setMarginEnd(a.dp(10));
        row.addView(grip,layout);
        TextView face=portraits.get(p.room);
        if(face==null) {
            face=new TextView(a);
            face.setGravity(Gravity.CENTER);
            face.setTextSize(19);
            face.setTextColor(ACCENT);
            face.setTypeface(Typeface.DEFAULT_BOLD);
            face.setBackground(a.shape(SUB,26));
            face.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v,Outline out) {
                    out.setOval(0,0,v.getWidth(),v.getHeight());
                }
            });
            face.setClipToOutline(true);
            portraits.put(p.room,face);
            load(p.room,face);
        } else if(face.getParent()!=null) {
            ((ViewGroup)face.getParent()).removeView(face);
        }
        if(!(face.getBackground() instanceof BitmapDrawable)) face.setText(Anchor.initials(p));
        grip.addView(face,new FrameLayout.LayoutParams(a.dp(52),a.dp(52),Gravity.START|Gravity.TOP));
        grip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if(sortable) {
            TextView rank=new TextView(a);
            rank.setText(Integer.toString(index+1));
            rank.setGravity(Gravity.CENTER);
            rank.setTextColor(FIELD);
            rank.setTextSize(12);
            rank.setTypeface(Typeface.DEFAULT_BOLD);
            rank.setMinWidth(a.dp(23));
            rank.setMinHeight(a.dp(23));
            rank.setPadding(a.dp(5),0,a.dp(5),0);
            GradientDrawable chip=a.shape(index==0?GOLD:ACCENT,13);
            chip.setStroke(a.dp(2),CARD);
            rank.setBackground(chip);
            grip.addView(rank,new FrameLayout.LayoutParams(-2,-2,Gravity.END|Gravity.BOTTOM));
            grip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            face.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            rank.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            grip.setContentDescription(p.label()+"的头像，优先级第"+(index+1)+"，拖动或点按排序");
            grip.setFocusable(true);
        }
        return grip;
    }

    private void load(String room,TextView face) {
        workers.execute(()->{
            try {
                byte[] bytes=LiveRoom.avatar(room);
                BitmapFactory.Options info=new BitmapFactory.Options();
                info.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(bytes,0,bytes.length,info);
                if(info.outWidth<=0 || info.outHeight<=0 || info.outWidth>512 || info.outHeight>512) return;
                Bitmap image=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
                if(image==null || Thread.currentThread().isInterrupted()) return;
                a.handler.post(()->{
                    if(a.isDestroyed() || portraits.get(room)!=face) return;
                    face.setText("");
                    face.setBackground(new BitmapDrawable(a.getResources(),image));
                });
            } catch(Exception ignored) { /* The initial remains a working drag target. */ }
        });
    }
    void close() {
        portraits.clear();
        workers.shutdownNow();
    }
}
