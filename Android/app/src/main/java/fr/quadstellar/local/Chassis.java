package fr.quadstellar.local;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.SurfaceTexture;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.util.concurrent.atomic.AtomicBoolean;

/** Local preview independent of the Wi-Fi connection. */
final class Chassis extends FrameLayout implements TextureView.SurfaceTextureListener {
    private final TextureView texture;
    private FlatCase flat;
    private volatile Session session;
    private volatile float yaw=OrbitCamera.DEFAULT_YAW, pitch=OrbitCamera.DEFAULT_PITCH;
    private volatile boolean playing=true, visible=true;
    private volatile LightProfiles.Scene scene;
    private float fromX,fromY,baseYaw,basePitch;
    private boolean dragging, cancelTap;
    private final int slop;
    private ValueAnimator move;
    private Runnable orientation;
    Runnable notifyPose;
    boolean orbitVertical=true;
    volatile boolean paused;
    volatile double phase;
    java.util.function.IntConsumer onZone;

    Chassis(Context context) {
        super(context);
        setBackgroundColor(Controls.BG);
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        texture=new TextureView(context);
        texture.setOpaque(true);
        texture.setSurfaceTextureListener(this);
        addView(texture,-1,-1);
        setFocusable(true); setClickable(true);
        setContentDescription(L.s("3D case. Drag to rotate or tap to enlarge.",
                "Boîtier en 3D. Glisse pour tourner ou touche pour agrandir."));
    }
    void update(LightProfiles.Scene next) {
        scene=next.copy();
        if(flat!=null) flat.update(scene);
        request();
    }
    void setPlaying(boolean enable) { playing=enable; request(); }
    boolean advancing(LightProfiles.Scene state) {
        return playing && visible && !paused && ValueAnimator.areAnimatorsEnabled()
                && PreviewLight.periodSeconds(state)>0;
    }
    void advance(LightProfiles.Scene state,long elapsed) {
        LiveSequence run=getContext() instanceof LocalActivity?((LocalActivity)getContext()).live:null;
        if(run!=null && LiveEffects.valid(state.mode)) phase=run.displayedPhase;
        else phase=(phase+Math.min(250,elapsed)/(PreviewLight.periodSeconds(state)*1000.))%1.;
    }
    void setPaused(boolean pause) { paused=pause; request(); }
    float yaw() { return yaw; }
    float pitch() { return pitch; }
    void onAngle(Runnable change) { orientation=change; }
    void position(float x,float y) {
        yaw=(x%360+540)%360-180;
        pitch=Math.max(-14,Math.min(54,y));
        if(orientation!=null) orientation.run();
        if(notifyPose!=null) notifyPose.run();
        request();
    }
    void aim(float x,float y) {
        if(move!=null) move.cancel();
        final float start=yaw, up=pitch;
        final float diff=((x-start+540)%360)-180;
        move=ValueAnimator.ofFloat(0,1);
        move.setDuration(330);
        move.addUpdateListener(v->{
            float f=(float)v.getAnimatedValue();
            position(start+diff*f,up+(y-up)*f);
        });
        move.start();
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        float dx=e.getX()-fromX, dy=e.getY()-fromY;
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if(move!=null) move.cancel();
                fromX=e.getX(); fromY=e.getY(); baseYaw=yaw; basePitch=pitch;
                dragging=false; cancelTap=false;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if(!dragging && Math.max(Math.abs(dx),Math.abs(dy))>slop) {
                    if(!orbitVertical && Math.abs(dy)>Math.abs(dx)) {
                        getParent().requestDisallowInterceptTouchEvent(false); cancelTap=true;
                        return true;
                    }
                    dragging=true;
                }
                if(dragging && !cancelTap) position(baseYaw-240f*dx/getWidth(),basePitch+85f*dy/getHeight());
                return true;
            case MotionEvent.ACTION_POINTER_DOWN: cancelTap=true; return true;
            case MotionEvent.ACTION_UP:
                if(!dragging && !cancelTap) {
                    int hit=onZone==null || flat!=null ? -1 :
                            OrbitCamera.pick(yaw,pitch,getWidth(),getHeight(),e.getX(),e.getY());
                    if(hit<0) performClick();
                    else {performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onZone.accept(hit);}
                }
                getParent().requestDisallowInterceptTouchEvent(false); return true;
            case MotionEvent.ACTION_CANCEL:
                dragging=false; return true;
            default:return true;
        }
    }
    @Override protected void onWindowVisibilityChanged(int value) {
        super.onWindowVisibilityChanged(value);
        visible=value==VISIBLE; request();
    }
    @Override protected void onDetachedFromWindow() {
        if(move!=null) move.cancel();
        super.onDetachedFromWindow();
    }
    private void request(){
        if(flat!=null) flat.invalidate();
        else { Session s=session; if(s!=null) s.request(); }
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){
        Session s=new Session(t,w,h);session=s;s.resize(w,h);s.begin();
    }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){
        Session s=session;
        if(s!=null) {
            s.resize(w,h); s.request();
            // Some drivers still display the old buffer after the first swap.
            // Draw a second frame even for static lighting.
            s.handler.postDelayed(s::request,80);
        }
    }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) {
        Session s=session;
        if(s==null) return true;
        session=null; s.stop(); return false;
    }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture t) {}

    private final class Session {
        final HandlerThread thread=new HandlerThread("Quadstellar-3D");
        final Handler handler;
        final SurfaceTexture target;
        volatile int width,height;
        final AtomicBoolean scheduled=new AtomicBoolean();
        CaseRenderer renderer;
        boolean failed;
        long last;
        int previousMode=-1;
        Session(SurfaceTexture t,int w,int h) {
            target=t;width=w;height=h;
            thread.start(); handler=new Handler(thread.getLooper());
        }
        // Resampling the layer smooths fine bevels on small previews.
        void resize(int w,int h) {
            int factor=(w*h<510000 && Math.max(w,h)<=1024)?2:1;
            width=w*factor; height=h*factor;
            target.setDefaultBufferSize(width,height);
        }
        void begin(){
            handler.post(()->{
                try {
                    renderer=new CaseRenderer();
                    renderer.open(target,getContext().getAssets()); request();
                } catch(Exception e) { failure(e); }
            });
        }
        void request(){
            if(session==this && scheduled.compareAndSet(false,true)) handler.post(this::draw);
        }
        void draw(){
            scheduled.set(false);
            LightProfiles.Scene state=scene;
            if(session!=this || failed || !visible || !playing || state==null) { last=0; return; }
            long now=SystemClock.uptimeMillis();
            boolean advance=advancing(state);
            if(previousMode!=state.mode) { if(previousMode>=0) phase=0; last=0; previousMode=state.mode; }
            if(advance) advance(state,last==0?0:now-last);
            last=advance?now:0;
            try {
                renderer.draw(width,height,yaw,pitch,state,phase);
                if(advance && scheduled.compareAndSet(false,true))
                    handler.postDelayed(this::draw,Math.max(1,33-(SystemClock.uptimeMillis()-now)));
            } catch(Exception e) { failure(e); }
        }
        void failure(Exception e) {
            failed=true;
            Log.w("Quadstellar3D","3D rendering unavailable",e);
            post(()->{
                if(session!=this || flat!=null) return;
                flat=new FlatCase(getContext(),Chassis.this); flat.update(scene);
                removeView(texture); addView(flat,-1,-1);
                setContentDescription(L.s("Front preview", "Aperçu de face"));
                Toast.makeText(getContext(),L.s("3D view unavailable. Showing the front view.",
                        "Vue 3D indisponible. Aperçu de face activé."),Toast.LENGTH_SHORT).show();
            });
        }
        void stop(){
            handler.post(()->{
                if(renderer!=null) renderer.close();
                target.release(); thread.quit();
            });
        }
    }
}
