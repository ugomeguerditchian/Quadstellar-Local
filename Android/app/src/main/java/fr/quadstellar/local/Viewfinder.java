package fr.quadstellar.local;

import android.app.*;

import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;

/** Preview settings without sending commands. */
final class Viewfinder extends FrameLayout {
    final Chassis model;
    private final Controls host;
    private final TextView angle;
    private final Tool play;
    private final Tool expand;
    boolean compact;
    private int dp(int n){return host.dp(n);}
    Viewfinder(Controls activity,boolean full,Runnable iconClick) {
        super(activity);
        host=activity;
        model=new Chassis(host);
        addView(model,-1,-1);
        model.setOnClickListener(v->iconClick.run());
        if(full) model.setContentDescription(L.s("Drag to rotate the case. Tap to go back.",
                "Faire pivoter le boîtier. Toucher pour revenir."));
        angle=host.btn("",Controls.SUB,0xc6141f2c,this::cameras);
        angle.setTextSize(12); angle.setMinHeight(dp(38)); host.pad(angle,10,5);
        model.onAngle(this::label); label();
        place(angle,Gravity.BOTTOM|Gravity.START);
        expand=new Tool(full?1:0,full?L.s("Exit full screen", "Fermer le plein écran"):L.s("Expand preview", "Agrandir l’aperçu"),iconClick);
        place(expand,Gravity.BOTTOM|Gravity.END);
        play=new Tool(2,L.s("Pause animation", "Suspendre l’animation"),()->pause(!model.paused));
        place(play,Gravity.TOP|Gravity.END);
    }

    private void label() {
        float a=Math.abs(model.yaw());
        String name=a<1?L.s("Front", "Face"):a>179?L.s("Rear", "Arrière"):
                Math.abs(a-32)<1?L.s("Three-quarter", "Trois quarts"):
                Math.round(a)+"° "+(model.yaw()<0?L.s("L", "G"):L.s("R", "D"));
        angle.setText(name+"  ▾");
        angle.setContentDescription(L.s("Choose viewing angle, ", "Choisir l’angle, ")+name);
    }
    void pause(boolean paused) {
        model.setPaused(paused);
        play.kind=paused?3:2;
        play.setContentDescription(paused?L.s("Play animation", "Lire l’animation"):L.s("Pause animation", "Suspendre l’animation"));
        play.invalidate();
    }
    void refresh(LightProfiles.Scene scene,boolean small) {
        compact=small;
        model.update(scene);
        angle.setVisibility(small?GONE:VISIBLE);
        expand.setVisibility(small?GONE:VISIBLE);
        play.setVisibility(!small && PreviewLight.periodSeconds(scene)>0?VISIBLE:GONE);
    }
    private void cameras() {
        String[] options={L.s("Three-quarter left", "Trois quarts gauche"),L.s("Front", "Face"),
                L.s("Three-quarter right", "Trois quarts droite"),L.s("Rear", "Arrière")};
        new AlertDialog.Builder(host).setTitle(L.s("Viewing angle", "Angle de vue")).setItems(options,(dialog,i)->{
            model.aim(new float[]{-32,0,32,180}[i],new float[]{13,0,13,5}[i]);
        }).setNegativeButton(L.s("Cancel", "Annuler"),null).show();
    }
    void place(View v,int where) {
        LayoutParams p=new LayoutParams(-2,-2,where);
        p.setMargins(dp(1),dp(2),dp(1),dp(2)); addView(v,p);
    }

    void openFull(LightProfiles.Scene scene,Runnable onClose) {
        Dialog d=new Dialog(host,android.R.style.Theme_Material_NoActionBar);
        LinearLayout l=host.stack(); l.setFitsSystemWindows(true); l.setBackgroundColor(Controls.BG);
        host.pad(l,14,12);
        Viewfinder big=new Viewfinder(host,true,d::dismiss);
        big.model.phase=model.phase;
        big.model.position(model.yaw(),model.pitch());
        big.pause(model.paused);
        big.refresh(scene,false);
        l.addView(big,new LinearLayout.LayoutParams(-1,0,1));
        TextView hint=host.text(L.s("Drag to rotate the case", "Glisse pour faire pivoter le boîtier"),14,Controls.SUB,false);
        hint.setGravity(Gravity.CENTER);host.pad(hint,4,10);l.addView(hint);
        d.setContentView(l);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(Controls.BG));
        d.getWindow().setLayout(-1,-1);
        model.setPlaying(false);
        d.setOnDismissListener(ignored->{
            model.phase=big.model.phase;
            model.position(big.model.yaw(),big.model.pitch());pause(big.model.paused);
            model.setPlaying(true);onClose.run();
        });
        d.show();
    }

    private final class Tool extends View {
        int kind;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Tool(int id,String name,Runnable action) {
            super(host);
            kind=id; setContentDescription(name);
            setMinimumWidth(dp(40));setMinimumHeight(dp(40));
            host.touch(this,0xc6141f2c,13,action);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(1.75f);paint.setStrokeJoin(Paint.Join.ROUND);paint.setColor(Controls.INK);
        }
        @Override protected void onMeasure(int w,int h){ setMeasuredDimension(dp(40),dp(40)); }
        @Override protected void onDraw(Canvas c) {
            c.save(); c.translate(getWidth()*.5f,getHeight()*.5f); c.scale(getWidth()/40f,getHeight()/40f);
            if(kind==0) for(int i=0;i<4;i++) {
                c.drawLine(-8,-8,-3.6f,-8,paint); c.drawLine(-8,-8,-8,-3.6f,paint); c.rotate(90);
            } else if(kind==1) {
                c.drawLine(-6,-6,6,6,paint);c.drawLine(-6,6,6,-6,paint);
            } else if(kind==2) {
                c.drawLine(-3.4f,-6,-3.4f,6,paint);c.drawLine(3.4f,-6,3.4f,6,paint);
            } else {
                Path p=new Path();p.moveTo(-4,-7);p.lineTo(7,0);p.lineTo(-4,7);p.close();c.drawPath(p,paint);
            }
            c.restore();
        }
    }
}
