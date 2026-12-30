package io.fytchj.darksnow.core.gui;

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
 * Parses GUI definitions from {@code guis/**}{@code /*.yml}.
 */
public final class GuiLoader {

    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_-]+");

    private final Plugin plugin;

    public GuiLoader(Plugin plugin) {
        this.plugin = plugin;
    }

    public Map<String, GuiDefinition> load() {
        List<ParsedGui> parsed = new ArrayList<>();
        File directory = new File(plugin.getDataFolder(), "guis");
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
            logger().severe("Cannot scan guis folder: " + exception.getMessage());
            return Map.of();
        }
        for (File file : files) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            for (String rawId : yaml.getKeys(false)) {
                String id = rawId.toLowerCase(Locale.ROOT);
                if (!VALID_ID.matcher(id).matches()) {
                    logger().warning("Skipping GUI with invalid id '" + rawId + "' in " + file.getName());
                    continue;
                }
                ConfigurationSection section = yaml.getConfigurationSection(rawId);
                if (section == null) {
                    logger().warning("Skipping GUI '" + id + "': expected a YAML section");
                    continue;
                }
                parsed.add(new ParsedGui(id, section, file.getName()));
            }
        }
        parsed.sort(Comparator.comparing(ParsedGui::id));

        Map<String, GuiDefinition> guis = new LinkedHashMap<>();
        for (ParsedGui entry : parsed) {
            if (guis.containsKey(entry.id())) {
                logger().warning("Duplicate GUI id '" + entry.id() + "' in " + entry.file()
                        + ", keeping the first one");
                continue;
            }
            try {
                guis.put(entry.id(), parse(entry.id(), entry.section(), entry.file()));
            } catch (RuntimeException exception) {
                logger().warning("Failed to load GUI '" + entry.id() + "': " + exception.getMessage());
            }
        }
        return guis;
    }

    private GuiDefinition parse(String id, ConfigurationSection section, String file) {
        int rows;
        if (section.contains("rows")) {
            rows = section.getInt("rows", 3);
        } else if (section.contains("size")) {
            rows = section.getInt("size", 27) / 9;
        } else {
            rows = 3;
        }
        rows = Math.max(1, Math.min(6, rows));
        String title = section.getString("title", id);
        GuiItem fill = parseItem(section.getConfigurationSection("fill"));
        int size = rows * 9;
        Map<Integer, GuiSlot> slots = new LinkedHashMap<>();
        ConfigurationSection slotsSection = section.getConfigurationSection("slots");
        if (slotsSection != null) {
            for (String rawSlot : slotsSection.getKeys(false)) {
                ConfigurationSection slotSection = slotsSection.getConfigurationSection(rawSlot);
                if (slotSection == null) {
                    logger().warning("GUI '" + id + "': slot '" + rawSlot + "' must be a section");
                    continue;
                }
                GuiItem item = parseItem(slotSection);
                if (item == null) {
                    logger().warning("GUI '" + id + "': slot '" + rawSlot
                            + "' requires material or item");
                    continue;
                }
                List<String> actions = slotSection.getStringList("actions");
                for (int slot : parseSlots(rawSlot, size)) {
                    slots.put(slot, new GuiSlot(slot, item, actions));
                }
            }
        }
        return new GuiDefinition(id, title, rows, fill, slots);
    }

    private GuiItem parseItem(ConfigurationSection section) {
        if (section == null) {
            return null;
        }
        String itemId = section.getString("item");
        if (itemId != null) {
            itemId = itemId.trim().toLowerCase(Locale.ROOT);
            if (itemId.isEmpty()) {
                itemId = null;
            }
        }
        String materialRaw = section.getString("material");
        Material material = null;
        if (materialRaw != null && !materialRaw.isBlank()) {
            material = Material.matchMaterial(materialRaw.trim().toUpperCase(Locale.ROOT));
            if (material == null || !material.isItem()) {
                logger().warning("Unknown GUI material '" + materialRaw + "'");
                material = null;
            }
        }
        if (material == null && itemId == null) {
            return null;
        }
        int amount = Math.max(1, Math.min(64, section.getInt("amount", 1)));
        NamespacedKey itemModel = section.getString("item-model") == null
                ? null
                : NamespacedKey.fromString(section.getString("item-model").trim().toLowerCase(Locale.ROOT));
        Integer customModelData = section.get("custom-model-data") instanceof Number number
                ? number.intValue()
                : null;
        return new GuiItem(
                material,
                amount,
                section.getString("display-name"),
                section.getStringList("lore"),
                itemId,
                itemModel,
                customModelData
        );
    }

    private List<Integer> parseSlots(String raw, int size) {
        List<Integer> result = new ArrayList<>();
        for (String part : raw.split(",")) {
            String token = part.trim();
            if (token.isEmpty()) {
                continue;
            }
            int dash = token.indexOf('-');
            if (dash > 0) {
                try {
                    int from = Integer.parseInt(token.substring(0, dash).trim());
                    int to = Integer.parseInt(token.substring(dash + 1).trim());
                    int step = from <= to ? 1 : -1;
                    for (int slot = from; ; slot += step) {
                        if (slot >= 0 && slot < size) {
                            result.add(slot);
                        }
                        if (slot == to) {
                            break;
                        }
                    }
                } catch (NumberFormatException exception) {
                    logger().warning("Invalid GUI slot range '" + token + "'");
                }
            } else {
                try {
                    int slot = Integer.parseInt(token);
                    if (slot >= 0 && slot < size) {
                        result.add(slot);
                    } else {
                        logger().warning("GUI slot " + slot + " is outside inventory size " + size);
                    }
                } catch (NumberFormatException exception) {
                    logger().warning("Invalid GUI slot '" + token + "'");
                }
            }
        }
        return result;
    }

    private Logger logger() {
        return plugin.getLogger();
    }

    private record ParsedGui(String id, ConfigurationSection section, String file) {
    }
}
