package io.fytchj.darksnow.core.furniture;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;

/**
 * Furniture definition loaded from {@code furniture/*.yml}.
 *
 * <p>Furniture is rendered with an {@code ItemDisplay} entity and receives
 * clicks through an {@code Interaction} entity.</p>
 */
public record FurnitureDefinition(
        String id,
        String displayName,
        List<String> lore,
        Material material,
        NamespacedKey itemModel,
        float hitboxWidth,
        float hitboxHeight,
        boolean sit,
        float seatHeight,
        String gui,
        String transform,
        List<String> actions
) {

    public FurnitureDefinition {
        lore = List.copyOf(lore);
        actions = List.copyOf(actions);
    }
}
