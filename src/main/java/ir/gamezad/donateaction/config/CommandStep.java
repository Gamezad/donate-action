package ir.gamezad.donateaction.config;

/**
 * A single command execution step inside a donation rule.
 * {@code delaySeconds} is waited AFTER the previous step executes.
 */
public record CommandStep(String command, double delaySeconds) {

    public CommandStep {
        if (command == null) {
            command = "";
        }
        command = command.trim();
        if (command.startsWith("/")) {
            command = command.substring(1).trim();
        }
        if (delaySeconds < 0) {
            delaySeconds = 0;
        }
    }

    public long delayTicks() {
        return Math.round(delaySeconds * 20.0);
    }
}
