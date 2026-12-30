package io.fytchj.darksnow.core.items;

/**
 * Absolute armor values from the {@code armor} section.
 *
 * <p>These replace the vanilla armor modifiers of the item instead of
 * stacking on top of them.</p>
 */
public record ArmorSpec(
        double defense,
        double toughness,
        double knockbackResistance,
        Integer durability
) {
}