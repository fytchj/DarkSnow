package io.fytchj.darksnow.core.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Inventory holder identifying a DarkSnow GUI.
 */
public final class GuiHolder implements InventoryHolder {

    private final String guiId;
    private Inventory inventory;

    public GuiHolder(String guiId) {
        this.guiId = guiId;
    }

    public String guiId() {
        return guiId;
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
