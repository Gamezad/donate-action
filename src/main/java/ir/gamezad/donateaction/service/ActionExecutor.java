package ir.gamezad.donateaction.service;

import ir.gamezad.donateaction.config.CommandStep;
import ir.gamezad.donateaction.config.DonationRule;
import ir.gamezad.donateaction.donofa.DonationEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.logging.Logger;

/**
 * Dispatches matched donation rules sequentially on the Bukkit main thread
 * and queues donations when the target player is offline.
 */
public final class ActionExecutor {

    public record QueuedAction(String targetPlayerName, DonationEvent event, List<DonationRule> rules) {
    }

    private final Plugin plugin;
    private final Logger logger;
    private final Deque<QueuedAction> offlineQueue = new ArrayDeque<>();
    private volatile int maxQueueSize;

    public ActionExecutor(Plugin plugin, int maxQueueSize) {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
        this.maxQueueSize = Math.max(1, maxQueueSize);
    }

    public void setMaxQueueSize(int maxQueueSize) {
        this.maxQueueSize = Math.max(1, maxQueueSize);
    }

    public synchronized int getQueueSize() {
        return offlineQueue.size();
    }

    public void enqueueOrExecute(String targetPlayerName, DonationEvent event, List<DonationRule> rules, boolean debug) {
        if (rules.isEmpty() || targetPlayerName == null || targetPlayerName.isBlank()) {
            return;
        }

        // Always inspect player online state and dispatch commands on the main server thread.
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = Bukkit.getPlayerExact(targetPlayerName);
            if (player == null || !player.isOnline()) {
                enqueue(new QueuedAction(targetPlayerName, event, rules));
                logger.info("Target player '" + targetPlayerName + "' is offline. Queued donation from "
                        + event.donorName() + " (" + event.formattedAmount() + " " + event.currency()
                        + "). Queue size: " + getQueueSize());
                return;
            }

            if (debug) {
                logger.info("[Debug] Executing " + rules.size() + " rule(s) for " + player.getName()
                        + " (amount=" + event.formattedAmount() + " " + event.currency() + ").");
            }
            executeRules(player, event, rules, debug);
        });
    }

    public void flushQueueForPlayer(Player player, boolean debug) {
        List<QueuedAction> ready = new ArrayList<>();
        synchronized (this) {
            int size = offlineQueue.size();
            for (int i = 0; i < size; i++) {
                QueuedAction item = offlineQueue.pollFirst();
                if (item == null) {
                    continue;
                }
                if (item.targetPlayerName().equalsIgnoreCase(player.getName())) {
                    ready.add(item);
                } else {
                    offlineQueue.addLast(item);
                }
            }
        }

        if (ready.isEmpty()) {
            return;
        }

        logger.info("Running " + ready.size() + " queued donation(s) for " + player.getName() + ".");
        for (QueuedAction action : ready) {
            executeRules(player, action.event(), action.rules(), debug);
        }
    }

    private synchronized void enqueue(QueuedAction action) {
        while (offlineQueue.size() >= maxQueueSize) {
            offlineQueue.pollFirst();
            logger.warning("Offline donation queue is full (" + maxQueueSize + "). Dropped oldest queued donation.");
        }
        offlineQueue.addLast(action);
    }

    private void executeRules(Player initialPlayer, DonationEvent event, List<DonationRule> rules, boolean debug) {
        List<CommandStep> allSteps = new ArrayList<>();
        for (DonationRule rule : rules) {
            allSteps.addAll(rule.commands());
        }

        if (allSteps.isEmpty()) {
            return;
        }

        scheduleStep(initialPlayer.getName(), event, allSteps, 0, debug);
    }

    private void scheduleStep(
            String playerName,
            DonationEvent event,
            List<CommandStep> steps,
            int index,
            boolean debug
    ) {
        if (index >= steps.size()) {
            return;
        }

        CommandStep step = steps.get(index);
        long delayTicks = step.delayTicks();

        Runnable runStep = () -> {
            Player player = Bukkit.getPlayerExact(playerName);
            if (player == null || !player.isOnline()) {
                logger.warning("Target player '" + playerName
                        + "' went offline before executing remaining donation command step #" + (index + 1) + ".");
                return;
            }

            String resolved = resolvePlaceholders(step.command(), player, event);
            if (debug) {
                logger.info("[Debug] Dispatching command (step " + (index + 1) + "/" + steps.size() + "): " + resolved);
            }
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);

            scheduleStep(playerName, event, steps, index + 1, debug);
        };

        if (delayTicks <= 0) {
            runStep.run();
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, runStep, delayTicks);
        }
    }

    static String resolvePlaceholders(String template, Player player, DonationEvent event) {
        Location loc = player.getLocation();
        String pos = formatPos(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        String world = loc.getWorld() != null ? loc.getWorld().getName() : "world";
        return replacePlaceholders(template, player.getName(), pos, world, event);
    }

    public static String formatPos(int x, int y, int z) {
        return x + " " + y + " " + z;
    }

    public static String replacePlaceholders(
            String template,
            String playerName,
            String pos,
            String worldName,
            DonationEvent event
    ) {
        return template
                .replace("[player]", playerName)
                .replace("[pos]", pos)
                .replace("[world]", worldName)
                .replace("[donor]", event.donorName())
                .replace("[amount]", event.formattedAmount())
                .replace("[currency]", event.currency())
                .replace("[message]", event.message());
    }
}
