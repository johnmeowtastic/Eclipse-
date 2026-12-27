package dev.eclipse.core.model;

public enum Outcome {
    WIN, LOSS, ABORTED, UNKNOWN;

    public static Outcome parse(String s) {
        try {
            return valueOf(s.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (RuntimeException e) {
            return UNKNOWN;
        }
    }
}
