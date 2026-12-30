package io.fytchj.darksnow.core.glyphs;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Loads custom glyphs from {@code glyphs/*.yml} and renders {@code :glyph_id:}
 * placeholders into a custom font tag.
 */
public final class GlyphRegistry {

    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_-]+");
    private static final int PRIVATE_USE_START = 0xE000;
    private static final int PRIVATE_USE_END = 0xF8FF;
    private static final String FONT_TAG_OPEN = "<font:darksnow:default>";
    private static final String FONT_TAG_CLOSE = "</font>";

    private static volatile GlyphRegistry active;

    private final Plugin plugin;
    private volatile Snapshot snapshot = Snapshot.empty();

    public GlyphRegistry(Plugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        long started = System.nanoTime();
        Map<String, GlyphDefinition> loaded = new LinkedHashMap<>();
        List<ParsedGlyph> parsed = new ArrayList<>();
        File directory = new File(plugin.getDataFolder(), "glyphs");
        if (directory.isDirectory()) {
            List<File> files;
            try (Stream<Path> stream = Files.walk(directory.toPath(), 3)) {
                files = stream
                        .filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".yml"))
                        .sorted()
                        .map(Path::toFile)
                        .toList();
            } catch (IOException exception) {
                logger().severe("Cannot scan glyphs folder: " + exception.getMessage());
                files = List.of();
            }
            for (File file : files) {
                YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
                for (String rawId : yaml.getKeys(false)) {
                    String id = rawId.toLowerCase(Locale.ROOT);
                    if (!VALID_ID.matcher(id).matches()) {
                        logger().warning("Skipping glyph with invalid id '" + rawId + "' in " + file.getName());
                        continue;
                    }
                    ConfigurationSection section = yaml.getConfigurationSection(rawId);
                    if (section == null) {
                        logger().warning("Skipping glyph '" + id + "': expected a YAML section");
                        continue;
                    }
                    parsed.add(new ParsedGlyph(id, section, file.getName()));
                }
            }
        }

        parsed.sort(Comparator.comparing(ParsedGlyph::id));
        boolean[] used = new boolean[PRIVATE_USE_END - PRIVATE_USE_START + 1];
        int nextAuto = 0;
        for (ParsedGlyph entry : parsed) {
            if (loaded.containsKey(entry.id())) {
                logger().warning("Duplicate glyph id '" + entry.id() + "' in " + entry.file() + ", keeping the first one");
                continue;
            }
            ConfigurationSection section = entry.section();
            String character = section.getString("char", section.getString("character"));
            int codePoint;
            if (character == null || character.isEmpty()) {
                while (nextAuto < used.length && used[nextAuto]) {
                    nextAuto++;
                }
                if (nextAuto >= used.length) {
                    logger().warning("Glyph '" + entry.id() + "': no free private-use characters left");
                    continue;
                }
                codePoint = PRIVATE_USE_START + nextAuto;
                used[nextAuto] = true;
            } else {
                if (character.codePointCount(0, character.length()) != 1) {
                    logger().warning("Glyph '" + entry.id() + "': char must be exactly one character");
                    continue;
                }
                codePoint = character.codePointAt(0);
                if (codePoint >= PRIVATE_USE_START && codePoint <= PRIVATE_USE_END) {
                    used[codePoint - PRIVATE_USE_START] = true;
                }
            }
            String texture = section.getString("texture", "font/" + entry.id() + ".png");
            if (texture != null) {
                texture = texture.trim().replace('\\', '/');
                while (texture.startsWith("/")) {
                    texture = texture.substring(1);
                }
                if (!texture.contains("/")) {
                    texture = "font/" + texture;
                }
            }
            if (texture == null || texture.isBlank()) {
                texture = "font/" + entry.id() + ".png";
            }
            int ascent = Math.max(-256, Math.min(512, section.getInt("ascent", 8)));
            int height = Math.max(1, Math.min(512, section.getInt("height", 8)));
            String value = new String(Character.toChars(codePoint));
            loaded.put(entry.id(), new GlyphDefinition(entry.id(), value, texture, ascent, height));
        }

        Map<String, GlyphDefinition> byId = Collections.unmodifiableMap(loaded);
        snapshot = new Snapshot(byId, List.copyOf(byId.values()), List.copyOf(byId.keySet()));
        active = this;

        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        logger().info("Loaded " + loaded.size() + " glyph(s) in " + elapsedMs + " ms");
    }

    public GlyphDefinition get(String id) {
        return snapshot.byId.get(id == null ? "" : id.toLowerCase(Locale.ROOT));
    }

    public List<GlyphDefinition> all() {
        return snapshot.all;
    }

    public List<String> ids() {
        return snapshot.ids;
    }

    /**
     * Replaces every {@code :glyph_id:} token with a custom font tag.
     */
    public String render(String raw) {
        return render(snapshot, raw);
    }

    private static String render(Snapshot snapshot, String raw) {
        if (raw == null || raw.isEmpty() || snapshot.all.isEmpty() || raw.indexOf(':') < 0) {
            return raw;
        }
        String result = raw;
        for (GlyphDefinition glyph : snapshot.all) {
            String token = ":" + glyph.id() + ":";
            if (result.contains(token)) {
                result = result.replace(token, FONT_TAG_OPEN + glyph.character() + FONT_TAG_CLOSE);
            }
        }
        return result;
    }

    /**
     * Renders glyph tokens using the currently active registry.
     */
    public static String apply(String raw) {
        GlyphRegistry registry = active;
        return registry == null ? raw : render(registry.snapshot, raw);
    }

    /**
     * Returns the font-tagged glyph string, or the original id if unknown.
     */
    public static String glyph(String id) {
        GlyphRegistry registry = active;
        if (registry == null || id == null) {
            return "";
        }
        GlyphDefinition glyph = registry.get(id);
        if (glyph == null) {
            return "";
        }
        return FONT_TAG_OPEN + glyph.character() + FONT_TAG_CLOSE;
    }

    private Logger logger() {
        return plugin.getLogger();
    }

    private record ParsedGlyph(String id, ConfigurationSection section, String file) {
    }

    private record Snapshot(
            Map<String, GlyphDefinition> byId,
            List<GlyphDefinition> all,
            List<String> ids
    ) {
        static Snapshot empty() {
            return new Snapshot(Map.of(), List.of(), List.of());
        }
    }
}
