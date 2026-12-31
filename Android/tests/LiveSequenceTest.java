package fr.quadstellar.local;

public final class LiveSequenceTest {
    private static int n;
    private static void check(boolean test) {
        if(!test) throw new AssertionError("Live sequence "+n);
        n++;
    }
    public static void main(String[] args) {
        for(int mode=100;mode<=111;mode++) {
            LightProfiles.Scene scene=new LightProfiles.Scene();
            scene.mode=mode; scene.brightness=71; scene.speed=81;
            String value=scene.encode();
            check(value.equals(LightProfiles.Scene.decode(value).encode()));
            scene.zones=true;
            check(LightProfiles.Scene.decode(scene.encode())==null);
            scene.zones=false;
            LiveSequence seq=new LiveSequence(scene,.123,300);
            check(seq.power()[3]==0 && seq.power()[6]==1);
            check(!seq.reserve(300,true));
            check(seq.reserve(300,false));
            check(!seq.reserve(700,false));
            seq.complete(700,.4);
            check(!seq.reserve(949,false));
            check(seq.reserve(950,false));
            check(seq.displayedPhase==.4);
            check(Math.abs(seq.phaseAt(300)-.123)<1e-10);
            int tint=scene.rgb;
            scene.rgb=0xffffffff;
            for(long t=0;t<=100000;t+=250) {
                double phase=seq.phaseAt(t);
                check(phase>=0 && phase<1);
                byte[] f=seq.frame(phase);
                check(f.length==65 && f[0]==65 && f[1]==1 && f[2]==1 && f[3]==0 && f[4]==6);
                for(int i=0;i<6;i++) {
                    int offset=5+10*i;
                    int rgb=LiveEffects.color(mode,tint,i,phase);
                    check(f[offset]==i && f[offset+1]==46 && f[offset+2]==1 && f[offset+7]==71);
                    for(int j=0;j<3;j++)
                        check((f[offset+4+j]&255)==((rgb>>(16-j*8))&255)*71/100);
                }
            }
        }
        check(LightProfiles.Scene.decode("1,0,112,0,70,50,0,0,0,0,0,0")==null);
        System.out.println("LiveSequence OK ("+n+" checks)");
    }
}
