package io.fytchj.darksnow.core.gui;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;

/**
 * Item shown in a GUI slot or used as the GUI filler.
 */
public record GuiItem(
        Material material,
        int amount,
        String displayName,
        List<String> lore,
        String itemId,
        NamespacedKey itemModel,
        Integer customModelData
) {

    public GuiItem {
        lore = List.copyOf(lore);
    }
}
