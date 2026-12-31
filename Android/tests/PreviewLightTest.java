package fr.quadstellar.local;

/** Preview invariants. No hardware or network access required. */
public final class PreviewLightTest {
    private static int checks;
    private static final int OFF = 0xff000000;
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        LightProfiles.Scene s = new LightProfiles.Scene();
        s.brightness = 100;
        s.rgb = 0x00123456;
        check(PreviewLight.periodSeconds(s) == 0, "Solid");
        check(PreviewLight.color(s, 1, 0, 0) == 0xff123456, "Opaque global RGB");
        s.zones = true;
        for (int i = 0; i < 6; i++) {
            check(PreviewLight.color(s, i, 1, .2) == s.colors[i], "Zone color " + i);
        }
        s.zones = false;
        s.brightness = 50;
        check(PreviewLight.color(s, 4, .5f, 0) == 0xff091a2b, "Half brightness");
        s.brightness = 100;
        s.rgb = 0xffffffff;
        for (int mode : new int[]{1,3,4,5,6,9,10,16,18,19,21,22}) {
            s.mode = mode;
            s.speed = 0;
            double slow = PreviewLight.periodSeconds(s);
            s.speed = 100;
            double fast = PreviewLight.periodSeconds(s);
            check(slow > fast && fast >= 1, "Speed range " + mode);
            String saved = s.encode();
            int a = PreviewLight.color(s, 0, 0, 0);
            int b = PreviewLight.color(s, 0, 0, .5);
            check(a != b, "Animation " + mode);
            check(a == PreviewLight.color(s, 0, 0, 1), "Loop " + mode);
            check(b == PreviewLight.color(s, 0, 0, -.5), "Negative phase " + mode);
            check(a == PreviewLight.color(s, 0, 0, -Double.MIN_VALUE), "Phase rounding " + mode);
            check(s.encode().equals(saved), "Rendering must leave the scene unchanged");
            s.on = false;
            check(PreviewLight.periodSeconds(s) == 0 && PreviewLight.color(s, 0, 0, 0) == OFF,
                    "Power off " + mode);
            s.on = true;
        }
        s.mode = 4;
        check(PreviewLight.color(s, 0, 0, 0) != PreviewLight.color(s, 1, 0, 0), "Alternation");
        check(PreviewLight.color(s, 0, 0, 0) == PreviewLight.color(s, 1, 0, .5), "Phase offset");
        s.mode = 5;
        check(PreviewLight.color(s, 0, 0, 0) == PreviewLight.color(s, 1, 0, .25), "Rotation");
        s.mode = 22;
        s.speed=50;
        check(Math.abs(PreviewLight.periodSeconds(s)-3.07)<.001, "Measured period at half speed");
        for (int zone=0;zone<6;zone++) {
            for(int t=0;t<100;t++) {
                check(PreviewLight.color(s,zone,0,t*.01)==PreviewLight.color(s,zone,1,t*.01),"Solid arm");
            }
        }
        check(PreviewLight.color(s,0,0,0)==0xffff231b, "Red at the top");
        check(PreviewLight.color(s,1,1,0)==0xff7331ff, "Violet on the right");
        check(PreviewLight.color(s,2,1,428./3070)==0xff102e22, "Dip on the lower strip");
        check(PreviewLight.color(s,4,0,2490./3070)==0xffff1608, "Red diamond at about 2.5 s");
        check(PreviewLight.color(s,5,0,2050./3070)==0xffff3420, "Red center at about 2.05 s");
        s.mode = 20;
        check(PreviewLight.periodSeconds(s) == 0 && PreviewLight.color(s, 0, 0, 0) == OFF,
                "No motherboard simulation");
        System.out.println("PreviewLight OK (" + checks + " checks)");
    }
}
