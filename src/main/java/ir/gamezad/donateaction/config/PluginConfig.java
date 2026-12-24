package ir.gamezad.donateaction.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Immutable snapshot of plugin configuration loaded from config.yml.
 */
public record PluginConfig(
        String apiKey,
        String targetPlayer,
        String currency,
        MatchMode matchMode,
        int maxQueueSize,
        int dedupCacheSize,
        boolean debug,
        String wsHost,
        String wsAppKey,
        int reconnectInitialSeconds,
        int reconnectMaxSeconds,
        List<DonationRule> rules
) {

    public boolean hasValidApiKey() {
        return apiKey != null
                && !apiKey.isBlank()
                && !apiKey.equals("PUT_YOUR_DONOFA_API_KEY_HERE");
    }

    public String buildWebSocketUri() {
        String base = wsHost.endsWith("/") ? wsHost.substring(0, wsHost.length() - 1) : wsHost;
        return base + "/app/" + wsAppKey + "?protocol=7&client=java&version=8.5.0";
    }

    public static PluginConfig load(FileConfiguration config, Logger logger) {
        String apiKey = config.getString("api-key", "").trim();
        String targetPlayer = config.getString("target-player", "").trim();
        String defaultCurrency = config.getString("currency", "ANY").trim().toUpperCase();
        if (defaultCurrency.isEmpty()) {
            defaultCurrency = "ANY";
        }
        MatchMode matchMode = MatchMode.fromString(config.getString("match-mode", "highest"));
        int maxQueueSize = Math.max(1, config.getInt("max-queue-size", 100));
        int dedupCacheSize = Math.max(10, config.getInt("dedup-cache-size", 500));
        boolean debug = config.getBoolean("debug", false);

        String wsHost = config.getString("websocket.host", "wss://ws.donofa.com").trim();
        String wsAppKey = config.getString("websocket.app-key", "AF5Ed2JK").trim();
        int reconnectInitial = Math.max(1, config.getInt("websocket.reconnect-initial-seconds", 3));
        int reconnectMax = Math.max(reconnectInitial, config.getInt("websocket.reconnect-max-seconds", 60));

        List<DonationRule> rules = parseRules(config.getConfigurationSection("rules"), defaultCurrency, logger);
        rules.sort(Comparator.comparingDouble(DonationRule::minAmount));

        return new PluginConfig(
                apiKey,
                targetPlayer,
                defaultCurrency,
                matchMode,
                maxQueueSize,
                dedupCacheSize,
                debug,
                wsHost,
                wsAppKey,
                reconnectInitial,
                reconnectMax,
                List.copyOf(rules)
        );
    }

    private static List<DonationRule> parseRules(
            ConfigurationSection rulesSection,
            String defaultCurrency,
            Logger logger
    ) {
        List<DonationRule> rules = new ArrayList<>();
        if (rulesSection == null) {
            logger.warning("No 'rules' section found in config.yml.");
            return rules;
        }

        for (String ruleId : rulesSection.getKeys(false)) {
            ConfigurationSection section = rulesSection.getConfigurationSection(ruleId);
            if (section == null) {
                logger.warning("Skipping rule '" + ruleId + "': invalid YAML section.");
                continue;
            }

            if (!section.contains("min-amount")) {
                logger.warning("Skipping rule '" + ruleId + "': missing 'min-amount'.");
                continue;
            }

            double minAmount = section.getDouble("min-amount", -1);
            if (minAmount < 0) {
                logger.warning("Skipping rule '" + ruleId + "': 'min-amount' must be >= 0.");
                continue;
            }

            String currency = section.getString("currency", defaultCurrency);
            List<Map<?, ?>> rawCommands = section.getMapList("commands");
            List<CommandStep> steps = new ArrayList<>();

            for (Map<?, ?> entry : rawCommands) {
                Object cmdObj = entry.get("command");
                if (cmdObj == null) {
                    logger.warning("Rule '" + ruleId + "' has a command entry without 'command' key; skipping entry.");
                    continue;
                }
                String cmd = String.valueOf(cmdObj).trim();
                if (cmd.isEmpty()) {
                    continue;
                }

                double delaySeconds = 0.0;
                Object delayObj = entry.get("delay-seconds");
                if (delayObj instanceof Number number) {
                    delaySeconds = number.doubleValue();
                } else if (delayObj instanceof String str && !str.isBlank()) {
                    try {
                        delaySeconds = Double.parseDouble(str.trim());
                    } catch (NumberFormatException e) {
                        logger.warning("Rule '" + ruleId + "' has invalid delay-seconds '" + str + "'; using 0.");
                    }
                }

                steps.add(new CommandStep(cmd, delaySeconds));
            }

            if (steps.isEmpty()) {
                logger.warning("Skipping rule '" + ruleId + "': no valid commands defined.");
                continue;
            }

            rules.add(new DonationRule(ruleId, minAmount, currency, steps));
        }

        return rules;
    }
}
