package dev.privalo.claims.util;

import java.util.Locale;

/** Durations written in the YAML files: "30s", "5m", "2h", "1d" or a plain number of seconds. */
public final class Durations {

    private Durations() {
        throw new AssertionError("Clase de utilidades: no se instancia");
    }

    /** Seconds represented by the text, or {@code fallback} when it is empty or malformed. */
    public static long seconds(String text, long fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        String value = text.trim().toLowerCase(Locale.ROOT);
        long multiplier = 1;
        char unit = value.charAt(value.length() - 1);
        if (Character.isLetter(unit)) {
            multiplier = switch (unit) {
                case 's' -> 1;
                case 'm' -> 60;
                case 'h' -> 3600;
                case 'd' -> 86400;
                default -> -1;
            };
            value = value.substring(0, value.length() - 1).trim();
        }
        if (multiplier < 0) {
            return fallback;
        }
        try {
            long amount = Long.parseLong(value);
            return amount < 0 ? fallback : amount * multiplier;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    /** True when the text is a valid duration (used by the offline validator too). */
    public static boolean valid(String text) {
        return seconds(text, -1) >= 0;
    }
}
