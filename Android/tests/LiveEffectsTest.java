package fr.quadstellar.local;

/** Effect tests without Android, an external clock, or a network. */
public final class LiveEffectsTest {
    private static final int TINT = 0xff52c7fd, BLACK = 0xff000000;
    private static int count;

    private static void check(boolean ok, String message) {
        count++;
        if (!ok) throw new AssertionError(message);
    }

    private static int sample(int mode, int zone, double phase) {
        return LiveEffects.color(mode, TINT, zone, phase);
    }

    private static int delta(int a, int b) {
        int max = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            max = Math.max(max, Math.abs(((a >>> shift) & 255) - ((b >>> shift) & 255)));
        }
        return max;
    }

    private static void checkAnimation(int mode) {
        double fastest = LiveEffects.periodSeconds(mode, 100);
        double medium = LiveEffects.periodSeconds(mode, 50);
        double slowest = LiveEffects.periodSeconds(mode, 0);
        check(fastest >= 4 && fastest < medium && medium < slowest, "Speed " + mode);
        check(fastest == LiveEffects.periodSeconds(mode, 101)
                && slowest == LiveEffects.periodSeconds(mode, -1), "Bounds " + mode);
        boolean usesTint = false, moves = true, opaque = true, seamless = true, repeats = true;
        int jump = 0;
        int steps = (int) Math.round(4 * fastest);
        for (int z = 0; z < 6; z++) {
            int first = sample(mode, z, 0), last = first;
            boolean changed = false;
            for (int i = 1; i <= steps; i++) {
                double phase = i / (double) steps;
                int now = sample(mode, z, phase);
                jump = Math.max(jump, delta(now, last));
                changed |= delta(now, first) > 24;
                opaque &= (now >>> 24) == 255;
                usesTint |= now != LiveEffects.color(mode, 0xffff5522, z, phase);
                last = now;
            }
            moves &= changed;
            seamless &= delta(sample(mode, z, .999999), first) <= 1 && first == last;
            repeats &= sample(mode, z, -.125) == sample(mode, z, 3.875);
        }
        check(usesTint == LiveEffects.tintable(mode), "Tint " + mode);
        check(moves, "Movement across six zones " + mode);
        check(opaque, "Opacity " + mode);
        check(seamless && repeats, "Loop " + mode);
        check(jump < 120, "Transition too abrupt at 4 Hz for " + mode + " (" + jump + ")");
    }

    public static void main(String[] args) {
        String[] english = {"Aurora", "Magma", "Comet", "Synthwave", "Tide", "Supernova",
                "Prism", "Solstice", "Duel", "Nebula", "Reactor", "Perseids"};
        String[] names = {"Boréale", "Magma", "Comète", "Synthwave", "Marée", "Supernova",
                "Prisme", "Solstice", "Duel", "Nébuleuse", "Réacteur", "Perséides"};
        check(LiveEffects.count() == names.length, "Studio scene count");
        for (int mode = 100; mode < 100 + names.length; mode++) {
            L.setLanguage("en");
            check(english[mode-100].equals(LiveEffects.name(mode)), "English name " + mode);
            String en = LiveEffects.description(mode);
            check(!en.isEmpty(), "English description " + mode);
            L.setLanguage("fr");
            check(!en.equals(LiveEffects.description(mode)), "Localized description " + mode);
            check(LiveEffects.valid(mode) && names[mode-100].equals(LiveEffects.name(mode)),
                    "Mode " + mode);
            check(!LiveEffects.description(mode).isEmpty(), "Description " + mode);
            check(LiveEffects.tintable(mode) == (mode == 102 || mode == 105 || mode == 110),
                    "Customization " + mode);
            checkAnimation(mode);
        }
        L.setLanguage("system");
        for (int bad : new int[]{-1, 0, 20, 22, 99, 112, Integer.MAX_VALUE}) {
            check(!LiveEffects.valid(bad) && !LiveEffects.tintable(bad) && LiveEffects.name(bad) == null
                    && LiveEffects.periodSeconds(bad, 50) == 0 && sample(bad, 0, .5) == BLACK, "Unknown code");
        }
        check(sample(104, -1, 0) == BLACK && sample(104, 6, 0) == BLACK, "Unknown zone");
        check(sample(100, 0, Double.NaN) == BLACK, "Invalid phase");
        for (int i = 0; i < 4; i++) {
            double phase = .25 * i;
            check(sample(102, i, phase) == TINT, "Comet pass " + i);
            check((sample(102, (i+3)%4, phase) & 255) > (sample(102, (i+1)%4, phase) & 255),
                    "Trail direction " + i);
            check(sample(105, i, .38) == TINT && sample(105, i, 0) != TINT, "Wave on arm " + i);
        }
        check(sample(105, 5, 0) == TINT && sample(105, 4, .18) == TINT, "From center to outline");
        check(sample(104, 2, 0) == 0xffadfff5 && sample(104, 0, .46) == 0xffadfff5, "Wave crest rising");
        check(LiveEffects.color(102, 0x00123456, 0, 0) == 0xff123456, "RGB without an alpha channel");
        check(sample(106, 0, 0) == sample(106, 1, .25) && sample(106, 1, 0) != sample(106, 0, 0),
                "Prism rotation");
        check(sample(107, 2, 0) == 0xffffef9a && sample(107, 0, .22) == 0xffffef9a, "Sunrise");
        check(sample(108, 0, 0) == 0xff15e8ff && sample(108, 2, 0) == 0xffff6721, "Two opposing comets");
        check(sample(108, 1, .25) == 0xfffff5df && sample(108, 3, .75) == 0xfffff5df, "Collision");
        check(sample(109, 0, .125) != sample(109, 2, .125), "Clouds drifting");
        check(sample(110, 0, 0) == TINT && sample(110, 1, .14) == TINT
                && sample(110, 4, .30) == TINT && sample(110, 5, .47) == TINT, "Charge to the center");
        check(sample(111, 0, 0) == 0xffffd681 && sample(111, 2, .41) == 0xffffd681,
                "Gold meteor");
        check(sample(111, 0, .50) == 0xff88e7ff && sample(111, 2, .91) == 0xff88e7ff,
                "Blue meteor");
        System.out.println("LiveEffects OK (" + count + " checks)");
    }
}
