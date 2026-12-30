package io.fytchj.darksnow.core.blocks;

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
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Parses custom block definitions from {@code blocks/**}{@code /*.yml}.
 */
public final class BlockLoader {

    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_-]+");

    private final Plugin plugin;
    private final ItemRegistry items;

    public BlockLoader(Plugin plugin, ItemRegistry items) {
        this.plugin = plugin;
        this.items = items;
    }

    public Map<String, CustomBlock> load() {
        List<ParsedBlock> parsed = new ArrayList<>();
        File directory = new File(plugin.getDataFolder(), "blocks");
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
            logger().severe("Cannot scan blocks folder: " + exception.getMessage());
            return Map.of();
        }
        for (File file : files) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            for (String rawId : yaml.getKeys(false)) {
                String id = rawId.toLowerCase(Locale.ROOT);
                if (!VALID_ID.matcher(id).matches()) {
                    logger().warning("Skipping block with invalid id '" + rawId + "' in " + file.getName());
                    continue;
                }
                ConfigurationSection section = yaml.getConfigurationSection(rawId);
                if (section == null) {
                    logger().warning("Skipping block '" + id + "': expected a YAML section");
                    continue;
                }
                parsed.add(new ParsedBlock(id, section, file.getName()));
            }
        }
        parsed.sort(Comparator.comparing(ParsedBlock::id));

        Map<String, CustomBlock> blocks = new LinkedHashMap<>();
        int nextState = 0;
        for (ParsedBlock entry : parsed) {
            String id = entry.id();
            if (blocks.containsKey(id)) {
                logger().warning("Duplicate block id '" + id + "' in " + entry.file() + ", keeping the first one");
                continue;
            }
            if (items != null && items.get(id).isPresent()) {
                logger().warning("Block '" + id + "' collides with item id '" + id + "', skipping block");
                continue;
            }
            if (nextState >= NoteBlockStates.MAX_BLOCKS) {
                logger().warning("Block '" + id + "' skipped: note-block state limit ("
                        + NoteBlockStates.MAX_BLOCKS + ") reached");
                continue;
            }
            blocks.put(id, parse(id, entry.section(), nextState++));
        }
        return blocks;
    }

    private CustomBlock parse(String id, ConfigurationSection section, int stateIndex) {
        String displayName = section.getString("display-name", id);
        List<String> lore = section.getStringList("lore");
        double hardness = Math.max(0.0, section.getDouble("hardness", 0.8));
        String drop = section.getString("drop", "self");
        if (drop == null || drop.isBlank()) {
            drop = "self";
        }
        int dropAmount = Math.max(1, Math.min(64, section.getInt("drop-amount", 1)));

        NamespacedKey itemModel = parseKey(section.getString("item-model"),
                new NamespacedKey("darksnow", id));
        NamespacedKey model = parseKey(section.getString("model"),
                new NamespacedKey("darksnow", "block/" + id));

        return new CustomBlock(
                id,
                displayName,
                lore,
                hardness,
                drop.trim(),
                dropAmount,
                itemModel,
                model,
                stateIndex,
                NoteBlockStates.stateKey(stateIndex),
                section.getStringList("actions")
        );
    }

    private NamespacedKey parseKey(String raw, NamespacedKey fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        NamespacedKey key = NamespacedKey.fromString(raw.trim().toLowerCase(Locale.ROOT));
        return key == null ? fallback : key;
    }

    private Logger logger() {
        return plugin.getLogger();
    }

    private record ParsedBlock(String id, ConfigurationSection section, String file) {
    }
}
