package ir.gamezad.donateaction.config;

import java.util.List;

/**
 * Represents a donation rule triggered when a paid donation has amount >= minAmount.
 */
public record DonationRule(
        String id,
        double minAmount,
        String currency,
        List<CommandStep> commands
) {
    public DonationRule {
        commands = commands == null ? List.of() : List.copyOf(commands);
        currency = (currency == null || currency.isBlank()) ? "ANY" : currency.trim().toUpperCase();
    }

    public boolean matchesCurrency(String donationCurrency) {
        if ("ANY".equals(currency)) {
            return true;
        }
        if (donationCurrency == null || donationCurrency.isBlank()) {
            return false;
        }
        return currency.equalsIgnoreCase(donationCurrency.trim());
    }
}
