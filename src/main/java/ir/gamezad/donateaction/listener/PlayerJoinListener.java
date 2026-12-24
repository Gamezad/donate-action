package ir.gamezad.donateaction.listener;

import ir.gamezad.donateaction.DonateActionPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public final class PlayerJoinListener implements Listener {

    private final DonateActionPlugin plugin;

    public PlayerJoinListener(DonateActionPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Wait 20 ticks (1s) so the player is fully loaded into the world before running commands.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                plugin.getActionExecutor().flushQueueForPlayer(player, plugin.getPluginConfig().debug());
            }
        }, 20L);
    }
}
