package fr.quadstellar.local;

/** Base de la caméra en perspective et cadrage d'après le volume projeté. */
final class OrbitCamera {
    static final float DEFAULT_YAW=-32f, DEFAULT_PITCH=13f;
    /** Projection cohérente avec case.vert, en pixels depuis le haut gauche. */
    static float[] screen(float[] a,float x,float y,float z,int w,int h) {
        float f=1f/(1-(a[6]*x+a[7]*y+a[8]*z)/735f);
        float px=(x*a[0]+y*a[1]+z*a[2])*f;
        float py=(x*a[3]+y*a[4]+z*a[5])*f;
        return new float[]{w*.5f*(1+(px-a[9])*a[11]),h*.5f*(1-(py-a[10])*a[12])};
    }

    /** Refuse les faces cachées. Le menu reste disponible pour la sélection précise. */
    static int pick(float yaw,float pitch,int w,int h,float x,float y) {
        if(w<=0 || h<=0 || Math.abs(yaw)>62 || pitch>46) return -1;
        float[] a=new float[13];
        frame(CaseMesh.MODEL,yaw,pitch,w,h,a);
        float[] center=screen(a,0,0,113,w,h);
        float dx=x-center[0],dy=y-center[1];
        float radius=w*.5f*a[11];
        float dist=(float)Math.hypot(dx,dy)/radius;
        if(dist<8.5f) return 5;
        if(dist<17) return 4;
        float best=13*radius;
        int found=-1;
        for(int i=0;i<4;i++) {
            int nx=(i==1?1:i==3?-1:0),ny=(i==0?1:i==2?-1:0);
            float[] start=screen(a,20*nx,20*ny,110,w,h);
            float[] end=screen(a,56*nx,56*ny,102,w,h);
            float vx=end[0]-start[0],vy=end[1]-start[1];
            float t=((x-start[0])*vx+(y-start[1])*vy)/Math.max(1,vx*vx+vy*vy);
            t=Math.max(0,Math.min(1,t));
            float d=(float)Math.hypot(x-start[0]-t*vx,y-start[1]-t*vy);
            if(d<best){best=d;found=i;}
        }
        return found;
    }

    static void frame(float[] v,float yaw,float pitch,int w,int h,float[] a) {
        double j=Math.toRadians(yaw), k=Math.toRadians(pitch);
        float s=(float)Math.sin(j),c=(float)Math.cos(j),t=(float)Math.sin(k),u=(float)Math.cos(k);
        a[0]=c; a[1]=0; a[2]=-s;
        a[3]=-s*t; a[4]=u; a[5]=-c*t;
        a[6]=s*u; a[7]=t; a[8]=c*u;
        float xmin=999,xmax=-999,ymin=999,ymax=-999;
        for(int i=0;i<v.length;i+=CaseMesh.STRIDE){
            float x=v[i],y=v[i+1],z=v[i+2];
            float f=1f/(1-(a[6]*x+a[7]*y+a[8]*z)/735f);
            float px=(x*c-z*s)*f,py=(x*a[3]+y*u+z*a[5])*f;
            xmin=Math.min(xmin,px); xmax=Math.max(xmax,px);
            ymin=Math.min(ymin,py); ymax=Math.max(ymax,py);
        }
        a[9]=(xmax+xmin)*.5f; a[10]=(ymax+ymin)*.5f-1.6f;
        float fit=1.84f*Math.min(w/(xmax-xmin),h/(ymax-ymin));
        a[11]=fit/w; a[12]=fit/h;
    }
}
