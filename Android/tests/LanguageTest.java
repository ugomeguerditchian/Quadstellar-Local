package fr.quadstellar.local;

import java.util.Locale;

public final class LanguageTest {
    private static void check(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }

    public static void main(String[] args) {
        Locale original = Locale.getDefault();
        try {
            L.setLanguage("system");
            Locale.setDefault(Locale.CANADA_FRENCH);
            check("Prisme", LiveEffects.name(106));
            check("12,5", String.format(L.locale(), "%.1f", 12.5));
            L.setLanguage("en");
            check("Prism", LiveEffects.name(106));
            check("12.5", String.format(L.locale(), "%.1f", 12.5));
            check("Multicolor flow", LightProfiles.Scene.effectName(22, false));
            Locale.setDefault(Locale.GERMAN);
            L.setLanguage("fr");
            check("Flux multicolore", LightProfiles.Scene.effectName(22, false));
            L.setLanguage("unsupported");
            check("system", L.language());
            check("Prism", LiveEffects.name(106));
            Locale.setDefault(Locale.FRANCE);
            check("Prisme", LiveEffects.name(106));
            System.out.println("Language OK (9 checks)");
        } finally {
            Locale.setDefault(original);
            L.setLanguage("system");
        }
    }
}
