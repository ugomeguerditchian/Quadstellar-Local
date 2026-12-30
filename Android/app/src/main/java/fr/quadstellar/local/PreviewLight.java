package fr.quadstellar.local;

/**
 * Aperçu local. Le flux reprend les six courbes observées sur un boîtier réel.
 * Les courbes et les durées sont indicatives, le contrôleur exécute ses propres animations.
 * Aucun état partagé entre images, aucune allocation par échantillon.
 */
final class PreviewLight {
    private PreviewLight() {}
    private static final int OFF = 0xff000000;
    private static final int[] SEVEN = {
        0xffff4249, 0xffff822b, 0xffffde43, 0xff33ee7b, 0xff29e0ff, 0xff436bff, 0xffc054ff
    };

    /** Durée d'un cycle entier. Les éclats restent doux, même au réglage maximal. */
    static double periodSeconds(LightProfiles.Scene scene) {
        if (scene == null || !scene.on || scene.brightness <= 0) return 0;
        if (LiveEffects.valid(scene.mode)) return LiveEffects.periodSeconds(scene.mode,scene.speed);
        double fastest;
        switch (scene.mode) {
            case 1: case 4: case 5: fastest = 1.7; break;
            case 6: case 9: case 10: fastest = 1.1; break;
            case 3: fastest = 4.2; break;
            case 22: return ColorFlow.period(scene.speed);
            case 16: fastest = 2.8; break;
            case 18: case 19: case 21: fastest = 2.0; break;
            default: return 0;
        }
        return fastest * Math.pow(5.0, 1.0 - clamp(scene.speed * .01));
    }

    /**
     * Couleur ARGB opaque. Les zones 0 à 3 suivent les branches dans le sens horaire
     * à partir du haut, puis viennent le contour et le motif central. La position progresse
     * du centre (0) vers l'extrémité (1). Une unité de phase vaut un cycle.
     */
    static int color(LightProfiles.Scene scene, int zone, float position, double phase) {
        if (scene == null || !scene.on || scene.mode == 20 || scene.brightness <= 0
                || zone < 0 || zone >= 6) return OFF;
        int rgb = scene.zones ? scene.colors[zone] : scene.rgb;
        double intensity = clamp(scene.brightness * .01);
        double t = fraction(phase);
        double pos = clamp(position);
        double angle = zone < 4 ? .25 * zone : (zone == 4 ? 0 : .5);
        switch (scene.mode) {
            case 1: case 4: case 5:
            case 6: case 9: case 10: {
                boolean alternate = scene.mode == 4 || scene.mode == 9;
                boolean rotate = scene.mode == 5 || scene.mode == 10;
                double delay = alternate ? .5 * (zone & 1) : rotate ? angle : 0;
                double pulse = wave(t - delay);
                intensity *= scene.mode >= 6
                        ? .36 + .64 * pulse * pulse * pulse * pulse
                        : .14 + .86 * pulse;
                break;
            }
            case 3: {
                // Sept teintes bien distinctes, reliées par un court fondu.
                double step = t * SEVEN.length;
                int i = (int) step;
                double f = clamp((step - i - .56) / .44);
                rgb = mix(SEVEN[i], SEVEN[(i + 1) % SEVEN.length], f * f * (3 - 2 * f));
                break;
            }
            case 16:
                rgb = spectrum(t + .44);
                break;
            case 18: case 19: case 21: {
                // Une aiguille avance entre les branches. La variante 2 en a deux.
                double hand = scene.mode == 19 ? 2 * angle + t : angle - t;
                double pulse = wave(hand + pos * .09);
                intensity *= zone < 4 ? .20 + .80 * pulse * pulse * pulse : .60 + .40 * wave(t);
                if (scene.mode == 21) rgb = spectrum(.44 + angle + t + .12 * pos);
                break;
            }
            case 22:
                rgb = ColorFlow.sample(zone, t);
                break;
            default:
                if (LiveEffects.valid(scene.mode)) rgb=LiveEffects.color(scene.mode,scene.rgb,zone,t);
                break;
        }
        return mix(OFF, rgb, intensity);
    }

    private static double clamp(double n) { return Math.min(1, Math.max(0, n)); }
    private static double fraction(double n) {
        double result = n - Math.floor(n);
        return result < 1 ? result : 0;
    }
    private static double wave(double n) { return .5 + .5 * Math.cos(2 * Math.PI * n); }

    private static int mix(int a, int b, double amount) {
        int r = (a >> 16) & 255, g = (a >> 8) & 255, bl = a & 255;
        r += (int) Math.round((((b >> 16) & 255) - r) * amount);
        g += (int) Math.round((((b >> 8) & 255) - g) * amount);
        bl += (int) Math.round(((b & 255) - bl) * amount);
        return OFF | (r << 16) | (g << 8) | bl;
    }

    private static int spectrum(double hue) {
        double h = 6 * fraction(hue);
        int hi = 255, lo = 30;
        int up = lo + (int) Math.round((hi - lo) * (h - Math.floor(h)));
        int down = hi + lo - up;
        switch ((int) h) {
            case 0: return OFF | (hi << 16) | (up << 8) | lo;
            case 1: return OFF | (down << 16) | (hi << 8) | lo;
            case 2: return OFF | (lo << 16) | (hi << 8) | up;
            case 3: return OFF | (lo << 16) | (down << 8) | hi;
            case 4: return OFF | (up << 16) | (lo << 8) | hi;
            default: return OFF | (hi << 16) | (lo << 8) | down;
        }
    }
}
