package cn.ddsleep.probe;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;
import static cn.ddsleep.probe.MainActivity.*;

final class Editor {
    private final MainActivity a;
    private final int index;
    private LinearLayout times,section;
    private EditText room,name;
    private Button useShare;
    private String shared;
    private Switch all;
    private final List<Slot> rows=new ArrayList<>();
    Editor(MainActivity a,int index) {this.a=a; this.index=index;}

    private EditText field(LinearLayout host,String value,String hint,boolean numeric) {
        EditText e=a.add(host,new EditText(a),6);
        e.setTextColor(INK);e.setTextSize(numeric?19:16);e.setHintTextColor(SOFT);
        e.setPadding(a.dp(9),a.dp(9),a.dp(9),a.dp(9));
        e.setMinHeight(a.dp(48));e.setBackground(a.shape(FIELD,11));e.setSingleLine();
        e.setInputType(numeric?InputType.TYPE_CLASS_NUMBER:InputType.TYPE_CLASS_TEXT);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(numeric?4:512)});
        e.setHint(hint);e.setText(value);e.setSelectAllOnFocus(true);
        e.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        if(numeric) {e.setGravity(Gravity.CENTER);e.setTypeface(Typeface.MONOSPACE);}
        return e;
    }
    private final class Slot {
        final LinearLayout row;
        final EditText start,stop;
        Slot(String s,String t) {
            row=a.row(times,6);
            start=a.weight(field(row,s.replace(":",""),"2300",true),1,0);
            start.setContentDescription("开始时间，四位数字");
            a.weight(a.text(row,"至",14,SOFT,false,0),0,6);
            stop=a.weight(field(row,t.replace(":",""),"0600",true),1,6);
            stop.setContentDescription("结束时间，四位数字");
            Button del=a.weight(a.btn(row,"×",SUB,SOFT,0,v->{
                if(rows.size()==1) {a.toast("至少保留一个时段，或选择全天监听");return;}
                times.removeView(row);rows.remove(this);
            }),0,6);
            del.setMinWidth(a.dp(40));del.setContentDescription("移除时段");
            start.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int offset,int before,int count){}
                public void afterTextChanged(Editable s){
                    if(start.hasFocus() && s.length()==4){stop.requestFocus();stop.selectAll();}
                }
            });
        }
    }
    private void pasteTarget() {
        ClipboardManager clipboard=a.getSystemService(ClipboardManager.class);
        ClipData clip;
        try {clip=clipboard==null ? null : clipboard.getPrimaryClip();}
        catch(SecurityException ex) {a.toast("请长按输入框粘贴");return;}
        CharSequence text=clip==null || clip.getItemCount()==0 ? null : clip.getItemAt(0).getText();
        if(text==null || text.toString().trim().isEmpty()) {a.toast("请先复制昵称、号码或链接");return;}
        if(text.length()>4096) {a.toast("内容太长，请只复制链接");return;}
        room.setText(text.toString().trim());
        room.setSelection(room.length());
    }

    // Returning from Bilibili must not overwrite an existing room or a typed draft.
    void offer(String input) {
        if(index<0 && room.length()==0) {
            fillShare(input);
            return;
        }
        useShare.setText("填入分享的"+input);
        useShare.setOnClickListener(v->fillShare(input));
        useShare.setVisibility(View.VISIBLE);
        useShare.requestFocus();
        useShare.post(()->useShare.requestRectangleOnScreen(
                new android.graphics.Rect(0,0,useShare.getWidth(),useShare.getHeight())));
    }
    private void fillShare(String input) {
        shared=input;
        room.setText(input);
        room.setSelection(room.length());
        useShare.setVisibility(View.GONE);
    }
    String sharedDraft() {
        return index<0 && shared!=null && shared.contentEquals(room.getText()) ? shared : null;
    }
    void open(String input,Runnable closed) {
        Plan old=index<0?null:a.plans.get(index);
        ScrollView scroll=new ScrollView(a);
        LinearLayout form=a.column();
        form.setPadding(a.dp(18),a.dp(6),a.dp(18),a.dp(12));
        form.setBackgroundColor(CARD);form.setFocusableInTouchMode(true);
        scroll.addView(form);
        LinearLayout heading=a.row(form,0);
        a.weight(a.text(heading,"主播",15,SOFT,false,0),1,0);
        a.weight(a.btn(heading,"粘贴",SUB,ACCENT,0,v->pasteTarget()),0,6);
        useShare=a.btn(form,"",SUB,TEAL,6,null);
        useShare.setVisibility(View.GONE);
        room=field(form,old==null?"":"房间号 "+old.room,"昵称、UID、房间号或 B 站链接",false);
        room.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4096)});
        if(input!=null) fillShare(input);
        LinearLayout lookup=a.add(form,a.column(),7);
        a.text(form,"备注名（选填）",14,SOFT,false,12);
        name=field(form,old==null?"":old.alias,"用于列表和直播回顾",false);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        all=a.toggle(form,"全天监听",old!=null && old.allDay);
        section=a.add(form,a.column(),0);
        a.text(section,"每天的监听时段",14,INK,true,4);
        a.text(section,"输入 2330 到 0630，表示晚上到次日早晨。",13,SOFT,false,3);
        times=a.add(section,a.column(),3);
        if(old!=null) for(Plan.Span s:old.spans) rows.add(new Slot(s.from,s.to));
        if(rows.isEmpty()) rows.add(new Slot("2300","0600"));
        a.btn(section,"＋ 添加时段",SUB,ACCENT,12,v->{
            Slot item=new Slot("","");rows.add(item);item.start.requestFocus();
        });
        section.setVisibility(all.isChecked()?View.GONE:View.VISIBLE);
        all.setOnCheckedChangeListener((v,on)->section.setVisibility(on?View.GONE:View.VISIBLE));
        AlertDialog d=new AlertDialog.Builder(a).setTitle(old==null?"添加主播":"编辑主播")
                .setView(scroll).setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        AnchorSearch search=new AnchorSearch(a,room,name,lookup,id->{
            if(!d.isShowing()) return;
            if(!TimerService.status.isEmpty()){a.toast("请先停止监听");return;}
            for(int j=0;j<a.plans.size();j++) if(j!=index && a.plans.get(j).room.equals(id)) {
                room.setError("已添加，请编辑原有时段");room.requestFocus();return;
            }
            List<Plan.Span> slots=new ArrayList<>();
            Set<String> distinct=new HashSet<>();
            for(Slot row:rows) {
                try {
                    Plan.Span span=new Plan.Span(row.start.getText().toString(),row.stop.getText().toString());
                    if(distinct.add(span.toString())) slots.add(span);
                } catch(IllegalArgumentException ex) {
                    if(all.isChecked()) continue;
                    row.start.requestFocus();row.start.setError(ex.getMessage());
                    a.toast(ex.getMessage());return;
                }
            }
            Plan next=new Plan(id,name.getText().toString(),all.isChecked(),old==null || old.enabled,slots);
            if(old==null)a.plans.add(next);else a.plans.set(index,next);
            a.save();a.render();d.dismiss();
        });
        d.setOnDismissListener(ignored->{search.close();closed.run();});
        d.setOnShowListener(dlg->d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->search.submit(true)));
        d.show();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
}
