package fr.quadstellar.local;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;
import static android.view.ViewGroup.LayoutParams.*;

abstract class Controls extends Activity {
    static final int BG=0xff0b1119, PANEL=0xff141f2c, LINE=0xff283749, TINT=0xff163a3c;
    static final int INK=0xfff2f7fc, SUB=0xffa5b7ca, MINT=0xff61e5cf, WARN=0xffffbd87;
    static final int FULL=MATCH_PARENT, AUTO=WRAP_CONTENT;

    @Override protected void onCreate(Bundle state) {
        L.setLanguage(getSharedPreferences("local", MODE_PRIVATE).getString("ui.language", "system"));
        super.onCreate(state);
    }

    int dp(int v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    void pad(View v,int x,int y) { v.setPadding(dp(x),dp(y),dp(x),dp(y)); }
    LinearLayout stack() {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    LinearLayout row() {
        LinearLayout l=new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    <T extends View> T add(LinearLayout parent,T v,int top) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(FULL,AUTO);
        lp.topMargin=dp(top);
        parent.addView(v,lp);
        return v;
    }
    void part(LinearLayout parent,View v,float weight,int gap) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(weight>0?0:AUTO,AUTO,weight);
        lp.setMarginStart(dp(gap)); parent.addView(v,lp);
    }
    GradientDrawable shape(int color,int r) {
        GradientDrawable g=new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(r));
        return g;
    }
    void touch(View v, int color, int radius, Runnable onClick) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2a8799a6),shape(color,radius),null));
        v.setFocusable(true); v.setOnClickListener(x -> onClick.run());
    }
    TextView text(String value, int size, int color, boolean bold) {
        TextView t=new TextView(this);
        t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setIncludeFontPadding(false); t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    TextView btn(String value, int ink, int fill, Runnable onClick) {
        TextView b=text(value,15,ink,true);
        b.setGravity(Gravity.CENTER); b.setMinHeight(dp(48)); pad(b,10,8);
        touch(b,fill,13,onClick);
        return b;
    }
    LinearLayout panel(LinearLayout parent,int top) {
        LinearLayout p=add(parent,stack(),top);
        p.setBackground(shape(PANEL,19)); pad(p,16,14);
        return p;
    }
    void rule(LinearLayout parent) {
        View line=new View(this); line.setBackgroundColor(LINE);
        parent.addView(line,FULL,dp(1));
    }
    void segment(LinearLayout parent,String[] words,int which,IntConsumer change) {
        LinearLayout l=add(parent,row(),10);
        l.setBackground(shape(BG,13)); pad(l,3,3);
        for(int i=0;i<words.length;i++) {
            final int choice=i;
            TextView t=btn(words[i],which==i?MINT:SUB,which==i?TINT:BG,()->change.accept(choice));
            t.setSelected(which==i); t.setTextSize(14); t.setMinHeight(dp(43)); pad(t,3,7);
            part(l,t,1,0);
        }
    }
    void chooser(LinearLayout parent,String title, String value, Runnable onClick) {
        LinearLayout l=add(parent,row(),0); l.setMinimumHeight(dp(52)); touch(l,0,9,onClick);
        TextView a=text(title,15,SUB,false), b=text(value+"   ›",15,INK,true);
        b.setGravity(Gravity.END|Gravity.CENTER_VERTICAL); part(l,a,1,0); part(l,b,1.8f,6);
    }
    void slider(LinearLayout parent,String name,int min,int max,int value,String unit,int tint,IntConsumer change) {
        LinearLayout l=add(parent,row(),10);
        TextView number=text(value+unit,15,INK,true);
        part(l,text(name,15,SUB,false),1,0); part(l,number,0,4);
        SeekBar bar=new SeekBar(this);
        bar.setContentDescription(name); bar.setMin(min); bar.setMax(max); bar.setProgress(value);
        bar.setProgressTintList(ColorStateList.valueOf(tint));
        bar.setThumbTintList(ColorStateList.valueOf(tint));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0xff394a5d));
        bar.setMinimumHeight(dp(42)); pad(bar,12,0);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s,int i,boolean user) {
                if (user) {number.setText(i+unit); change.accept(i);}
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        add(parent,bar,0);
    }
    void say(String msg) { Toast.makeText(this,msg,Toast.LENGTH_SHORT).show(); }
    void alert(String title,String message) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton(L.s("Close", "Fermer"),null).show();
    }
    void confirm(String title, String message, String action, Runnable ok) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setNegativeButton(L.s("Cancel", "Annuler"),null).setPositiveButton(action,(d,w)->ok.run()).show();
    }
    String hex(int rgb) { return String.format(Locale.ROOT,"#%06X",rgb&0xffffff); }

    class Swatch extends View {
        final int color;

        Swatch(int color,boolean selected, Runnable click) {
            super(Controls.this); this.color=color;
            setContentDescription(color==0?L.s("Custom color", "Couleur personnalisée"):L.s("Color ", "Couleur ")+hex(color));
            setFocusable(true); setSelected(selected); setOnClickListener(v->click.run());
        }
        @Override protected void onMeasure(int w,int h) { setMeasuredDimension(MeasureSpec.getSize(w),dp(48)); }
        @Override protected void onDraw(Canvas c) {
            float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(dp(14),x-dp(5));
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            if (color==0) p.setShader(new SweepGradient(x,y,new int[]{0xffff6180,0xfffdaf51,0xff6afba9,0xff65defc,0xff936afa,0xffff6180},null));
            else p.setColor(color);
            c.drawCircle(x,y,r,p);
            p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(2));
            if (isSelected()||isFocused()) { p.setColor(INK); c.drawCircle(x,y,r+dp(3),p); }
            if (color==0) {
                p.setColor(BG); p.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(x-r*.35f,y,x+r*.35f,y,p); c.drawLine(x,y-r*.35f,x,y+r*.35f,p);
            }
        }
    }
}
