package io.fytchj.darksnow.core.items;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;

/**
 * A resolved attribute modifier from the {@code attributes} section.
 */
public record AttributeSpec(
        Attribute attribute,
        double amount,
        AttributeModifier.Operation operation,
        EquipmentSlotGroup slotGroup
) {
}