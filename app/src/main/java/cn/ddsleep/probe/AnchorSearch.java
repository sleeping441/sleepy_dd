package cn.ddsleep.probe;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static cn.ddsleep.probe.MainActivity.*;

/** One input in the editor. Only the chosen room number leaves this component. */
final class AnchorSearch {
    private final MainActivity a;
    private final EditText input,alias;
    private final LinearLayout panel;
    private final Consumer<String> save;
    private final ExecutorService requests=Executors.newFixedThreadPool(2);
    private Future<?> pending;
    private int revision;
    private String suggested="";

    AnchorSearch(MainActivity a,EditText input,EditText alias,LinearLayout panel,Consumer<String> save) {
        this.a=a;
        this.input=input;
        this.alias=alias;
        this.panel=panel;
        this.save=save;
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable s){
                if(!suggested.isEmpty() && suggested.contentEquals(alias.getText())) alias.setText("");
                suggested="";
                changed();
            }
        });
        input.setOnEditorActionListener((v,action,e)->{
            if(action!=EditorInfo.IME_ACTION_SEARCH) return false;
            submit(false);
            return true;
        });
        changed();
    }

    void close() {
        revision++;
        requests.shutdownNow();
    }

    private Target value() { return Target.parse(input.getText().toString()); }

    private void changed() {
        revision++;
        if(pending!=null) pending.cancel(true);
        pending=null;
        input.setError(null);
        panel.removeAllViews();
        Target t=value();
        switch(t.kind) {
            case NUMBER:
                a.text(panel,"这是房间号还是 UID？",13,SOFT,false,0);
                LinearLayout choices=a.row(panel,6);
                a.weight(a.btn(choices,"用作房间号",SUB,ACCENT,0,v->fill(t.value,"",false)),1,0);
                a.weight(a.btn(choices,"按 UID 查询",SUB,ACCENT,0,v->lookup(asUid(t),false)),1,8);
                return;
            case ROOM:
                a.text(panel,"房间号 "+t.value+"，可直接保存",13,TEAL,false,0);
                a.btn(panel,"查询主播名",SUB,ACCENT,6,v->lookup(t,false));
                return;
            case UID:
                a.btn(panel,"查询 UID "+t.value,SUB,ACCENT,0,v->lookup(t,false));
                return;
            case SHORT:
                a.btn(panel,"解析 B 站短链接",SUB,ACCENT,0,v->lookup(t,false));
                return;
            case NAME:
                LinearLayout search=a.row(panel,0);
                a.weight(a.btn(search,"应用内查询",SUB,ACCENT,0,v->lookup(t,false)),1,0);
                a.weight(a.btn(search,"去 B 站搜",SUB,ACCENT,0,v->openSearch(t.value)),1,8);
                a.text(panel,"找到主播后，将主页或直播间分享给 dd睡眠室。",13,SOFT,false,6);
                return;
            default:
                String tip=input.getText().toString().trim().isEmpty() ?
                        "可以直接粘贴 B 站分享内容" : "请填写一个主播的昵称、UID、房间号或链接";
                a.text(panel,tip,13,SOFT,false,0);
        }
    }

    private static Target asUid(Target t) {return Target.parse("UID:"+t.value);}

    void submit(boolean saving) {
        if(pending!=null || requests.isShutdown()) return;
        Target t=value();
        if(t.kind==Target.Kind.INVALID) {
            input.setError("请填写昵称、UID、房间号或 B 站链接");
            input.requestFocus();
        } else if(t.kind==Target.Kind.NUMBER) {
            new AlertDialog.Builder(a).setTitle(t.value+" 是什么号码？")
                    .setItems(new String[]{"房间号","UID（查询对应直播间）"},(d,i)->{
                        if(i==0) fill(t.value,"",saving);
                        else lookup(asUid(t),saving);
                    }).show();
        } else if(t.kind==Target.Kind.ROOM && saving) {
            save.accept(t.value);
        } else if(!saving || t.needsLookupOnSave()) {
            lookup(t,saving);
        } else {
            input.setError("请先搜索并选择主播，再保存");
            input.requestFocus();
        }
    }

    private void fill(String room,String name,boolean saving) {
        input.setText("房间号 "+room);
        input.setSelection(input.length());
        if(!name.isEmpty() && alias.getText().toString().trim().isEmpty()) {
            alias.setText(name);
            suggested=alias.getText().toString();
        }
        if(saving) save.accept(room);
    }

    private void lookup(Target target,boolean saving) {
        if(pending!=null || requests.isShutdown()) return;
        int ticket=++revision;
        InputMethodManager keyboard=a.getSystemService(InputMethodManager.class);
        if(keyboard!=null) keyboard.hideSoftInputFromWindow(input.getWindowToken(),0);
        panel.removeAllViews();
        a.text(panel,"正在查询…",14,SOFT,false,0);
        pending=requests.submit(()->{
            try {
                Target t=target.kind==Target.Kind.SHORT ? LiveRoom.expand(target) : target;
                if(Thread.currentThread().isInterrupted()) return;
                if(target.kind==Target.Kind.SHORT && t.kind==Target.Kind.ROOM) {
                    deliver(ticket,()->fill(t.value,"",saving));
                    return;
                }
                List<Anchor> rows=LiveRoom.search(t);
                deliver(ticket,()->show(t,rows,saving));
            } catch(Exception ex) {
                String error=LiveRoom.error(ex);
                deliver(ticket,()->unavailable(target,error));
            }
        });
    }

    private void deliver(int ticket,Runnable action) {
        a.handler.post(()->{
            if(ticket!=revision || a.isDestroyed() || a.isFinishing()) return;
            pending=null;
            action.run();
        });
    }

    private void show(Target t,List<Anchor> rows,boolean saving) {
        if(rows.isEmpty()) {unavailable(t,null);return;}
        if(t.kind!=Target.Kind.NAME) {
            Anchor match=rows.get(0);
            fill(match.room,match.name,saving);
            return;
        }
        panel.removeAllViews();
        a.text(panel,"选择主播",14,TEAL,true,0);
        for(Anchor item:rows) {
            Button button=a.btn(panel,item.name+"\n房间 "+item.room+"  ·  UID "+item.uid,
                    FIELD,INK,6,v->fill(item.room,item.name,false));
            button.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            button.setTextSize(14);
        }
    }

    private void unavailable(Target t,String error) {
        changed();
        String why;
        if(error==null) why="没有找到匹配的直播间。";
        else if(error.matches("HTTP (403|412|429)|API -(352|412|509|799)"))
            why="B 站暂时限制了查询（"+error+"）。";
        else if(t.kind==Target.Kind.SHORT) why="短链接未能解析为主页或直播间。";
        else if(error.equals("UnknownHostException") || error.equals("SocketTimeoutException"))
            why="网络连接失败。";
        else why="查询失败（"+error+"）。";
        String help=t.kind==Target.Kind.ROOM ? "可以直接保存房间号。" :
                t.kind==Target.Kind.NAME ? "可直接粘贴主页或直播间链接。" : "试试完整的直播间链接。";
        a.text(panel,why+help,14,SOFT,false,8);
    }

    private void openSearch(String keyword) {
        Uri deep=Uri.parse("bilibili://search").buildUpon().appendQueryParameter("keyword",keyword).build();
        for(String pkg:Probe.PACKAGES) {
            try {a.startActivity(new Intent(Intent.ACTION_VIEW,deep).setPackage(pkg));return;}
            catch(ActivityNotFoundException | SecurityException ignored) {}
        }
        Uri web=Uri.parse("https://search.bilibili.com/upuser").buildUpon()
                .appendQueryParameter("keyword",keyword).build();
        try {a.startActivity(new Intent(Intent.ACTION_VIEW,web));}
        catch(ActivityNotFoundException | SecurityException ex){a.toast("请在 B 站复制主页或直播间链接");}
    }
}
