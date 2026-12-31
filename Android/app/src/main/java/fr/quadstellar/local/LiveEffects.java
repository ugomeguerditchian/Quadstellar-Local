package fr.quadstellar.local;

/**
 * The phone samples a Studio scene at the same phase for the preview and Wi-Fi commands.
 * Each zone receives a uniform color before the global brightness adjustment.
 */
final class LiveEffects {
    private LiveEffects() {}

    private static final int FIRST = 100;
    private static final int BLACK = 0xff000000;
    private static final String[] NAMES_EN = {
        "Aurora", "Magma", "Comet", "Synthwave", "Tide", "Supernova",
        "Prism", "Solstice", "Duel", "Nebula", "Reactor", "Perseids"
    };
    private static final String[] NAMES_FR = {
        "Boréale", "Magma", "Comète", "Synthwave", "Marée", "Supernova",
        "Prisme", "Solstice", "Duel", "Nébuleuse", "Réacteur", "Perséides"
    };
    private static final String[] DESCRIPTIONS_EN = {
        "Mint and turquoise ripple over a blue and violet sky.",
        "Red embers pulse under an orange glow.",
        "Your color sweeps around the four arms, leaving a trail.",
        "Pink and blue cross against a violet backdrop.",
        "A midnight blue wave rises across the front and breaks into foam.",
        "Your color bursts from the center and spreads to the four arms.",
        "All six zones spin a rainbow around the front of the case.",
        "The sun rises in a plum sky and sets in gold.",
        "Two comets of ice and fire meet in a flash of white.",
        "Clouds of indigo and pink swirl around the center.",
        "Your color flows along the arms and makes the center pulse.",
        "Blue and gold shooting stars streak through the night."
    };
    private static final String[] DESCRIPTIONS_FR = {
        "Un voile de menthe et de turquoise ondule du bleu au violet.",
        "Des braises rouges respirent sous des reflets orangés.",
        "Ta couleur tourne sur les quatre branches et laisse une traînée.",
        "Le rose et le bleu se croisent sur un fond violet.",
        "Une vague bleu nuit remonte la façade et se couronne d’écume.",
        "Ta couleur jaillit du centre et se propage aux quatre branches.",
        "Les six zones font tourner un arc-en-ciel autour de la façade.",
        "Le soleil se lève dans un ciel prune, puis se couche dans l’or.",
        "Deux comètes de glace et de feu se croisent en un éclat blanc.",
        "Des nuages d’indigo et de rose tourbillonnent autour du cœur.",
        "Ta couleur remonte les branches et fait battre le cœur du boîtier.",
        "Des étoiles filantes dorées et bleues sillonnent la nuit."
    };
    // At least sixteen frames per cycle at four frames per second.
    private static final double[] FASTEST = {7, 9, 4, 5, 7, 5, 6, 9, 6, 10, 6, 10};
    private static final double[] HEIGHT = {1, .52, 0, .48, .45, .55};
    private static final double[] METEOR = {0, .10, .41, .32, .18, .24};

    static int count() { return NAMES_EN.length; }
    static boolean valid(int mode) { return mode >= FIRST && mode < FIRST + NAMES_EN.length; }
    static String name(int mode) {
        return valid(mode) ? L.s(NAMES_EN[mode - FIRST], NAMES_FR[mode - FIRST]) : null;
    }
    static String description(int mode) {
        return valid(mode) ? L.s(DESCRIPTIONS_EN[mode - FIRST], DESCRIPTIONS_FR[mode - FIRST]) : null;
    }
    static boolean tintable(int mode) { return mode == 102 || mode == 105 || mode == 110; }

    static double periodSeconds(int mode, int speed) {
        if (!valid(mode)) return 0;
        // At half speed, the period is twice the shortest period.
        return FASTEST[mode - FIRST] * Math.pow(4, 1 - unit(speed * .01));
    }

    /** Zones 0 through 3 run clockwise from the top, then the outline and center. */
    static int color(int mode, int tint, int zone, double phase) {
        if (!valid(mode) || zone < 0 || zone > 5 || !Double.isFinite(phase)) return BLACK;
        double t = fraction(phase);
        double angle = zone < 4 ? .25 * zone : zone == 4 ? .63 : .13;
        switch (mode) {
            case 100: {
                // Two waves with different periods move the same curtain of light.
                double drift = .065 * Math.sin(2 * Math.PI * (2 * t + angle));
                double curtain = wave(t - angle + drift);
                double glint = wave(2 * t - angle);
                int cool = mix(0xff9a47ff, 0xff176cff, glint);
                int green = mix(0xff00c8cd, 0xff65ffad, glint);
                return mix(cool, green, curtain);
            }
            case 101: {
                // Deterministic pulses, staggered across six embers.
                double heat = .48 * wave(2 * t - angle)
                        + .31 * wave(3 * t + .37 * zone)
                        + .21 * wave(5 * t + .19 * zone);
                int ember = mix(0xff640407, 0xffff3100, unit(heat * 1.65));
                return mix(ember, 0xffffae23, heat * heat * heat);
            }
            case 102: {
                // A quick flash fades over two arms.
                double strength;
                if (zone < 4) {
                    strength = .065 + .935 * plume(t - angle, .20, .58);
                } else {
                    strength = zone == 4 ? .26 + .24 * wave(2 * t)
                                         : .40 + .32 * wave(2 * t - .18);
                }
                return mix(BLACK, tint, strength);
            }
            case 103: {
                double cross = wave(t - angle);
                double glow = wave(2 * t + .15 - angle);
                int neon = mix(0xff186cff, 0xffff278f, cross);
                return mix(0xff6b18cd, neon, .48 + .52 * glow);
            }
            case 104: {
                // The wave crest rises from the bottom arm through the hub to the top.
                double tide = wave(t - .46 * HEIGHT[zone]);
                int sea = mix(0xff051742, 0xff008eb8, tide);
                return mix(sea, 0xffadfff5, tide * tide * tide * tide);
            }
            case 105: {
                double delay = zone == 5 ? 0 : zone == 4 ? .18 : .38;
                double front = plume(t - delay, .24, .45);
                double echo = plume(t - delay - .37, .16, .29);
                return mix(BLACK, tint, .08 + .92 * Math.max(front, .20 * echo));
            }
            case 106: {
                // Three curves a third of a turn apart form the spectrum.
                double hue = t - angle;
                int r = prism(hue), g = prism(hue - 1.0 / 3), b = prism(hue + 1.0 / 3);
                return BLACK | (r << 16) | (g << 8) | b;
            }
            case 107: {
                double sun = wave(t - .22 * HEIGHT[zone]);
                double haze = wave(t - .17 - .32 * angle);
                int sky = mix(0xff231057, 0xffdb377f, haze);
                int daylight = mix(0xffff782a, 0xffffef9a, sun * sun);
                return mix(sky, daylight, sun);
            }
            case 108: {
                // The two paths intersect at the sides.
                double ice = plume(t - angle, .21, .42);
                double fire = plume(t + angle - .5, .21, .42);
                int blue = mix(0xff080d29, 0xff15e8ff, ice);
                int gold = mix(0xffff6721, 0xfffff5df, ice);
                return mix(blue, gold, fire);
            }
            case 109: {
                double cloud = wave(t + angle + .10 * wave(2 * t - angle));
                double dust = wave(3 * t + .37 * zone);
                int violet = mix(0xff160747, 0xff713fff, dust);
                int rose = mix(0xffc81588, 0xffffc5ea, wave(2 * t - angle));
                return mix(violet, rose, cloud * cloud);
            }
            case 110: {
                // Two pairs of arms feed the outline and then the center.
                double delay = zone == 5 ? .47 : zone == 4 ? .30 : .14 * (zone & 1);
                double charge = plume(t - delay, .39, .22);
                double beat = plume(t - delay - .28, .16, .21);
                return mix(BLACK, tint, .10 + .90 * Math.max(charge, .50 * beat));
            }
            case 111: {
                // Two downward paths, one along the right and one along the left.
                double warm = plume(t - METEOR[zone], .14, .26);
                int mirror = zone == 1 ? 3 : zone == 3 ? 1 : zone;
                double cool = plume(t - .5 - METEOR[mirror], .14, .26);
                int night = mix(0xff070e31, 0xff352573, wave(t - angle));
                int star = mix(night, 0xffffd681, warm);
                return mix(star, 0xff88e7ff, cool);
            }
            default: return BLACK;
        }
    }

    private static double unit(double x) { return Math.min(1, Math.max(0, x)); }
    private static double fraction(double x) { return x - Math.floor(x); }
    private static double wave(double x) { return .5 + .5 * Math.cos(2 * Math.PI * x); }
    private static int prism(double x) {
        double v = wave(x);
        return 16 + (int) Math.round(239 * v * v);
    }

    /** Asymmetric periodic envelope with zero slope at both ends. */
    private static double plume(double time, double rise, double fall) {
        double age = fraction(time);
        double x = unit(Math.min(age / fall, (1 - age) / rise));
        return 1 - x * x * (3 - 2 * x);
    }

    private static int mix(int a, int b, double amount) {
        int r = (a >>> 16) & 255, g = (a >>> 8) & 255, bl = a & 255;
        r += (int) Math.round((((b >>> 16) & 255) - r) * amount);
        g += (int) Math.round((((b >>> 8) & 255) - g) * amount);
        bl += (int) Math.round(((b & 255) - bl) * amount);
        return BLACK | (r << 16) | (g << 8) | bl;
    }
}
