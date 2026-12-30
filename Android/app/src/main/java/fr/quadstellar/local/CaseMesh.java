package fr.quadstellar.local;

import java.util.Arrays;

/**
 * Maillage du Quadstellar de première génération. X vers la droite, Y vers le haut,
 * Z vers la façade. Les volets ont leur propre pente et un biseau périphérique.
 * Les coordonnées UV des panneaux suivent les arêtes, y compris sur les pans obliques.
 */
final class CaseMesh {
    static final int STRIDE=9;
    static final int FRAME=0, GLASS=1, EDGE=2, VENT=3, RUBBER=4, ALLOY=5,
            CHROME=6, MESH=7, WINDOW=8, BADGE=9, STRIP=10, HUB=14, EMBLEM=15, SLOT=16;
    static final float[] SHELL={2,19, 2,55, 7,68, 61,99, 64,99, 84,84,
            99,64, 99,61, 68,7, 55,2, 19,2};
    static final float[] DOOR={9,39, 9,63, 10.5f,66, 60,94.5f, 63,94.5f,
            81,81, 94.5f,63, 94.5f,60, 66,10.5f, 63,9, 39,9, 36,10, 10,36};
    static final float[] MODEL=build();
    private float[] data=new float[32768];
    private int used;
    private static final class V {
        float x,y,z;
        V(float x,float y,float z){this.x=x;this.y=y;this.z=z;}
        V plus(float a,float b,float c){return new V(x+a,y+b,z+c);}
        V mix(V b,float t){return plus((b.x-x)*t,(b.y-y)*t,(b.z-z)*t);}
    }
    static float[] build() {
        CaseMesh m=new CaseMesh();
        for(int x:new int[]{-1,1}) for(int y:new int[]{-1,1}) m.chamber(x,y);
        m.spine();
        m.rear();
        return Arrays.copyOf(m.data,m.used);
    }
    private void vertex(V v,V n,float u,float w,int material) {
        if(used+STRIDE>data.length) data=Arrays.copyOf(data,data.length*2);
        data[used++]=v.x; data[used++]=v.y; data[used++]=v.z;
        data[used++]=n.x; data[used++]=n.y; data[used++]=n.z;
        data[used++]=u; data[used++]=w; data[used++]=material;
    }
    private V normal(V a,V b,V c) {
        float x=b.x-a.x,y=b.y-a.y,z=b.z-a.z,u=c.x-a.x,v=c.y-a.y,w=c.z-a.z;
        float i=y*w-z*v,j=z*u-x*w,k=x*v-y*u;
        float len=(float)Math.sqrt(i*i+j*j+k*k);
        return new V(i/len,j/len,k/len);
    }
    private void quad(V a,V b,V c,V d,int mat) {
        V n=normal(a,b,c);
        vertex(a,n,0,0,mat); vertex(b,n,1,0,mat); vertex(c,n,1,1,mat);
        vertex(a,n,0,0,mat); vertex(c,n,1,1,mat); vertex(d,n,0,1,mat);
    }
    private void fan(V[] ring,int mat) {
        for(int i=1;i<ring.length-1;i++) {
            V a=ring[0], b=ring[i], c=ring[i+1], n=normal(a,b,c);
            vertex(a,n,0,0,mat);vertex(b,n,1,0,mat);vertex(c,n,1,1,mat);
        }
    }
    private void link(V[] a,V[] b,int mat) {
        for(int i=0;i<a.length;i++) {
            int j=(i+1)%a.length;
            quad(a[i],a[j],b[j],b[i],mat);
        }
    }
    static float front(float x,float y){return 115-.235f*(Math.abs(x)+Math.abs(y));}
    private V[] ring(int sx,int sy,float[] contour,float scale,float z,boolean slope) {
        V[] result=new V[contour.length/2];
        for(int i=0;i<result.length;i++) {
            float x=sx*(50+(contour[i*2]-50)*scale),y=sy*(50+(contour[i*2+1]-50)*scale);
            result[i]=new V(x,y,z+(slope?front(x,y):0));
        }
        return result;
    }
    private void box(float x,float y,float z,float w,float h,float depth,int mat) {
        float r=w*.5f,t=h*.5f;
        V[] a={new V(x-r,y-t,z-depth*.5f),new V(x+r,y-t,z-depth*.5f),
               new V(x+r,y+t,z-depth*.5f),new V(x-r,y+t,z-depth*.5f)};
        V[] b=new V[4];
        for(int i=0;i<4;i++) b[i]=a[i].plus(0,0,depth);
        fan(a,mat); fan(b,mat); link(a,b,mat);
    }
    private void chamber(int sx,int sy) {
        V[] tail=ring(sx,sy,SHELL,.96f,-105,false);
        V[] end=ring(sx,sy,SHELL,.99f,-102,false);
        V[] rear=ring(sx,sy,SHELL,.988f,-98,false);
        V[] side=ring(sx,sy,SHELL,.995f,-97,false);
        V[] shoulder=ring(sx,sy,SHELL,.995f,67,false);
        V[] seam=ring(sx,sy,SHELL,.978f,68,false);
        V[] lip=ring(sx,sy,SHELL,1f,70,false);
        V[] incline=ring(sx,sy,SHELL,1f,-1.2f,true);
        V[] trim=ring(sx,sy,SHELL,.975f,0,true);
        V[] well=ring(sx,sy,SHELL,.93f,-.5f,true);
        fan(tail,FRAME);
        link(tail,end,ALLOY); link(end,rear,RUBBER); link(rear,side,EDGE);
        for(int i=0;i<side.length;i++) {
            int j=(i+1)%side.length;
            int panel=ALLOY;
            if(i==2 && sy>0 || i==7 && sx*sy>0) panel=WINDOW;
            if(i==3 || i==6) panel=EDGE;
            if(i==0 || i==9 || i==10) panel=RUBBER;
            if(i==5 && sy<0) panel=VENT;
            quad(side[i],side[j],shoulder[j],shoulder[i],panel);
        }
        link(shoulder,seam,RUBBER); link(seam,lip,FRAME);
        link(lip,incline,FRAME); link(incline,trim,EDGE);
        link(trim,well,FRAME); fan(well,RUBBER);
        V[] channel=ring(sx,sy,DOOR,1.055f,.1f,true);
        V[] lidSide=ring(sx,sy,DOOR,1f,2.4f,true);
        V[] bevel=ring(sx,sy,DOOR,.987f,3.3f,true);
        V[] pane=ring(sx,sy,DOOR,.968f,3.6f,true);
        link(channel,lidSide,RUBBER);
        link(lidSide,bevel,EDGE); link(bevel,pane,CHROME); fan(pane,GLASS);
        if(sy<0) {
            for(int z:new int[]{-83,43}) {
                box(sx*61,-100,z,13,5,21,ALLOY);
                box(sx*61,-103,z,14,2,22,RUBBER);
            }
        }
        V[] grill=ring(sx,sy,SHELL,.89f,-105.4f,false);
        fan(grill,MESH);
        for(int pos:new int[]{1,3,7,9}) {
            V v=grill[pos];
            box(v.x,v.y,-106,2,2,2,CHROME);
        }
    }
    private V radial(int dir,float r,float w,float z) {
        switch(dir) {
            case 0: return new V(w,r,z);
            case 1: return new V(r,-w,z);
            case 2: return new V(-w,-r,z);
            default:return new V(-r,w,z);
        }
    }
    private void stripe(int dir,float start,float z1,float end,float z2,float half,int m) {
        quad(radial(dir,start,-half,z1),radial(dir,end,-half,z2),
             radial(dir,end,half,z2),radial(dir,start,half,z1),m);
    }
    private V[] diamond(float radius,float z) {
        return new V[]{new V(0,radius,z),new V(radius,0,z),new V(0,-radius,z),new V(-radius,0,z)};
    }
    private void spine() {
        box(0,0,-1,111,5,200,RUBBER);
        box(0,0,-1,5,111,200,RUBBER);
        V[] inner=diamond(21,109.8f);
        link(diamond(22,87),inner,FRAME); fan(inner,RUBBER);
        for(int i=0;i<4;i++) {
            int j=(i+1)%4;
            V a=inner[i], b=inner[j];
            // Les diodes du contour constituent la cinquième zone.
            V c=diamond(15,110.1f)[j], d=diamond(15,110.1f)[i];
            for(int k=0;k<6;k++) {
                float u=(k+.07f)/6f,v=(k+.93f)/6f;
                quad(a.mix(b,u),a.mix(b,v),d.mix(c,v),d.mix(c,u),HUB);
            }
            stripe(i,19,110,56,101.4f,2.7f,EDGE);
            stripe(i,56,101.4f,56,78,2.65f,EDGE);
            stripe(i,19.5f,110.5f,56.5f,101.9f,1.65f,STRIP+i);
            stripe(i,56.5f,101.9f,56.5f,78,1.65f,STRIP+i);
        }
        V[] button=diamond(14.3f,113.3f);
        link(diamond(15,110.2f),button,CHROME); fan(button,BADGE);
        // Monogramme géométrique lumineux, centré sur le bouton.
        float[] mark={-4.9f,2.9f, -3.1f,4.7f, 3.1f,4.7f, 4.9f,2.9f, 4.9f,-2.4f,
                1.4f,-5.7f, .1f,-4.1f, -2.3f,-4.1f, -4.9f,-1.6f, -4.9f,2.9f};
        for(int i=2;i<mark.length;i+=2) {
            float x=mark[i-2],y=mark[i-1],u=mark[i],v=mark[i+1];
            quad(new V(x,y,113.45f),new V(u,v,113.45f),new V(u*.6f,v*.6f,113.45f),
                    new V(x*.6f,y*.6f,113.45f),EMBLEM);
        }
        quad(new V(-.8f,4.4f,113.5f),new V(.8f,4.4f,113.5f),new V(.8f,-4.4f,113.5f),new V(-.8f,-4.4f,113.5f),EMBLEM);
        // Connecteurs en retrait sur le flanc.
        for(int i:new int[]{-1,1}) {
            box(i*56.1f,0,22,1.6f,5.6f,88,FRAME);
            for(int z:new int[]{49,34}) box(i*57.1f,0,z,1,2.4f,9,SLOT);
            for(int z:new int[]{11,2,-7}) box(i*57,0,z,1,2.1f,2.1f,CHROME);
        }
    }
    private V point(float r,double a,float z) {
        return new V(46+(float)Math.cos(a)*r, -46+(float)Math.sin(a)*r,z);
    }
    private void rear() {
        // Vue indicative des grilles d’extraction, sans éclairage supplémentaire.
        for(int i=0;i<64;i++) {
            double a=i*Math.PI/32, b=(i+1)*Math.PI/32;
            quad(point(27,a,-106),point(27,b,-106),point(24,b,-106),point(24,a,-106),FRAME);
            quad(point(24,a,-106),point(24,b,-106),point(21.3f,b,-106),point(21.3f,a,-106),EDGE);
            quad(point(7,a,-106.5f),point(7,b,-106.5f),point(0,b,-106.5f),point(0,a,-106.5f),EDGE);
        }
        for(int i=0;i<9;i++) {
            double a=i*2*Math.PI/9;
            quad(point(5,a,-106),point(6,a+.43,-106),point(21,a+.7,-106),point(19,a+.28,-106),ALLOY);
        }
        for(int i=0;i<5;i++) box(-45,32+i*6,-106,42.5f,4.2f,2,ALLOY);
        for(int i=0;i<5;i++) box(45,32+i*6,-106,42.5f,4.2f,2,ALLOY);
        box(-48,-46,-106,32,14,2,RUBBER);
        box(-49,-46,-107,14,8,2,EDGE);
        box(-49,-46,-108,12,6,2,RUBBER);
    }
}
