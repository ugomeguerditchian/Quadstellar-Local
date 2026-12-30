package fr.quadstellar.local;

/** Invariants du rendu. Aucun appareil ni accès au réseau. */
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
        check(PreviewLight.periodSeconds(s) == 0, "Fixe");
        check(PreviewLight.color(s, 1, 0, 0) == 0xff123456, "RVB global opaque");
        s.zones = true;
        for (int i = 0; i < 6; i++) {
            check(PreviewLight.color(s, i, 1, .2) == s.colors[i], "Couleur de la zone " + i);
        }
        s.zones = false;
        s.brightness = 50;
        check(PreviewLight.color(s, 4, .5f, 0) == 0xff091a2b, "Demi-intensité");
        s.brightness = 100;
        s.rgb = 0xffffffff;
        for (int mode : new int[]{1,3,4,5,6,9,10,16,18,19,21,22}) {
            s.mode = mode;
            s.speed = 0;
            double slow = PreviewLight.periodSeconds(s);
            s.speed = 100;
            double fast = PreviewLight.periodSeconds(s);
            check(slow > fast && fast >= 1, "Plage de vitesse " + mode);
            String saved = s.encode();
            int a = PreviewLight.color(s, 0, 0, 0);
            int b = PreviewLight.color(s, 0, 0, .5);
            check(a != b, "Animation " + mode);
            check(a == PreviewLight.color(s, 0, 0, 1), "Bouclage " + mode);
            check(b == PreviewLight.color(s, 0, 0, -.5), "Phase négative " + mode);
            check(a == PreviewLight.color(s, 0, 0, -Double.MIN_VALUE), "Arrondi de phase " + mode);
            check(s.encode().equals(saved), "Le rendu doit laisser la scène intacte");
            s.on = false;
            check(PreviewLight.periodSeconds(s) == 0 && PreviewLight.color(s, 0, 0, 0) == OFF,
                    "Extinction " + mode);
            s.on = true;
        }
        s.mode = 4;
        check(PreviewLight.color(s, 0, 0, 0) != PreviewLight.color(s, 1, 0, 0), "Alternance");
        check(PreviewLight.color(s, 0, 0, 0) == PreviewLight.color(s, 1, 0, .5), "Déphasage");
        s.mode = 5;
        check(PreviewLight.color(s, 0, 0, 0) == PreviewLight.color(s, 1, 0, .25), "Rotation");
        s.mode = 22;
        s.speed=50;
        check(Math.abs(PreviewLight.periodSeconds(s)-3.07)<.001, "Durée observée à mi-course");
        for (int zone=0;zone<6;zone++) {
            for(int t=0;t<100;t++) {
                check(PreviewLight.color(s,zone,0,t*.01)==PreviewLight.color(s,zone,1,t*.01),"Branche uniforme");
            }
        }
        check(PreviewLight.color(s,0,0,0)==0xffff231b, "Rouge en haut");
        check(PreviewLight.color(s,1,1,0)==0xff7331ff, "Violet à droite");
        check(PreviewLight.color(s,2,1,428./3070)==0xff102e22, "Creux sur la bande inférieure");
        check(PreviewLight.color(s,4,0,2490./3070)==0xffff1608, "Losange rouge vers 2,5 s");
        check(PreviewLight.color(s,5,0,2050./3070)==0xffff3420, "Centre rouge vers 2,05 s");
        s.mode = 20;
        check(PreviewLight.periodSeconds(s) == 0 && PreviewLight.color(s, 0, 0, 0) == OFF,
                "Pas de simulation de la carte mère");
        System.out.println("PreviewLight OK (" + checks + " checks)");
    }
}
