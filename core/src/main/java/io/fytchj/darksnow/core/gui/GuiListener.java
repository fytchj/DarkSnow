package io.fytchj.darksnow.core.gui;

import io.fytchj.darksnow.core.DarkSnowCore;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

/**
 * Handles clicks inside custom GUIs and executes slot actions.
 */
public final class GuiListener implements Listener {

    private final DarkSnowCore core;

    public GuiListener(DarkSnowCore core) {
        this.core = core;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof GuiHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (event.getClickedInventory() != top || event.getRawSlot() < 0) {
            return;
        }
        GuiDefinition definition = core.guis().get(holder.guiId()).orElse(null);
        if (definition == null) {
            return;
        }
        GuiSlot slot = definition.slots().get(event.getRawSlot());
        if (slot == null || slot.actions().isEmpty()) {
            return;
        }
        core.actions().run(player, slot.actions());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof GuiHolder) {
            event.setCancelled(true);
        }
    }
}
