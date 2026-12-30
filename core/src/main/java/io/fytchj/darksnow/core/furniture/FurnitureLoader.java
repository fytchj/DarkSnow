package io.fytchj.darksnow.core.furniture;

import io.fytchj.darksnow.core.blocks.BlockRegistry;
import io.fytchj.darksnow.core.items.ItemRegistry;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Parses furniture definitions from {@code furniture/**}{@code /*.yml}.
 */
public final class FurnitureLoader {

    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_-]+");

    private final Plugin plugin;
    private final ItemRegistry items;
    private final BlockRegistry blocks;

    public FurnitureLoader(Plugin plugin, ItemRegistry items, BlockRegistry blocks) {
        this.plugin = plugin;
        this.items = items;
        this.blocks = blocks;
    }

    public Map<String, FurnitureDefinition> load() {
        List<ParsedFurniture> parsed = new ArrayList<>();
        File directory = new File(plugin.getDataFolder(), "furniture");
        if (!directory.isDirectory()) {
            return Map.of();
        }
        List<File> files;
        try (Stream<Path> stream = Files.walk(directory.toPath(), 3)) {
            files = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".yml"))
                    .sorted()
                    .map(Path::toFile)
                    .toList();
        } catch (IOException exception) {
            logger().severe("Cannot scan furniture folder: " + exception.getMessage());
            return Map.of();
        }
        for (File file : files) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            for (String rawId : yaml.getKeys(false)) {
                String id = rawId.toLowerCase(Locale.ROOT);
                if (!VALID_ID.matcher(id).matches()) {
                    logger().warning("Skipping furniture with invalid id '" + rawId + "' in " + file.getName());
                    continue;
                }
                ConfigurationSection section = yaml.getConfigurationSection(rawId);
                if (section == null) {
                    logger().warning("Skipping furniture '" + id + "': expected a YAML section");
                    continue;
                }
                parsed.add(new ParsedFurniture(id, section, file.getName(), file));
            }
        }
        parsed.sort(Comparator.comparing(ParsedFurniture::id));

        Map<String, FurnitureDefinition> furniture = new LinkedHashMap<>();
        for (ParsedFurniture entry : parsed) {
            String id = entry.id();
            if (furniture.containsKey(id)) {
                logger().warning("Duplicate furniture id '" + id + "' in " + entry.file() + ", keeping the first one");
                continue;
            }
            if (items != null && items.get(id).isPresent()) {
                logger().warning("Furniture '" + id + "' collides with item id '" + id + "', skipping");
                continue;
            }
            if (blocks != null && blocks.get(id).isPresent()) {
                logger().warning("Furniture '" + id + "' collides with block id '" + id + "', skipping");
                continue;
            }
            furniture.put(id, parse(id, entry.section()));
        }
        return furniture;
    }

    private FurnitureDefinition parse(String id, ConfigurationSection section) {
        String materialName = section.getString("material", "PAPER");
        Material material = Material.matchMaterial(materialName == null ? "PAPER"
                : materialName.trim().toUpperCase(Locale.ROOT));
        if (material == null || !material.isItem()) {
            logger().warning("Furniture '" + id + "': unknown material '" + materialName + "', using PAPER");
            material = Material.PAPER;
        }
        String itemModelRaw = section.getString("item-model");
        NamespacedKey itemModel = itemModelRaw == null || itemModelRaw.isBlank()
                ? new NamespacedKey("darksnow", id)
                : NamespacedKey.fromString(itemModelRaw.trim().toLowerCase(Locale.ROOT));
        if (itemModel == null) {
            itemModel = new NamespacedKey("darksnow", id);
        }
        ConfigurationSection hitbox = section.getConfigurationSection("hitbox");
        float hitboxWidth = (float) clamp(hitbox != null
                ? hitbox.getDouble("width", section.getDouble("hitbox-width", 1.0))
                : section.getDouble("hitbox-width", 1.0), 0.1, 8.0);
        float hitboxHeight = (float) clamp(hitbox != null
                ? hitbox.getDouble("height", section.getDouble("hitbox-height", 1.0))
                : section.getDouble("hitbox-height", 1.0), 0.1, 8.0);
        boolean sit = section.getBoolean("sit", false);
        float seatHeight = (float) clamp(section.getDouble("seat-height", 0.5), -1.0, 4.0);
        String gui = section.getString("gui");
        if (gui != null && gui.isBlank()) {
            gui = null;
        }
        String transform = section.getString("transform", "fixed");
        if (transform == null || transform.isBlank()) {
            transform = "fixed";
        }
        return new FurnitureDefinition(
                id,
                section.getString("display-name", id),
                section.getStringList("lore"),
                material,
                itemModel,
                hitboxWidth,
                hitboxHeight,
                sit,
                seatHeight,
                gui == null ? null : gui.trim().toLowerCase(Locale.ROOT),
                transform.trim().toLowerCase(Locale.ROOT),
                section.getStringList("actions")
        );
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private Logger logger() {
        return plugin.getLogger();
    }

    private record ParsedFurniture(String id, ConfigurationSection section, String file, File source) {
    }
}
