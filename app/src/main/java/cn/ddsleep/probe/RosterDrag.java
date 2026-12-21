package cn.ddsleep.probe;

import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;

/** Keep the original child attached until UP so cancellation never changes the saved order. */
final class RosterDrag implements View.OnTouchListener {
    private final ScrollView scroll;
    private final LinearLayout list;
    private final View card;
    private final int from, slop, edge;
    private final IntConsumer move;
    private final int[] location=new int[2];
    private int to, initialScroll;
    private float start, finger;
    private boolean down, moving;

    RosterDrag(ScrollView scroll, LinearLayout list, View card, int index, IntConsumer move) {
        this.scroll=scroll; this.list=list; this.card=card; this.from=index; this.move=move;
        slop=ViewConfiguration.get(scroll.getContext()).getScaledTouchSlop();
        edge=(int)(52*scroll.getResources().getDisplayMetrics().density);
    }

    @Override public boolean onTouch(View handle,MotionEvent event) {
        switch(event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if(!handle.isEnabled() || !TimerService.status.isEmpty()) return false;
                start=finger=event.getRawY();
                initialScroll=scroll.getScrollY();
                to=from; down=true;
                list.requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if(!down) return false;
                finger=event.getRawY();
                if(!moving && Math.abs(finger-start)>slop) {
                    moving=true;
                    card.setTranslationZ(edge/5f);
                    card.setAlpha(.9f);
                    list.postOnAnimation(frame);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if(!down) return false;
                boolean reorder=moving;
                if(reorder) { finger=event.getRawY(); position(); }
                reset();
                if(reorder) { if(to!=from) move.accept(to); }
                else handle.performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                reset(); return true;
            default: return down;
        }
    }

    private final Runnable frame=new Runnable() {
        public void run() {
            if(!moving || !card.isShown() || !list.isEnabled() || !TimerService.status.isEmpty()) {
                reset(); return;
            }
            scroll.getLocationOnScreen(location);
            float y=finger-location[1];
            if(y<edge) scroll.scrollBy(0,-edge/8);
            else if(y>scroll.getHeight()-edge) scroll.scrollBy(0,edge/8);
            position();
            list.postOnAnimation(this);
        }
    };

    private void position() {
        float dy=finger-start+scroll.getScrollY()-initialScroll;
        dy=Math.max(-card.getTop(),Math.min(list.getHeight()-card.getBottom(),dy));
        card.setTranslationY(dy);
        float top=card.getTop()+dy, bottom=card.getBottom()+dy;
        to=from;
        int height=card.getHeight()+((LinearLayout.LayoutParams)card.getLayoutParams()).topMargin;
        for(int i=0;i<list.getChildCount();i++) {
            View other=list.getChildAt(i);
            if(i==from) continue;
            float middle=other.getTop()+other.getHeight()/2f;
            if(i<from && top<middle) { to=Math.min(to,i); other.setTranslationY(height); }
            else if(i>from && bottom>middle) { to=i; other.setTranslationY(-height); }
            else other.setTranslationY(0);
        }
    }
    private void reset() {
        down=moving=false;
        list.removeCallbacks(frame);
        list.requestDisallowInterceptTouchEvent(false);
        card.setTranslationZ(0); card.setAlpha(1);
        for(int i=0;i<list.getChildCount();i++) list.getChildAt(i).setTranslationY(0);
    }
}
