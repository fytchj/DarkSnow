package io.fytchj.darksnow.core.glyphs;

/**
 * Custom font glyph loaded from {@code glyphs/*.yml}.
 *
 * @param id        glyph id used as {@code :id:} in MiniMessage strings
 * @param character single Unicode character shown for the glyph
 * @param texture   texture path relative to {@code pack/textures/}, for example {@code font/ruby.png}
 * @param ascent    bitmap provider ascent
 * @param height    bitmap provider height
 */
public record GlyphDefinition(
        String id,
        String character,
        String texture,
        int ascent,
        int height
) {
}
