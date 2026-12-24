package ir.gamezad.donateaction.donofa;

/**
 * Parsed donation event received from Donofa WebSocket (donate.created) or simulated via /da test.
 */
public record DonationEvent(
        String id,
        double amount,
        String currency,
        String donorName,
        String message,
        String status,
        boolean simulated
) {
    public DonationEvent {
        id = (id == null) ? "" : id.trim();
        currency = (currency == null || currency.isBlank()) ? "IRT" : currency.trim().toUpperCase();
        donorName = sanitize(donorName, "Anonymous");
        message = sanitize(message, "");
        status = (status == null) ? "" : status.trim().toLowerCase();
    }

    public boolean isPaid() {
        return "paid".equals(status) || "1".equals(status);
    }

    public String formattedAmount() {
        if (amount == Math.rint(amount) && !Double.isInfinite(amount)) {
            return Long.toString((long) amount);
        }
        return Double.toString(amount);
    }

    private static String sanitize(String input, String fallback) {
        if (input == null) {
            return fallback;
        }
        String cleaned = input
                .replace('\r', ' ')
                .replace('\n', ' ')
                .replace('\t', ' ')
                .trim();
        return cleaned.isEmpty() ? fallback : cleaned;
    }
}
