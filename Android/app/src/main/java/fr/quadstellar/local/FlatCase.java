package fr.quadstellar.local;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Front diagram with one channel for each strip, the diamond and the center mark. */
final class FlatCase extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private LightProfiles.Scene s;
    private final Chassis owner;
    private long previous;

    FlatCase(Context context,Chassis owner) {
        super(context);
        this.owner=owner;
        setContentDescription(L.s("Front view with the selected colors", "Aperçu de la façade et des couleurs sélectionnées"));
    }

    void update(LightProfiles.Scene scene) {
        s = scene;
        invalidate();
    }

    private int led(int i) {
        if (!s.on || s.mode == 20) return 0xff384855;
        return PreviewLight.color(s,i,.5f,owner.phase);
    }

    private int alpha(int color, int a) { return (color & 0x00ffffff) | (a << 24); }
    private void solid(int color) {
        p.setShader(null);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
    }
    private void gradient(int c1,int c2) {
        solid(Color.WHITE);
        p.setShader(new LinearGradient(-93,-90,-22,-9,c1,c2,Shader.TileMode.CLAMP));
    }
    private void polygon(Canvas c, float... xy) {
        path.reset();
        path.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2) path.lineTo(xy[i],xy[i+1]);
        path.close();
        c.drawPath(path,p);
    }

    private void chamber(Canvas c, int i) {
        gradient(0xff9caab4,0xff26313c);
        polygon(c,-99,-64,-83,-84,-64,-99,-11,-78,-2,-66,-2,-19,-19,-2,-66,-2,-78,-11);
        solid(0xff05090f);
        polygon(c,-97,-64,-82,-82,-64,-97,-12,-77,-4,-65,-4,-19,-19,-4,-65,-4,-77,-12);
        gradient(0xff4b596a,0xff151e28);
        polygon(c,-96,-64,-82,-82,-64,-96,-14,-76,-9,-70,-9,-38,-38,-9,-70,-9,-76,-14);
        solid(0xff0a121b);
        polygon(c,-93,-64,-80,-80,-64,-93,-14,-74,-12,-70,-12,-41,-41,-12,-70,-12,-74,-14);
        // Tinted glass and a fan behind the vent.
        gradient(i==0||i==3 ? 0xff354558 : 0xff29384a,0xff101923);
        polygon(c,-92,-64,-79,-79,-64,-92,-15,-73,-14,-69,-14,-42,-42,-14,-69,-14,-73,-15);
        c.save();
        c.clipPath(path);
        c.translate(-50,-50);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f);
        p.setShader(null);
        p.setColor(0x883b4b5c);
        c.drawCircle(0,0,31,p);
        for(int j=0;j<9;j++) {
            solid(0x6622303e);
            path.reset(); path.moveTo(-2,-6); path.quadTo(-20,-14,-9,-27);
            path.quadTo(-4,-30,4,-28); path.quadTo(-8,-21,2,-6);
            path.close(); c.drawPath(path,p); c.rotate(40);
        }
        solid(0x88121d29); c.drawCircle(0,0,8,p);
        c.restore();
        solid(i==0||i==2 ? 0x184b7694 : 0x146192bf);
        polygon(c,-92,-64,-79,-79,-64,-92,-15,-73,-14,-53,-80,-35);
        solid(0x4ab3cadd);
        polygon(c,-92,-64,-79,-79,-64,-92,-15,-73,-64,-91,-79,-78);
        solid(0xff435164);
        polygon(c,-39,-9,-9,-39,-6,-34,-6,-20,-20,-6,-34,-6);
        for (int j=0;j<5;j++) {
            solid(0xff0e1821);
            float x=-35+j*5.5f,y=-9-j*5.5f;
            polygon(c,x,y,x+4,y-4,x+5,y-2,x+2,y+2);
        }
    }

    @Override protected void onDraw(Canvas c) {
        if (s==null) return;
        if(owner.advancing(s)) {
            long now=android.os.SystemClock.uptimeMillis();
            owner.advance(s,previous==0?0:now-previous);
            previous=now;
            postInvalidateDelayed(33);
        } else previous=0;
        c.save();
        c.translate(getWidth()/2f,getHeight()/2f);
        float k=Math.min(getWidth(),getHeight())/218f;
        c.scale(k,k);
        int back=led(4);
        solid(Color.WHITE);
        p.setShader(new RadialGradient(0,0,109,new int[]{alpha(back,95),alpha(back,35),alpha(back,0)},new float[]{0,.63f,1}, Shader.TileMode.CLAMP));
        c.drawCircle(0,0,128,p);
        for (int i=0;i<4;i++) { chamber(c,i); c.rotate(90); }
        for (int i=0;i<4;i++) {
            int color=led(i);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int width:new int[]{15,9,5,2}) {
                solid(alpha(color, width==2?255:width==5?108:width==9?45:18));
                p.setStrokeWidth(width);
                c.drawLine(0,-65,0,-18,p);
            }
            c.rotate(90);
        }
        int center=led(4);
        c.rotate(45);
        solid(0xff050b13); c.drawRect(-14,-14,14,14,p);
        solid(center);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2);
        c.drawRect(-12,-12,12,12,p);
        solid(alpha(led(5),210)); c.drawRect(-5,-5,5,5,p);
        solid(0xff0b1119); c.drawRect(-2,-2,2,2,p);
        c.restore();
    }
}
