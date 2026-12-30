package io.fytchj.darksnow.core.items;

/**
 * Player head definition. {@code texture} is the base64 texture value used by
 * Oraxen/Nexo {@code skull-texture} (without the {@code textures=} wrapper).
 */
public record SkullSpec(String owner, String texture) {
}
