package io.fytchj.darksnow.core.pack;

import io.fytchj.darksnow.core.blocks.CustomBlock;
import io.fytchj.darksnow.core.blocks.NoteBlockStates;
import io.fytchj.darksnow.core.client.ShaderPackService;
import io.fytchj.darksnow.core.config.DarkConfig;
import io.fytchj.darksnow.core.furniture.FurnitureDefinition;
import io.fytchj.darksnow.core.glyphs.GlyphDefinition;
import io.fytchj.darksnow.core.items.DarkSnowItem;
import io.fytchj.darksnow.core.items.EquipmentSpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;

/**
 * Builds a resource pack from {@code pack/} sources and loaded definitions.
 *
 * <p>Source layout (inside {@code plugins/DarkSnow/pack/}):</p>
 * <pre>
 * textures/item/&lt;id&gt;.png
 * textures/block/&lt;id&gt;.png
 * textures/furniture/&lt;id&gt;.png
 * textures/font/&lt;id&gt;.png
 * textures/entity/equipment/humanoid/&lt;id&gt;.png
 * textures/entity/equipment/humanoid_leggings/&lt;id&gt;.png
 * models/item/&lt;id&gt;.json
 * models/block/&lt;id&gt;.json
 * items/&lt;id&gt;.json
 * equipment/&lt;id&gt;.json
 * font/, sounds/, assets/, pack.mcmeta
 * </pre>
 *
 * <p>Generated files never overwrite files supplied by the user.</p>
 */
public final class PackBuilder {

    private static final String NAMESPACE = "darksnow";

    public record Result(int itemModels, int equipmentModels, int blockModels,
                         int furnitureModels, int glyphs, long size,
                         byte[] sha1Bytes, String sha1, Path zip) {
    }

    private PackBuilder() {
    }

    public static Result build(Plugin plugin,
                               Collection<DarkSnowItem> items,
                               Collection<CustomBlock> blocks,
                               Collection<FurnitureDefinition> furniture,
                               Collection<GlyphDefinition> glyphs,
                               Path dataFolder,
                               Path output,
                               DarkConfig config) throws IOException {
        Path root = dataFolder.resolve("cache/pack-build");
        try {
            deleteRecursively(root);
            Files.createDirectories(root);

            Path source = dataFolder.resolve("pack");

            writePackMeta(plugin, root, source, config.packDescription(), config.packFormat());

            copyTree(source.resolve("textures"), root.resolve("assets/" + NAMESPACE + "/textures"));
            copyTree(source.resolve("models"), root.resolve("assets/" + NAMESPACE + "/models"));
            copyTree(source.resolve("items"), root.resolve("assets/" + NAMESPACE + "/items"));
            copyTree(source.resolve("equipment"), root.resolve("assets/" + NAMESPACE + "/equipment"));
            copyTree(source.resolve("font"), root.resolve("assets/" + NAMESPACE + "/font"));
            copyTree(source.resolve("sounds"), root.resolve("assets/" + NAMESPACE + "/sounds"));
            copyFile(source.resolve("sounds.json"), root.resolve("assets/" + NAMESPACE + "/sounds.json"));
            // User overrides for any namespace, including minecraft.
            copyTree(source.resolve("assets"), root.resolve("assets"));
            // Optional user overrides for the embedded world shader pack.
            if (config.shadersEnabled()) {
                copyTree(source.resolve("shaders"), root.resolve("shaders"));
            }

            int itemModels = 0;
            int equipmentModels = 0;
            for (DarkSnowItem item : items) {
                if (item.itemModel() != null && writeItemModel(plugin, root, item.itemModel())) {
                    itemModels++;
                }
                EquipmentSpec equipment = item.equipment();
                if (equipment != null && equipment.model() != null) {
                    if (writeEquipmentModel(plugin, root, equipment)) {
                        equipmentModels++;
                    }
                }
            }

            int blockModels = 0;
            List<CustomBlock> blockList = List.copyOf(blocks);
            for (CustomBlock block : blockList) {
                if (writeBlock(plugin, root, block)) {
                    blockModels++;
                }
            }
            if (!blockList.isEmpty()) {
                writeNoteBlockStates(plugin, root, blockList);
            }

            int furnitureModels = 0;
            for (FurnitureDefinition definition : furniture) {
                if (writeFurniture(plugin, root, definition)) {
                    furnitureModels++;
                }
            }

            int glyphCount = writeGlyphs(plugin, root, glyphs);

            // World shaders are embedded straight into the resource pack and can
            // be switched off in config.yml (shaders.enabled: false).
            int shaderFiles = ShaderPackService.applyTo(plugin, config, root);
            if (shaderFiles > 0) {
                plugin.getLogger().info("Embedded world shader pack: " + shaderFiles + " file(s)");
            }

            Files.createDirectories(output.toAbsolutePath().getParent());
            zip(root, output);

            byte[] hash = sha1(output);
            String sha1 = HexFormat.of().formatHex(hash);
            long size = Files.size(output);
            return new Result(itemModels, equipmentModels, blockModels, furnitureModels,
                    glyphCount, size, hash, sha1, output);
        } finally {
            try {
                deleteRecursively(root);
            } catch (IOException exception) {
                plugin.getLogger().warning("Could not clean pack build directory: " + exception.getMessage());
            }
        }
    }

    private static void writePackMeta(Plugin plugin, Path root, Path source, String description, int format)
            throws IOException {
        Path override = source.resolve("pack.mcmeta");
        if (Files.isRegularFile(override)) {
            Files.copy(override, root.resolve("pack.mcmeta"), StandardCopyOption.REPLACE_EXISTING);
            return;
        }

        String json = """
                {
                  "pack": {
                    "pack_format": %d,
                    "description": "%s"
                  }
                }
                """.formatted(format, escapeJson(description));
        Files.writeString(root.resolve("pack.mcmeta"), json, StandardCharsets.UTF_8);
    }

    private static boolean writeItemModel(Plugin plugin, Path root, NamespacedKey key) throws IOException {
        String namespace = key.getNamespace();
        String name = key.getKey();
        if (!NAMESPACE.equals(namespace)) {
            warnForeignNamespace(plugin, "item model", key);
            return false;
        }

        Path definition = root.resolve("assets/" + namespace + "/items/" + name + ".json");
        if (!Files.exists(definition)) {
            String json = """
                    {
                      "model": {
                        "type": "minecraft:model",
                        "model": "%s:item/%s"
                      }
                    }
                    """.formatted(namespace, name);
            write(definition, json);
        }

        Path model = root.resolve("assets/" + namespace + "/models/item/" + name + ".json");
        boolean generatedModel = false;
        if (!Files.exists(model)) {
            String json = """
                    {
                      "parent": "minecraft:item/generated",
                      "textures": {
                        "layer0": "%s:item/%s"
                      }
                    }
                    """.formatted(namespace, name);
            write(model, json);
            generatedModel = true;
        }

        if (generatedModel) {
            Path texture = root.resolve("assets/" + namespace + "/textures/item/" + name + ".png");
            if (!Files.isRegularFile(texture)) {
                plugin.getLogger().warning("Resource pack: missing item texture " + texturePath(namespace, name));
            }
        }
        return true;
    }

    private static boolean writeBlock(Plugin plugin, Path root, CustomBlock block) throws IOException {
        NamespacedKey itemKey = block.itemModel();
        String itemNamespace = itemKey.getNamespace();
        String itemName = itemKey.getKey();
        if (NAMESPACE.equals(itemNamespace)) {
            Path definition = root.resolve("assets/" + itemNamespace + "/items/" + itemName + ".json");
            if (!Files.exists(definition)) {
                String json = """
                        {
                          "model": {
                            "type": "minecraft:model",
                            "model": "%s"
                          }
                        }
                        """.formatted(block.model());
                write(definition, json);
            }
        } else {
            warnForeignNamespace(plugin, "block item model", itemKey);
        }

        NamespacedKey modelKey = block.model();
        if (!NAMESPACE.equals(modelKey.getNamespace())) {
            warnForeignNamespace(plugin, "block model", modelKey);
            return true;
        }
        Path model = root.resolve("assets/" + modelKey.getNamespace() + "/models/" + modelKey.getKey() + ".json");
        if (!Files.exists(model)) {
            String json = """
                    {
                      "parent": "minecraft:block/cube_all",
                      "textures": {
                        "all": "%s:block/%s"
                      }
                    }
                    """.formatted(NAMESPACE, block.id());
            write(model, json);
            Path texture = root.resolve("assets/" + NAMESPACE + "/textures/block/" + block.id() + ".png");
            if (!Files.isRegularFile(texture)) {
                plugin.getLogger().warning("Resource pack: missing block texture textures/block/"
                        + block.id() + ".png");
            }
        }
        return true;
    }

    private static void writeNoteBlockStates(Plugin plugin, Path root, List<CustomBlock> blocks)
            throws IOException {
        Path target = root.resolve("assets/minecraft/blockstates/note_block.json");
        if (Files.exists(target)) {
            plugin.getLogger().warning("Resource pack: assets/minecraft/blockstates/note_block.json "
                    + "is user-supplied; custom block states were not added to it");
            return;
        }
        Map<String, String> customStates = new HashMap<>();
        for (CustomBlock block : blocks) {
            customStates.put(block.stateKey(), block.model().toString());
        }
        StringBuilder json = new StringBuilder(64 * 1024);
        json.append("{\n  \"variants\": {\n");
        boolean first = true;
        for (int instrument = 0; instrument < NoteBlockStates.INSTRUMENTS.size(); instrument++) {
            for (int note = 0; note < NoteBlockStates.NOTES; note++) {
                for (boolean powered : new boolean[]{false, true}) {
                    String stateKey = NoteBlockStates.vanillaStateKey(instrument, note, powered);
                    String model = customStates.getOrDefault(stateKey, "minecraft:block/note_block");
                    if (!first) {
                        json.append(",\n");
                    }
                    first = false;
                    json.append("    \"").append(stateKey).append("\": { \"model\": \"")
                            .append(model).append("\" }");
                }
            }
        }
        json.append("\n  }\n}\n");
        write(target, json.toString());
    }

    private static boolean writeFurniture(Plugin plugin, Path root, FurnitureDefinition definition)
            throws IOException {
        NamespacedKey key = definition.itemModel();
        String namespace = key.getNamespace();
        String name = key.getKey();
        if (!NAMESPACE.equals(namespace)) {
            warnForeignNamespace(plugin, "furniture item model", key);
            return false;
        }
        Path itemDefinition = root.resolve("assets/" + namespace + "/items/" + name + ".json");
        if (!Files.exists(itemDefinition)) {
            String json = """
                    {
                      "model": {
                        "type": "minecraft:model",
                        "model": "%s:item/%s"
                      }
                    }
                    """.formatted(namespace, name);
            write(itemDefinition, json);
        }
        Path model = root.resolve("assets/" + namespace + "/models/item/" + name + ".json");
        if (!Files.exists(model)) {
            boolean furnitureTexture = Files.isRegularFile(
                    root.resolve("assets/" + namespace + "/textures/furniture/" + name + ".png"));
            String texture = furnitureTexture
                    ? namespace + ":furniture/" + name
                    : namespace + ":item/" + name;
            String json = """
                    {
                      "parent": "minecraft:item/generated",
                      "textures": {
                        "layer0": "%s"
                      }
                    }
                    """.formatted(texture);
            write(model, json);
            Path resolved = furnitureTexture
                    ? root.resolve("assets/" + namespace + "/textures/furniture/" + name + ".png")
                    : root.resolve("assets/" + namespace + "/textures/item/" + name + ".png");
            if (!Files.isRegularFile(resolved)) {
                plugin.getLogger().warning("Resource pack: missing furniture texture textures/item/"
                        + name + ".png or textures/furniture/" + name + ".png");
            }
        }
        return true;
    }

    private static int writeGlyphs(Plugin plugin, Path root, Collection<GlyphDefinition> glyphs)
            throws IOException {
        if (glyphs == null || glyphs.isEmpty()) {
            return 0;
        }
        Path fontFile = root.resolve("assets/" + NAMESPACE + "/font/default.json");
        if (Files.exists(fontFile)) {
            plugin.getLogger().warning("Resource pack: assets/darksnow/font/default.json "
                    + "is user-supplied; glyph providers were not generated");
            return 0;
        }
        StringBuilder json = new StringBuilder();
        json.append("{\n  \"providers\": [\n");
        boolean first = true;
        int count = 0;
        for (GlyphDefinition glyph : glyphs) {
            Path texture = root.resolve("assets/" + NAMESPACE + "/textures/" + glyph.texture());
            if (!Files.isRegularFile(texture)) {
                plugin.getLogger().warning("Resource pack: missing glyph texture textures/"
                        + glyph.texture() + " for glyph '" + glyph.id() + "'");
            }
            if (!first) {
                json.append(",\n");
            }
            first = false;
            json.append("    {\"type\": \"bitmap\", \"file\": \"").append(NAMESPACE).append(':')
                    .append(glyph.texture()).append("\", \"ascent\": ").append(glyph.ascent())
                    .append(", \"height\": ").append(glyph.height()).append(", \"chars\": [\"")
                    .append(unicodeEscapes(glyph.character())).append("\"]}");
            count++;
        }
        json.append("\n  ]\n}\n");
        write(fontFile, json.toString());
        return count;
    }

    private static String unicodeEscapes(String value) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            result.append(String.format("\\u%04X", (int) value.charAt(i)));
        }
        return result.toString();
    }

    private static boolean writeEquipmentModel(Plugin plugin, Path root, EquipmentSpec equipment) throws IOException {
        EquipmentSlot slot = equipment.slot();
        String layer = switch (slot) {
            case HEAD, CHEST, FEET -> "humanoid";
            case LEGS -> "humanoid_leggings";
            default -> null;
        };
        if (layer == null) {
            plugin.getLogger().warning("Resource pack: unsupported equipment slot " + slot
                    + " for model " + equipment.model());
            return false;
        }

        NamespacedKey key = equipment.model();
        String namespace = key.getNamespace();
        String name = key.getKey();
        if (!NAMESPACE.equals(namespace)) {
            warnForeignNamespace(plugin, "equipment model", key);
            return false;
        }

        Path definition = root.resolve("assets/" + namespace + "/equipment/" + name + ".json");
        if (!Files.exists(definition)) {
            String json = """
                    {
                      "layers": {
                        "%s": [
                          {
                            "texture": "%s:%s"
                          }
                        ]
                      }
                    }
                    """.formatted(layer, namespace, name);
            write(definition, json);
        }

        Path texture = root.resolve("assets/" + namespace + "/textures/entity/equipment/"
                + layer + "/" + name + ".png");
        if (!Files.isRegularFile(texture)) {
            plugin.getLogger().warning("Resource pack: missing equipment texture "
                    + "textures/entity/equipment/" + layer + "/" + name + ".png");
        }
        return true;
    }

    private static void write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static void copyTree(Path source, Path target) throws IOException {
        if (!Files.isDirectory(source)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(source)) {
            List<Path> paths = stream.toList();
            for (Path path : paths) {
                Path destination = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void copyFile(Path source, Path target) throws IOException {
        if (!Files.isRegularFile(source)) {
            return;
        }
        Files.createDirectories(target.getParent());
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void zip(Path root, Path output) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(output), StandardCharsets.UTF_8)) {
            List<Path> files;
            try (Stream<Path> stream = Files.walk(root)) {
                files = stream.filter(Files::isRegularFile).sorted().toList();
            }
            for (Path file : files) {
                String name = root.relativize(file).toString().replace('\\', '/');
                ZipEntry entry = new ZipEntry(name);
                // Fixed timestamp: identical content must produce an identical SHA-1.
                entry.setTimeLocal(LocalDateTime.of(1980, 1, 1, 0, 0));
                zip.putNextEntry(entry);
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
    }

    public static byte[] sha1(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            try (var input = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            return digest.digest();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-1 is not available", exception);
        }
    }

    private static void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(path)) {
            stream.sorted(Comparator.reverseOrder()).forEach(file -> {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException exception) {
                    throw new UncheckedIOException(exception);
                }
            });
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }
    }

    private static String texturePath(String namespace, String name) {
        return "textures/item/" + name + ".png (namespace " + namespace + ")";
    }

    private static void warnForeignNamespace(Plugin plugin, String what, NamespacedKey key) {
        plugin.getLogger().warning("Resource pack: " + what + " '" + key + "' is outside namespace '"
                + NAMESPACE + "'; put the generated file into pack/assets/ manually");
    }

    private static String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}
