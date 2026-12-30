package io.fytchj.darksnow.core.listener;

import io.fytchj.darksnow.core.DarkSnowCore;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Recognizes DarkSnow items on inventory clicks and interactions.
 *
 * <p>Stage 3 will dispatch ability triggers from these events.</p>
 */
public final class ItemListener implements Listener {

    private final DarkSnowCore core;

    public ItemListener(DarkSnowCore core) {
        this.core = core;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        log(player, event.getCurrentItem(), "inventory click (" + event.getClick() + ")");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        log(event.getPlayer(), event.getItem(), "interact (" + event.getAction() + ")");
    }

    private void log(Player player, ItemStack stack, String action) {
        if (!core.config().debug()) {
            return;
        }
        String id = core.items().idOf(stack);
        if (id != null) {
            core.plugin().getLogger().info("Item " + id + " used by " + player.getName() + " — " + action);
        }
    }
}