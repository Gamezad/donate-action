package ir.gamezad.donateaction.command;

import ir.gamezad.donateaction.DonateActionPlugin;
import ir.gamezad.donateaction.config.DonationRule;
import ir.gamezad.donateaction.config.PluginConfig;
import ir.gamezad.donateaction.donofa.ConnectionState;
import ir.gamezad.donateaction.donofa.DonationEvent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class DonateActionCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = ChatColor.DARK_GRAY + "[" + ChatColor.GOLD + "DonateAction"
            + ChatColor.DARK_GRAY + "] " + ChatColor.RESET;
    private static final List<String> SUBCOMMANDS = List.of("reload", "status", "test", "target");

    private final DonateActionPlugin plugin;

    public DonateActionCommand(DonateActionPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("donateaction.admin")) {
            sender.sendMessage(PREFIX + ChatColor.RED + "You do not have permission to use this command.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender, label);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        return switch (sub) {
            case "reload" -> handleReload(sender);
            case "status" -> handleStatus(sender);
            case "test" -> handleTest(sender, label, args);
            case "target" -> handleTarget(sender, label, args);
            default -> {
                sendHelp(sender, label);
                yield true;
            }
        };
    }

    private boolean handleReload(CommandSender sender) {
        plugin.reloadPluginConfig();
        PluginConfig cfg = plugin.getPluginConfig();
        sender.sendMessage(PREFIX + ChatColor.GREEN + "Configuration reloaded. Loaded "
                + ChatColor.WHITE + cfg.rules().size() + ChatColor.GREEN + " rule(s).");
        return true;
    }

    private boolean handleStatus(CommandSender sender) {
        PluginConfig cfg = plugin.getPluginConfig();
        ConnectionState state = plugin.getWebSocketClient().getState();
        ChatColor stateColor = switch (state) {
            case CONNECTED -> ChatColor.GREEN;
            case CONNECTING, SUBSCRIBING, RECONNECTING -> ChatColor.YELLOW;
            case DISCONNECTED, NO_API_KEY -> ChatColor.RED;
        };

        Player target = cfg.targetPlayer().isBlank() ? null : Bukkit.getPlayerExact(cfg.targetPlayer());
        String targetStatus = (target != null && target.isOnline())
                ? ChatColor.GREEN + "Online"
                : ChatColor.RED + "Offline";

        sender.sendMessage(PREFIX + ChatColor.GOLD + "Status:");
        sender.sendMessage(ChatColor.GRAY + " - WebSocket: " + stateColor + state.name());
        sender.sendMessage(ChatColor.GRAY + " - Target Player: " + ChatColor.WHITE
                + (cfg.targetPlayer().isBlank() ? "(not set)" : cfg.targetPlayer())
                + " " + ChatColor.DARK_GRAY + "(" + targetStatus + ChatColor.DARK_GRAY + ")");
        sender.sendMessage(ChatColor.GRAY + " - Rules Loaded: " + ChatColor.WHITE + cfg.rules().size()
                + ChatColor.DARK_GRAY + " (match-mode: " + cfg.matchMode().name().toLowerCase(Locale.ROOT) + ")");
        sender.sendMessage(ChatColor.GRAY + " - Currency Filter: " + ChatColor.WHITE + cfg.currency());
        sender.sendMessage(ChatColor.GRAY + " - Queued Donations: " + ChatColor.WHITE
                + plugin.getActionExecutor().getQueueSize());
        return true;
    }

    private boolean handleTest(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /" + label + " test <amount> [player]");
            return true;
        }

        double amount;
        try {
            amount = Double.parseDouble(args[1]);
        } catch (NumberFormatException e) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Invalid amount: " + args[1]);
            return true;
        }

        if (amount < 0 || Double.isNaN(amount) || Double.isInfinite(amount)) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Amount must be a non-negative number.");
            return true;
        }

        PluginConfig cfg = plugin.getPluginConfig();
        String targetName = args.length >= 3 ? args[2] : cfg.targetPlayer();
        if (targetName == null || targetName.isBlank()) {
            sender.sendMessage(PREFIX + ChatColor.RED
                    + "No target player configured. Specify one with /" + label + " test " + args[1] + " <player>.");
            return true;
        }

        String testCurrency = "ANY".equalsIgnoreCase(cfg.currency()) ? "IRT" : cfg.currency();
        DonationEvent simulated = new DonationEvent(
                "test-" + System.currentTimeMillis(),
                amount,
                testCurrency,
                "TestDonor",
                "This is a test donation!",
                "paid",
                true
        );

        List<DonationRule> matched = plugin.getDonationProcessor().matchRules(simulated, cfg.rules(), cfg.matchMode());
        if (matched.isEmpty()) {
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "No rules matched amount "
                    + simulated.formattedAmount() + " " + simulated.currency() + ".");
            return true;
        }

        plugin.getActionExecutor().enqueueOrExecute(targetName, simulated, matched, cfg.debug());
        sender.sendMessage(PREFIX + ChatColor.GREEN + "Triggered test donation ("
                + simulated.formattedAmount() + " " + simulated.currency() + ") for "
                + ChatColor.WHITE + targetName + ChatColor.GREEN + " with "
                + ChatColor.WHITE + matched.size() + ChatColor.GREEN + " matched rule(s).");
        return true;
    }

    private boolean handleTarget(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /" + label + " target <player>");
            return true;
        }

        String newTarget = args[1].trim();
        if (newTarget.isEmpty()) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Player name cannot be empty.");
            return true;
        }

        plugin.updateTargetPlayer(newTarget);
        sender.sendMessage(PREFIX + ChatColor.GREEN + "Target player updated to "
                + ChatColor.WHITE + newTarget + ChatColor.GREEN + " and saved to config.yml.");
        return true;
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage(PREFIX + ChatColor.GOLD + "Commands:");
        sender.sendMessage(ChatColor.YELLOW + " /" + label + " reload"
                + ChatColor.GRAY + " - Reload config.yml and reconnect if needed");
        sender.sendMessage(ChatColor.YELLOW + " /" + label + " status"
                + ChatColor.GRAY + " - Show WebSocket, target, and queue status");
        sender.sendMessage(ChatColor.YELLOW + " /" + label + " test <amount> [player]"
                + ChatColor.GRAY + " - Simulate a paid donation");
        sender.sendMessage(ChatColor.YELLOW + " /" + label + " target <player>"
                + ChatColor.GRAY + " - Set and save the target player");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("donateaction.admin")) {
            return List.of();
        }

        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> matches = new ArrayList<>();
            for (String sub : SUBCOMMANDS) {
                if (sub.startsWith(prefix)) {
                    matches.add(sub);
                }
            }
            return matches;
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("target")) {
            return onlinePlayerSuggestions(args[1]);
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("test")) {
            return onlinePlayerSuggestions(args[2]);
        }

        return List.of();
    }

    private List<String> onlinePlayerSuggestions(String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase(Locale.ROOT).startsWith(lower)) {
                names.add(player.getName());
            }
        }
        return names;
    }
}
