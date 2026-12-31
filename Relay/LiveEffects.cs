using System;

namespace Quadstellar;

/**
 * The phone and PC use the same Studio scenes. Previews and Wi-Fi commands
 * can sample the same phase. Each zone has a single color before
 * the overall brightness is applied.
 */
internal static class LiveEffects
{
    private const int FIRST = 100;
    private const int BLACK = 0x000000;
    private static readonly string[] NAMES = {
        "Aurora", "Magma", "Comet", "Synthwave", "Tide", "Supernova",
        "Prism", "Solstice", "Duel", "Nebula", "Reactor", "Perseids"
    };
    private static readonly string[] NAMES_FR = {
        "Boréale", "Magma", "Comète", "Synthwave", "Marée", "Supernova",
        "Prisme", "Solstice", "Duel", "Nébuleuse", "Réacteur", "Perséides"
    };
    private static readonly string[] DESCRIPTIONS = {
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
    private static readonly string[] DESCRIPTIONS_FR = {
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
    private static readonly double[] FASTEST = {7, 9, 4, 5, 7, 5, 6, 9, 6, 10, 6, 10};
    private static readonly double[] HEIGHT = {1, .52, 0, .48, .45, .55};
    private static readonly double[] METEOR = {0, .10, .41, .32, .18, .24};

    internal static int Count { get; } = NAMES.Length;
    internal static bool Valid(int mode) { return mode >= FIRST && mode < FIRST + Count; }
    internal static string Name(int mode, bool french = false) { return Valid(mode) ? (french ? NAMES_FR : NAMES)[mode - FIRST] : null!; }
    internal static string Description(int mode, bool french = false) { return Valid(mode) ? (french ? DESCRIPTIONS_FR : DESCRIPTIONS)[mode - FIRST] : null!; }
    internal static bool Tintable(int mode) { return mode == 102 || mode == 105 || mode == 110; }

    internal static double PeriodSeconds(int mode, int speed) {
        if (!Valid(mode)) return 0;
        // At half speed, the period is twice the minimum duration.
        return FASTEST[mode - FIRST] * Math.Pow(4, 1 - Unit(speed * .01));
    }

    /** Zones 0 to 3 run clockwise from the top, then the outline and center. */
    internal static int Color(int mode, int tint, int zone, double phase) {
        if (!Valid(mode) || zone < 0 || zone > 5 || !double.IsFinite(phase)) return BLACK;
        double t = Fraction(phase);
        double angle = zone < 4 ? .25 * zone : zone == 4 ? .63 : .13;
        switch (mode) {
            case 100: {
                // Two movements with different periods animate the same curtain of color.
                double drift = .065 * Math.Sin(2 * Math.PI * (2 * t + angle));
                double curtain = Wave(t - angle + drift);
                double glint = Wave(2 * t - angle);
                int cool = Mix(0x9a47ff, 0x176cff, glint);
                int green = Mix(0x00c8cd, 0x65ffad, glint);
                return Mix(cool, green, curtain);
            }
            case 101: {
                // Deterministic pulses with a different phase per zone.
                double heat = .48 * Wave(2 * t - angle)
                        + .31 * Wave(3 * t + .37 * zone)
                        + .21 * Wave(5 * t + .19 * zone);
                int ember = Mix(0x640407, 0xff3100, Unit(heat * 1.65));
                return Mix(ember, 0xffae23, heat * heat * heat);
            }
            case 102: {
                // Quick attack followed by a fade over two arms.
                double strength;
                if (zone < 4) {
                    strength = .065 + .935 * Plume(t - angle, .20, .58);
                } else {
                    strength = zone == 4 ? .26 + .24 * Wave(2 * t)
                                         : .40 + .32 * Wave(2 * t - .18);
                }
                return Mix(BLACK, tint, strength);
            }
            case 103: {
                double cross = Wave(t - angle);
                double glow = Wave(2 * t + .15 - angle);
                int neon = Mix(0x186cff, 0xff278f, cross);
                return Mix(0x6b18cd, neon, .48 + .52 * glow);
            }
            case 104: {
                // The wave crest travels from the bottom through the center to the top.
                double tide = Wave(t - .46 * HEIGHT[zone]);
                int sea = Mix(0x051742, 0x008eb8, tide);
                return Mix(sea, 0xadfff5, tide * tide * tide * tide);
            }
            case 105: {
                double delay = zone == 5 ? 0 : zone == 4 ? .18 : .38;
                double front = Plume(t - delay, .24, .45);
                double echo = Plume(t - delay - .37, .16, .29);
                return Mix(BLACK, tint, .08 + .92 * Math.Max(front, .20 * echo));
            }
            case 106: {
                // Three curves spaced a third of a turn apart form the spectrum.
                double hue = t - angle;
                int r = Prism(hue), g = Prism(hue - 1.0 / 3), b = Prism(hue + 1.0 / 3);
                return (r << 16) | (g << 8) | b;
            }
            case 107: {
                double sun = Wave(t - .22 * HEIGHT[zone]);
                double haze = Wave(t - .17 - .32 * angle);
                int sky = Mix(0x231057, 0xdb377f, haze);
                int daylight = Mix(0xff782a, 0xffef9a, sun * sun);
                return Mix(sky, daylight, sun);
            }
            case 108: {
                // The opposing paths meet on either side.
                double ice = Plume(t - angle, .21, .42);
                double fire = Plume(t + angle - .5, .21, .42);
                int blue = Mix(0x080d29, 0x15e8ff, ice);
                int gold = Mix(0xff6721, 0xfff5df, ice);
                return Mix(blue, gold, fire);
            }
            case 109: {
                double cloud = Wave(t + angle + .10 * Wave(2 * t - angle));
                double dust = Wave(3 * t + .37 * zone);
                int violet = Mix(0x160747, 0x713fff, dust);
                int rose = Mix(0xc81588, 0xffc5ea, Wave(2 * t - angle));
                return Mix(violet, rose, cloud * cloud);
            }
            case 110: {
                // Two pairs of arms feed the outline and then the center.
                double delay = zone == 5 ? .47 : zone == 4 ? .30 : .14 * (zone & 1);
                double charge = Plume(t - delay, .39, .22);
                double beat = Plume(t - delay - .28, .16, .21);
                return Mix(BLACK, tint, .10 + .90 * Math.Max(charge, .50 * beat));
            }
            case 111: {
                // Two descending passes, one on the right and one on the left.
                double warm = Plume(t - METEOR[zone], .14, .26);
                int mirror = zone == 1 ? 3 : zone == 3 ? 1 : zone;
                double cool = Plume(t - .5 - METEOR[mirror], .14, .26);
                int night = Mix(0x070e31, 0x352573, Wave(t - angle));
                int star = Mix(night, 0xffd681, warm);
                return Mix(star, 0x88e7ff, cool);
            }
            default: return BLACK;
        }
    }

    private static double Unit(double x) { return Math.Min(1, Math.Max(0, x)); }
    private static double Fraction(double x) { return x - Math.Floor(x); }
    private static double Wave(double x) { return .5 + .5 * Math.Cos(2 * Math.PI * x); }
    private static int Prism(double x) {
        double v = Wave(x);
        return 16 + Nearest(239 * v * v);
    }

    /** Asymmetric cyclic envelope with zero slope at both endpoints. */
    private static double Plume(double time, double rise, double fall) {
        double age = Fraction(time);
        double x = Unit(Math.Min(age / fall, (1 - age) / rise));
        return 1 - x * x * (3 - 2 * x);
    }

    // Match Java Math.round by rounding half-integers up.
    private static int Nearest(double n) {
        int floor = (int)Math.Floor(n);
        return n - floor >= .5 ? floor + 1 : floor;
    }

    private static int Mix(int a, int b, double amount) {
        int r = (a >> 16) & 255, g = (a >> 8) & 255, bl = a & 255;
        r += Nearest((((b >> 16) & 255) - r) * amount);
        g += Nearest((((b >> 8) & 255) - g) * amount);
        bl += Nearest(((b & 255) - bl) * amount);
        return (r << 16) | (g << 8) | bl;
    }
}
