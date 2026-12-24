package ir.gamezad.donateaction;

import ir.gamezad.donateaction.command.DonateActionCommand;
import ir.gamezad.donateaction.config.DonationRule;
import ir.gamezad.donateaction.config.PluginConfig;
import ir.gamezad.donateaction.donofa.DonationEvent;
import ir.gamezad.donateaction.donofa.DonofaWebSocketClient;
import ir.gamezad.donateaction.listener.PlayerJoinListener;
import ir.gamezad.donateaction.service.ActionExecutor;
import ir.gamezad.donateaction.service.DonationProcessor;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Objects;

public final class DonateActionPlugin extends JavaPlugin {

    private volatile PluginConfig pluginConfig;
    private DonationProcessor donationProcessor;
    private ActionExecutor actionExecutor;
    private DonofaWebSocketClient webSocketClient;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.pluginConfig = PluginConfig.load(getConfig(), getLogger());
        this.donationProcessor = new DonationProcessor(pluginConfig.dedupCacheSize());
        this.actionExecutor = new ActionExecutor(this, pluginConfig.maxQueueSize());
        this.webSocketClient = new DonofaWebSocketClient(getLogger(), this::handleDonationEvent);

        PluginCommand cmd = getCommand("donateaction");
        if (cmd != null) {
            DonateActionCommand executor = new DonateActionCommand(this);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }

        getServer().getPluginManager().registerEvents(new PlayerJoinListener(this), this);
        webSocketClient.start(pluginConfig);

        getLogger().info("DonateAction enabled with " + pluginConfig.rules().size() + " rule(s).");
    }

    @Override
    public void onDisable() {
        if (webSocketClient != null) {
            webSocketClient.shutdown();
        }
        getLogger().info("DonateAction disabled.");
    }

    public PluginConfig getPluginConfig() {
        return pluginConfig;
    }

    public DonationProcessor getDonationProcessor() {
        return donationProcessor;
    }

    public ActionExecutor getActionExecutor() {
        return actionExecutor;
    }

    public DonofaWebSocketClient getWebSocketClient() {
        return webSocketClient;
    }

    public synchronized void reloadPluginConfig() {
        PluginConfig previous = this.pluginConfig;
        reloadConfig();
        PluginConfig updated = PluginConfig.load(getConfig(), getLogger());
        this.pluginConfig = updated;
        this.donationProcessor.setMaxSeenIds(updated.dedupCacheSize());
        this.actionExecutor.setMaxQueueSize(updated.maxQueueSize());

        boolean connectionChanged = !Objects.equals(previous.apiKey(), updated.apiKey())
                || !Objects.equals(previous.wsHost(), updated.wsHost())
                || !Objects.equals(previous.wsAppKey(), updated.wsAppKey());

        if (connectionChanged) {
            getLogger().info("WebSocket settings changed; reconnecting to Donofa...");
            webSocketClient.restart(updated);
        }
    }

    public synchronized void updateTargetPlayer(String newTargetPlayer) {
        getConfig().set("target-player", newTargetPlayer);
        saveConfig();
        this.pluginConfig = PluginConfig.load(getConfig(), getLogger());
    }

    private void handleDonationEvent(DonationEvent event) {
        PluginConfig cfg = this.pluginConfig;
        if (cfg == null) {
            return;
        }

        if (!event.isPaid()) {
            if (cfg.debug()) {
                getLogger().info("[Debug] Ignoring non-paid donation id=" + event.id() + " status=" + event.status());
            }
            return;
        }

        if (!donationProcessor.markIfNew(event)) {
            if (cfg.debug()) {
                getLogger().info("[Debug] Ignoring duplicate donation id=" + event.id());
            }
            return;
        }

        List<DonationRule> matched = donationProcessor.matchRules(event, cfg.rules(), cfg.matchMode());
        if (matched.isEmpty()) {
            if (cfg.debug()) {
                getLogger().info("[Debug] No rule matched donation id=" + event.id()
                        + " amount=" + event.formattedAmount() + " " + event.currency());
            }
            return;
        }

        getLogger().info("Received paid donation id=" + event.id()
                + " from " + event.donorName()
                + " (" + event.formattedAmount() + " " + event.currency() + ") -> "
                + matched.size() + " rule(s) matched.");

        actionExecutor.enqueueOrExecute(cfg.targetPlayer(), event, matched, cfg.debug());
    }
}
