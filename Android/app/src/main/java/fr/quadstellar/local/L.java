package fr.quadstellar.local;

import java.util.Locale;

/** UI language only. Protocol messages and user-authored names never use this locale. */
final class L {
    private static volatile String language = "system";

    private L() {}

    static void setLanguage(String value) {
        language = "en".equals(value) || "fr".equals(value) ? value : "system";
    }

    static String language() {
        return language;
    }

    static boolean fr() {
        String choice = language;
        return "fr".equals(choice) || ("system".equals(choice) && "fr".equals(Locale.getDefault().getLanguage()));
    }

    static String s(String english, String french) {
        return fr() ? french : english;
    }

    static Locale locale() {
        return fr() ? Locale.FRANCE : Locale.ENGLISH;
    }
}
