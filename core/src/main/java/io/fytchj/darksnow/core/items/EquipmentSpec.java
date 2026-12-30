package io.fytchj.darksnow.core.items;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Equippable component settings from the {@code equipment} section.
 *
 * @param model equipment asset id, for example {@code darksnow:frost_helmet}
 */
public record EquipmentSpec(
        EquipmentSlot slot,
        NamespacedKey model,
        boolean damageOnHurt
) {
}