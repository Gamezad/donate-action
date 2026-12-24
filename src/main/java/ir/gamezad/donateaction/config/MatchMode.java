package ir.gamezad.donateaction.config;

public enum MatchMode {
    HIGHEST,
    ALL;

    public static MatchMode fromString(String value) {
        if (value == null) {
            return HIGHEST;
        }
        return switch (value.trim().toUpperCase()) {
            case "ALL" -> ALL;
            default -> HIGHEST;
        };
    }
}
