package io.fytchj.darksnow.core.blocks;

import io.fytchj.darksnow.core.glyphs.GlyphRegistry;
import io.fytchj.darksnow.core.hooks.PapiHook;
import io.fytchj.darksnow.core.items.ItemKeys;
import io.fytchj.darksnow.core.items.ItemRegistry;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Owns custom block definitions, their note-block states and placed block
 * markers stored in chunk persistent data.
 */
public final class BlockRegistry {

    private static final String CHUNK_KEY_PREFIX = "block_";
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final Plugin plugin;
    private final PapiHook papi;
    private final PapiHook defaultPapi;
    private volatile Snapshot snapshot = Snapshot.empty();

    public BlockRegistry(Plugin plugin, PapiHook papi) {
        this.plugin = plugin;
        this.papi = papi;
        this.defaultPapi = papi;
    }

    public void reload(ItemRegistry items) {
        long started = System.nanoTime();
        Map<String, CustomBlock> loaded = new BlockLoader(plugin, items).load();
        Map<String, ItemStack> prototypes = new LinkedHashMap<>();
        Map<Integer, CustomBlock> byState = new LinkedHashMap<>();
        for (CustomBlock block : loaded.values()) {
            try {
                prototypes.put(block.id(), buildItem(block, null, null));
                byState.put(block.stateIndex(), block);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Skipping block '" + block.id()
                        + "': cannot build item: " + exception.getMessage());
            }
        }
        Map<String, CustomBlock> blocks = new LinkedHashMap<>();
        Map<Integer, CustomBlock> states = new LinkedHashMap<>();
        for (Map.Entry<String, ItemStack> entry : prototypes.entrySet()) {
            CustomBlock block = loaded.get(entry.getKey());
            blocks.put(entry.getKey(), block);
            states.put(block.stateIndex(), block);
        }
        Map<String, CustomBlock> byId = Collections.unmodifiableMap(blocks);
        snapshot = new Snapshot(
                byId,
                Collections.unmodifiableMap(prototypes),
                Collections.unmodifiableMap(states),
                List.copyOf(byId.values()),
                List.copyOf(byId.keySet())
        );
        resyncLoadedBlocks();
        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        plugin.getLogger().info("Loaded " + byId.size() + " custom block(s) in " + elapsedMs + " ms");
        if (byState.size() != byId.size()) {
            plugin.getLogger().fine("Some custom block states were skipped");
        }
    }

    public Optional<CustomBlock> get(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(snapshot.byId.get(id.toLowerCase(Locale.ROOT)));
    }

    public Collection<CustomBlock> all() {
        return snapshot.all;
    }

    public List<String> ids() {
        return snapshot.ids;
    }

    public ItemStack create(String id) {
        ItemStack prototype = snapshot.prototypes.get(id == null ? "" : id.toLowerCase(Locale.ROOT));
        if (prototype == null) {
            throw new IllegalArgumentException("Unknown custom block id: " + id);
        }
        return prototype.clone();
    }

    public ItemStack create(String id, Player player) {
        String key = id == null ? "" : id.toLowerCase(Locale.ROOT);
        CustomBlock block = snapshot.byId.get(key);
        if (block == null) {
            throw new IllegalArgumentException("Unknown custom block id: " + id);
        }
        if (player != null && defaultPapi != null && defaultPapi.available() && hasPlaceholders(block)) {
            return buildItem(block, player, defaultPapi);
        }
        return snapshot.prototypes.get(key).clone();
    }

    public String displayName(String id) {
        CustomBlock block = snapshot.byId.get(id == null ? "" : id.toLowerCase(Locale.ROOT));
        return block == null ? id : block.displayName();
    }

    private static boolean hasPlaceholders(CustomBlock block) {
        if (block.displayName() != null && block.displayName().indexOf('%') >= 0) {
            return true;
        }
        for (String line : block.lore()) {
            if (line.indexOf('%') >= 0) {
                return true;
            }
        }
        return false;
    }

    private ItemStack buildItem(CustomBlock block, Player player, PapiHook resolver) {
        ItemStack stack = new ItemStack(Material.NOTE_BLOCK);
        ItemMeta meta = stack.getItemMeta();
        String name = resolve(resolver, player, block.displayName());
        if (name != null && !name.isBlank()) {
            meta.displayName(noItalic(MINI_MESSAGE.deserialize(GlyphRegistry.apply(name))));
        }
        if (!block.lore().isEmpty()) {
            meta.lore(block.lore().stream()
                    .map(line -> noItalic(MINI_MESSAGE.deserialize(
                            GlyphRegistry.apply(resolve(resolver, player, line)))))
                    .toList());
        }
        meta.setItemModel(block.itemModel());
        meta.getPersistentDataContainer().set(ItemKeys.BLOCK_ID, PersistentDataType.STRING, block.id());
        stack.setItemMeta(meta);
        return stack;
    }

    private static String resolve(PapiHook resolver, Player player, String text) {
        if (resolver == null || player == null || text == null) {
            return text;
        }
        return resolver.resolve(player, text);
    }

    private static Component noItalic(Component component) {
        return component.decoration(TextDecoration.ITALIC, false);
    }

    // ---- placed blocks ----

    public String idAt(Block block) {
        if (block == null) {
            return null;
        }
        NamespacedKey key = key(block);
        return block.getChunk().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    public CustomBlock definitionAt(Block block) {
        String id = idAt(block);
        return id == null ? null : snapshot.byId.get(id);
    }

    public void place(Block block, CustomBlock definition) {
        if (block == null || definition == null) {
            return;
        }
        NoteBlockStates.apply(block, definition.stateIndex());
        setAt(block, definition.id());
    }

    public void setAt(Block block, String id) {
        NamespacedKey key = key(block);
        block.getChunk().getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
    }

    public void removeAt(Block block) {
        if (block == null) {
            return;
        }
        block.getChunk().getPersistentDataContainer().remove(key(block));
    }

    private static NamespacedKey key(Block block) {
        int localX = block.getX() & 15;
        int localZ = block.getZ() & 15;
        return new NamespacedKey(ItemKeys.NAMESPACE,
                CHUNK_KEY_PREFIX + localX + "_" + block.getY() + "_" + localZ);
    }

    /**
     * Re-applies the visual note-block state for all tracked blocks in a chunk.
     * The authoritative block id lives in chunk PDC, so note-block state index
     * changes between restarts/reloads never break placed custom blocks.
     */
    public void resync(Chunk chunk) {
        if (chunk == null || !chunk.isLoaded()) {
            return;
        }
        PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        List<NamespacedKey> keys = pdc.getKeys().stream()
                .filter(key -> ItemKeys.NAMESPACE.equals(key.getNamespace()))
                .filter(key -> key.getKey().startsWith(CHUNK_KEY_PREFIX))
                .toList();
        for (NamespacedKey key : keys) {
            String id = pdc.get(key, PersistentDataType.STRING);
            if (id == null) {
                continue;
            }
            int[] coords = parseCoordinates(key.getKey());
            if (coords == null) {
                pdc.remove(key);
                continue;
            }
            Block block = chunk.getBlock(coords[0], coords[1], coords[2]);
            CustomBlock definition = snapshot.byId.get(id.toLowerCase(Locale.ROOT));
            if (definition == null) {
                // The definition was removed from config: stop tracking it.
                pdc.remove(key);
                continue;
            }
            if (block.getType() != Material.NOTE_BLOCK) {
                // A player or another plugin changed the block type: drop stale marker.
                pdc.remove(key);
                continue;
            }
            NoteBlockStates.apply(block, definition.stateIndex());
        }
    }

    public void resyncLoadedBlocks() {
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                resync(chunk);
            }
        }
    }

    private static int[] parseCoordinates(String key) {
        if (!key.startsWith(CHUNK_KEY_PREFIX)) {
            return null;
        }
        String[] parts = key.substring(CHUNK_KEY_PREFIX.length()).split("_");
        if (parts.length != 3) {
            return null;
        }
        try {
            int x = Integer.parseInt(parts[0]);
            int y = Integer.parseInt(parts[1]);
            int z = Integer.parseInt(parts[2]);
            if (x < 0 || x > 15 || z < 0 || z > 15) {
                return null;
            }
            return new int[]{x, y, z};
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private record Snapshot(
            Map<String, CustomBlock> byId,
            Map<String, ItemStack> prototypes,
            Map<Integer, CustomBlock> byState,
            List<CustomBlock> all,
            List<String> ids
    ) {
        static Snapshot empty() {
            return new Snapshot(Map.of(), Map.of(), Map.of(), List.of(), List.of());
        }
    }
}
