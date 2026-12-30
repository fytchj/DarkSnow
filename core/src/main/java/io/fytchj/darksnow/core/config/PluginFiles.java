package io.fytchj.darksnow.core.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Creates and maintains the clean directory layout inside
 * {@code plugins/DarkSnow/}.
 *
 * <pre>
 * plugins/DarkSnow/
 * ├── config.yml
 * ├── resourcepack.zip     generated resource pack (with embedded shaders)
 * ├── items/               item definitions
 * ├── blocks/              custom block definitions
 * ├── furniture/           custom furniture definitions
 * ├── glyphs/              custom font glyph definitions
 * ├── guis/                GUI definitions
 * ├── scripts/
 * │   ├── abilities/       active/passive ability scripts
 * │   └── lib/             reusable functions
 * ├── pack/                resource pack sources
 * │   ├── textures/item/
 * │   ├── textures/block/
 * │   ├── textures/furniture/
 * │   ├── textures/font/
 * │   ├── textures/entity/equipment/humanoid/
 * │   ├── textures/entity/equipment/humanoid_leggings/
 * │   ├── models/item/
 * │   ├── models/block/
 * │   ├── font/
 * │   └── sounds/
 * ├── lang/                messages
 * └── cache/               generated data (safe to delete)
 * </pre>
 */
public final class PluginFiles {

    /**
     * Bump when bundled demo resources (Frostmourne item/script/model/textures)
     * change. On the next startup the bundled copies are refreshed, while
     * user-created files are never overwritten.
     */
    private static final int RESOURCE_VERSION = 7;
    private static final String RESOURCE_MARKER = "cache/resources.version";

    private static final List<String> DIRECTORIES = List.of(
            "items",
            "blocks",
            "furniture",
            "glyphs",
            "guis",
            "scripts/abilities",
            "scripts/lib",
            "lang",
            "cache",
            "pack/textures/item",
            "pack/textures/block",
            "pack/textures/furniture",
            "pack/textures/font",
            "pack/textures/entity/equipment/humanoid",
            "pack/textures/entity/equipment/humanoid_leggings",
            "pack/models/item",
            "pack/models/block",
            "pack/font",
            "pack/sounds"
    );

    private static final List<String> LEGACY_FILES = List.of(
            "campfires.yml",
            "shaders.yml"
    );

    private static final List<String> LEGACY_DIRECTORIES = List.of(
            "talents",
            "campfires",
            "data",
            "pack-output",
            "shaderpack-output"
    );

    private static final List<String> LEGACY_SHADER_KEYS = List.of(
            "shadows",
            "clouds",
            "shadow-distance-chunks",
            "shadow-map-resolution",
            "shadow-samples",
            "saturation",
            "contrast",
            "exposure",
            "godrays",
            "tint",
            "tint-amount",
            "tint-lift"
    );

    private static final List<String> DEFAULT_RESOURCES = List.of(
            "lang/ru.yml",
            "lang/en.yml",
            "items/example.yml",
            "items/awakened_lichblade.yml",
            "blocks/example.yml",
            "furniture/example.yml",
            "glyphs/example.yml",
            "guis/example.yml",
            "scripts/awakened_lichblade.ds",
            "scripts/example_denizen.yml",
            "pack/models/item/awakened_lichblade.json",
            "pack/textures/item/lichblade.png",
            "pack/textures/item/lichblade_eyes.png",
            "pack/textures/item/lichblade_eyes.png.mcmeta",
            "pack/textures/item/lichblade_edge.png",
            "pack/textures/item/lichblade_edge.png.mcmeta",
            "pack/textures/item/lichblade_skull.png",
            "pack/textures/item/lichblade_aura.png",
            "pack/textures/item/lichblade_aura.png.mcmeta",
            "pack/textures/block/frost_ore.png",
            "pack/textures/furniture/frost_chair.png",
            "pack/textures/furniture/frost_table.png",
            "pack/textures/font/example.png"
    );

    /**
     * Bundled demo resources that are refreshed when {@link #RESOURCE_VERSION}
     * changes. These are examples, not user configuration.
     */
    private static final List<String> REFRESHABLE_RESOURCES = List.of(
            "items/awakened_lichblade.yml",
            "scripts/awakened_lichblade.ds",
            "scripts/example_denizen.yml",
            "pack/models/item/awakened_lichblade.json",
            "pack/textures/item/lichblade.png",
            "pack/textures/item/lichblade_eyes.png",
            "pack/textures/item/lichblade_eyes.png.mcmeta",
            "pack/textures/item/lichblade_edge.png",
            "pack/textures/item/lichblade_edge.png.mcmeta",
            "pack/textures/item/lichblade_skull.png",
            "pack/textures/item/lichblade_aura.png",
            "pack/textures/item/lichblade_aura.png.mcmeta"
    );

    private PluginFiles() {
    }

    public static void ensureLayout(Plugin plugin) {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.isDirectory() && !dataFolder.mkdirs()) {
            plugin.getLogger().severe("Cannot create data folder: " + dataFolder.getAbsolutePath());
            return;
        }

        for (String path : DIRECTORIES) {
            File directory = new File(dataFolder, path);
            if (!directory.isDirectory() && !directory.mkdirs()) {
                plugin.getLogger().warning("Cannot create directory: " + directory.getAbsolutePath());
            }
        }

        migrateConfig(plugin, dataFolder);
        migrateLegacyLayout(plugin, dataFolder);

        for (String resource : DEFAULT_RESOURCES) {
            saveIfMissing(plugin, resource);
        }

        refreshDemoResources(plugin, dataFolder);
    }

    /**
     * Merges newly introduced config keys into an existing config.yml, moves
     * legacy shaders.yml world settings into the {@code shaders:} section,
     * resets the old pack output path and removes sections of deleted features.
     */
    private static void migrateConfig(Plugin plugin, File dataFolder) {
        FileConfiguration config = plugin.getConfig();
        boolean changed = false;

        try (InputStream stream = plugin.getResource("config.yml")) {
            if (stream != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8));
                changed |= copyMissing(config, defaults, "");
            }
        } catch (IOException exception) {
            plugin.getLogger().warning("Cannot read bundled config.yml defaults: " + exception.getMessage());
        }

        File legacyShaders = new File(dataFolder, "shaders.yml");
        if (legacyShaders.isFile()) {
            YamlConfiguration old = YamlConfiguration.loadConfiguration(legacyShaders);
            ConfigurationSection world = old.getConfigurationSection("world");
            if (world != null) {
                for (String key : LEGACY_SHADER_KEYS) {
                    if (world.contains(key)) {
                        config.set("shaders." + key, world.get(key));
                        changed = true;
                    }
                }
            }
        }

        String output = config.getString("resource-pack.generation.output");
        if (output != null && output.contains("pack-output")) {
            config.set("resource-pack.generation.output", "resourcepack.zip");
            changed = true;
        }

        if (config.contains("client")) {
            config.set("client", null);
            changed = true;
        }

        if (changed) {
            plugin.saveConfig();
        }
    }

    private static boolean copyMissing(ConfigurationSection target, ConfigurationSection defaults, String path) {
        boolean changed = false;
        // Use getKeys(false): contains()/get() also consult inherited defaults,
        // which would hide keys missing from the file on disk.
        java.util.Set<String> ownKeys = target.getKeys(false);
        for (String key : defaults.getKeys(false)) {
            String childPath = path.isEmpty() ? key : path + "." + key;
            ConfigurationSection defaultSection = defaults.getConfigurationSection(key);
            if (defaultSection != null) {
                ConfigurationSection targetSection = ownKeys.contains(key)
                        ? target.getConfigurationSection(key)
                        : null;
                if (targetSection == null) {
                    targetSection = target.createSection(key);
                    changed = true;
                }
                changed |= copyMissing(targetSection, defaultSection, childPath);
            } else if (!ownKeys.contains(key)) {
                target.set(key, defaults.get(key));
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Removes files and directories left over from removed features
     * (campfires, talents, client bridge profile and old shader/pack outputs).
     * Legacy global state is moved into cache before deleting {@code data/}.
     */
    private static void migrateLegacyLayout(Plugin plugin, File dataFolder) {
        Path root = dataFolder.toPath();
        Path legacyState = root.resolve("data/global_state.yml");
        Path cacheState = root.resolve("cache/global_state.yml");
        if (Files.isRegularFile(legacyState) && !Files.exists(cacheState)) {
            try {
                Files.createDirectories(cacheState.getParent());
                Files.move(legacyState, cacheState, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException exception) {
                plugin.getLogger().warning("Cannot migrate legacy global_state.yml: " + exception.getMessage());
            }
        }

        for (String name : LEGACY_FILES) {
            Path file = root.resolve(name);
            if (Files.isRegularFile(file)) {
                try {
                    Files.deleteIfExists(file);
                    plugin.getLogger().info("Removed legacy file: " + name);
                } catch (IOException exception) {
                    plugin.getLogger().warning("Cannot remove legacy file " + name + ": " + exception.getMessage());
                }
            }
        }

        for (String name : LEGACY_DIRECTORIES) {
            Path directory = root.resolve(name);
            if (Files.isDirectory(directory)) {
                try {
                    deleteRecursively(directory);
                    plugin.getLogger().info("Removed legacy directory: " + name + "/");
                } catch (IOException exception) {
                    plugin.getLogger().warning("Cannot remove legacy directory " + name + ": " + exception.getMessage());
                }
            }
        }
    }

    private static void deleteRecursively(Path path) throws IOException {
        try (Stream<Path> stream = Files.walk(path)) {
            List<Path> paths = stream.sorted(Comparator.reverseOrder()).toList();
            for (Path entry : paths) {
                Files.deleteIfExists(entry);
            }
        }
    }

    private static void refreshDemoResources(Plugin plugin, File dataFolder) {
        File marker = new File(dataFolder, RESOURCE_MARKER);
        int currentVersion = 0;
        if (marker.isFile()) {
            try {
                currentVersion = Integer.parseInt(Files.readString(marker.toPath(), StandardCharsets.UTF_8).trim());
            } catch (IOException | NumberFormatException exception) {
                currentVersion = 0;
            }
        }
        if (currentVersion >= RESOURCE_VERSION) {
            return;
        }

        boolean savedAll = true;
        for (String resource : REFRESHABLE_RESOURCES) {
            try {
                plugin.saveResource(resource, true);
            } catch (IllegalArgumentException exception) {
                savedAll = false;
                plugin.getLogger().warning("Bundled resource is missing: " + resource);
            }
        }
        if (savedAll) {
            try {
                Files.writeString(marker.toPath(), Integer.toString(RESOURCE_VERSION), StandardCharsets.UTF_8);
            } catch (IOException exception) {
                plugin.getLogger().warning("Cannot write resource version marker: " + exception.getMessage());
            }
        }
    }

    private static void saveIfMissing(Plugin plugin, String resource) {
        if (!new File(plugin.getDataFolder(), resource).exists()) {
            plugin.saveResource(resource, false);
        }
    }
}
