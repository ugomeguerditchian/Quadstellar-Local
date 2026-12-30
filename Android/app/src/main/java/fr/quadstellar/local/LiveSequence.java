package fr.quadstellar.local;

/** Un direct ne transmet que des commandes existantes d’éclairage fixe.
 * Les identifiants 100–105 restent dans le téléphone.
 */
final class LiveSequence {
    static final int INTERVAL_MS=250;
    private final LightProfiles.Scene scene;
    private final double initial, periodMs;
    private final long start;
    volatile double displayedPhase;
    // Accès uniquement sur le fil de l'interface.
    private long next;
    private boolean pending;

    LiveSequence(LightProfiles.Scene src, double phase, long now) {
        if(!src.on || src.zones || !LiveEffects.valid(src.mode)) throw new IllegalArgumentException();
        scene=src.copy();
        initial=displayedPhase=phase;
        start=next=now;
        periodMs=1000*LiveEffects.periodSeconds(scene.mode,scene.speed);
    }

    boolean reserve(long now, boolean reading) {
        if(pending || reading || now<next) return false;
        pending=true;
        return true;
    }

    void complete(long now, double phase) {
        displayedPhase=phase;
        pending=false;
        next=now+INTERVAL_MS;
    }

    double phaseAt(long now) {
        double p=initial+Math.max(0,now-start)/periodMs;
        return p-Math.floor(p);
    }

    static int[] colors(LightProfiles.Scene s,double phase) {
        int[] colors=new int[6];
        for(int i=0;i<6;i++) colors[i]=LiveEffects.color(s.mode,s.rgb,i,phase);
        return colors;
    }

    byte[] power() {
        int c=LiveEffects.color(scene.mode,scene.rgb,0,initial);
        return QuadProtocol.lightPower(true,0,c,scene.brightness,50);
    }

    byte[] frame(double phase) {
        return QuadProtocol.zones(true,0,colors(scene,phase),scene.brightness,50);
    }
}
