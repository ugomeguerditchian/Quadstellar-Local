package fr.quadstellar.local;

/** Contrôle du maillage, du cadrage et de la sélection tactile sans GPU ni radio. */
public final class OrbitCameraTest {
    private static void check(boolean ok,String message) {
        if(!ok) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        float[] mesh=CaseMesh.MODEL;
        int n=CaseMesh.STRIDE;
        check(mesh.length%(3*n)==0,"Triangles incomplets");
        for(float element:mesh) check(Float.isFinite(element),"Coordonnée non finie");
        float[] a=new float[13];
        int frames=0, touches=0;
        for(int[] size:new int[][]{{320,258},{720,1490},{1180,556},{192,192}}) {
            int w=size[0],h=size[1];
            for(int yaw=-180;yaw<180;yaw+=15) for(int pitch=-14;pitch<=54;pitch+=17) {
                OrbitCamera.frame(mesh,yaw,pitch,w,h,a);
                for(int j=0;j<mesh.length;j+=n) {
                    float[] p=OrbitCamera.screen(a,mesh[j],mesh[j+1],mesh[j+2],w,h);
                    check(p[0]>=0 && p[0]<=w && p[1]>=0 && p[1]<=h,"Géométrie hors vue");
                }
                frames++;
            }
            for(int yaw:new int[]{-32,0,32}) {
                OrbitCamera.frame(mesh,yaw,13,w,h,a);
                int zone=0;
                for(int[] led:new int[][]{{0,40,106},{40,0,106},{0,-40,106},{-40,0,106},{9,9,110},{0,0,113}}) {
                    float[] p=OrbitCamera.screen(a,led[0],led[1],led[2],w,h);
                    int hit=OrbitCamera.pick(yaw,13,w,h,p[0],p[1]);
                    check(hit==zone,"Zone "+zone+" au cap "+yaw+" lue "+hit);
                    zone++; touches++;
                }
                check(OrbitCamera.pick(yaw,13,w,h,0,10)==-1,"Hors cible");
                check(OrbitCamera.pick(180,13,w,h,10,10)==-1,"Vue arrière");
            }
        }
        System.out.println("OrbitCamera OK ("+(mesh.length/(3*n))+" triangles / "+frames+" views / "+touches+" LED picks)");
    }
}
