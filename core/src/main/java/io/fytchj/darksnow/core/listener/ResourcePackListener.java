package io.fytchj.darksnow.core.listener;

import io.fytchj.darksnow.core.DarkSnowCore;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.Plugin;

/**
 * Sends the resource pack on join and reports download problems.
 */
public final class ResourcePackListener implements Listener {

    private final Plugin plugin;
    private final DarkSnowCore core;

    public ResourcePackListener(Plugin plugin, DarkSnowCore core) {
        this.plugin = plugin;
        this.core = core;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        int delay = core.config().sendingDelayTicks();
        if (delay <= 0) {
            core.resourcePack().send(player);
            return;
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                core.resourcePack().send(player);
            }
        }, delay);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onStatus(PlayerResourcePackStatusEvent event) {
        switch (event.getStatus()) {
            case DECLINED -> core.lang().send(event.getPlayer(), "resource-pack.declined");
            case FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD ->
                    core.lang().send(event.getPlayer(), "resource-pack.failed");
            default -> {
                // ACCEPTED, DOWNLOADED, SUCCESSFULLY_LOADED, DISCARDED — nothing to report.
            }
        }
    }
}