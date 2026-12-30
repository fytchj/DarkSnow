package io.fytchj.darksnow.core.items;

/**
 * Vanilla food component overrides for a custom item.
 */
public record FoodSpec(int nutrition, float saturation, boolean canAlwaysEat, float useCooldownSeconds) {
}
