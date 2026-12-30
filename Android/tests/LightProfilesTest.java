package fr.quadstellar.local;

/** Stockage local des profils, testé hors Android. */
public final class LightProfilesTest {
    private static int count;
    private static void check(boolean value) {
        count++;
        if(!value) throw new AssertionError("Vérification profil "+count);
    }
    public static void main(String[] args) {
        for(int mode:new int[]{0,1,6,4,9,5,10,18,19,3,16,21,22,20}) {
            for(boolean zones:new boolean[]{false,true}) {
                LightProfiles.Scene s=new LightProfiles.Scene();
                s.mode=mode; s.zones=zones; s.brightness=7; s.speed=99;
                s.colors[0]=0xffdeadbe; s.colors[5]=0xff886bdf;
                LightProfiles.Scene restored=LightProfiles.Scene.decode(s.encode());
                boolean valid=zones?(mode!=3 && mode!=16 && mode!=20 && mode!=21 && mode!=22):mode!=19;
                check((restored!=null)==valid);
                if(restored!=null) {
                    check(restored.encode().equals(s.encode()));
                    restored.colors[0]=0;
                    check(s.colors[0]==0xffdeadbe);
                    byte[] message=zones?QuadProtocol.zones(true,mode,s.colors,s.brightness,s.speed):
                            QuadProtocol.light(true,mode,s.rgb,s.brightness,s.speed);
                    check(message.length==(zones?65:15));
                }
            }
        }
        check(LightProfiles.Scene.decode(null)==null);
        check(LightProfiles.Scene.decode("1,2")==null);
        check(LightProfiles.Scene.decode("1,0,0,1,101,0,0,0,0,0,0,0")==null);
        check(LightProfiles.Scene.decode("1,0,0,1,80,-1,0,0,0,0,0,0")==null);
        check(LightProfiles.Scene.decode("1,0,0,x,80,50,0,0,0,0,0,0")==null);
        System.out.println("LightProfiles OK ("+count+" checks)");
    }
}
