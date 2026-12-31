package fr.quadstellar.local;

/** Local profile storage on the JVM. */
public final class LightProfilesTest {
    private static int count;
    private static void check(boolean value) {
        count++;
        if(!value) throw new AssertionError("Profile check "+count);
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
        // The labels follow the current language, while existing profiles keep their mode IDs.
        LightProfiles.Scene saved=new LightProfiles.Scene();
        saved.mode=22;
        L.setLanguage("fr");
        check("Flux multicolore".equals(LightProfiles.Scene.effectName(saved.mode,false)));
        check("Horloge 2".equals(LightProfiles.Scene.effectName(19,true)));
        String encoded=saved.encode();
        L.setLanguage("en");
        LightProfiles.Scene opened=LightProfiles.Scene.decode(encoded);
        check(opened!=null && opened.encode().equals(encoded));
        check("Multicolor flow".equals(LightProfiles.Scene.effectName(opened.mode,false)));
        check("Clock 2".equals(LightProfiles.Scene.effectName(19,true)));
        check(LightProfiles.Scene.effectName(19,false)==null);
        check(LightProfiles.Scene.effectName(22,true)==null);
        L.setLanguage("system");
        check(LightProfiles.Scene.decode(null)==null);
        check(LightProfiles.Scene.decode("1,2")==null);
        check(LightProfiles.Scene.decode("1,0,0,1,101,0,0,0,0,0,0,0")==null);
        check(LightProfiles.Scene.decode("1,0,0,1,80,-1,0,0,0,0,0,0")==null);
        check(LightProfiles.Scene.decode("1,0,0,x,80,50,0,0,0,0,0,0")==null);
        System.out.println("LightProfiles OK ("+count+" checks)");
    }
}
