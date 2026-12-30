package io.fytchj.darksnow.core.items;

import io.fytchj.darksnow.core.hooks.PapiHook;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Holds loaded item definitions and creates item stacks from them.
 *
 * <p>Reloads build a new immutable snapshot and swap it atomically, so readers
 * on other threads (for example the async resource pack builder) never see a
 * half-loaded registry.</p>
 */
public final class ItemRegistry {

    private final Plugin plugin;
    private final PapiHook papi;
    private volatile Snapshot snapshot = Snapshot.empty();

    public ItemRegistry(Plugin plugin, PapiHook papi) {
        this.plugin = plugin;
        this.papi = papi;
    }

    public void reload() {
        long started = System.nanoTime();

        Map<String, DarkSnowItem> loaded = new ItemLoader(plugin).load();
        Map<String, ItemStack> built = new LinkedHashMap<>();

        var iterator = loaded.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            try {
                built.put(entry.getKey(), ItemBuilder.build(entry.getValue()));
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Skipping item '" + entry.getKey()
                        + "': cannot build ItemStack: " + exception.getMessage());
                iterator.remove();
            }
        }

        Map<String, DarkSnowItem> itemsCopy = Collections.unmodifiableMap(new LinkedHashMap<>(loaded));
        Map<String, ItemStack> prototypesCopy = Collections.unmodifiableMap(new LinkedHashMap<>(built));
        Snapshot next = new Snapshot(
                itemsCopy,
                prototypesCopy,
                List.copyOf(itemsCopy.values()),
                List.copyOf(itemsCopy.keySet())
        );
        snapshot = next;

        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        plugin.getLogger().info("Loaded " + next.items.size() + " item(s) in " + elapsedMs + " ms");
    }

    public Optional<DarkSnowItem> get(String id) {
        return Optional.ofNullable(snapshot.items.get(id.toLowerCase(Locale.ROOT)));
    }

    /**
     * Returns a fresh copy of the pre-built item stack.
     *
     * <p>Cloning touches server item meta and is intended for the main thread.</p>
     */
    public ItemStack create(String id) {
        ItemStack prototype = snapshot.prototypes.get(id.toLowerCase(Locale.ROOT));
        if (prototype == null) {
            throw new IllegalArgumentException("Unknown item id: " + id);
        }
        return prototype.clone();
    }

    /**
     * Creates an item for a specific player, resolving PlaceholderAPI values in
     * display name and lore. Falls back to the cached prototype when the item
     * text has no placeholders.
     */
    public ItemStack create(String id, Player player) {
        String key = id.toLowerCase(Locale.ROOT);
        DarkSnowItem definition = snapshot.items.get(key);
        if (definition == null) {
            throw new IllegalArgumentException("Unknown item id: " + id);
        }
        if (player != null && papi != null && papi.available() && hasPlaceholders(definition)) {
            return ItemBuilder.build(definition, player, papi);
        }
        return snapshot.prototypes.get(key).clone();
    }

    private static boolean hasPlaceholders(DarkSnowItem item) {
        if (item.displayName() != null && item.displayName().indexOf('%') >= 0) {
            return true;
        }
        for (String line : item.lore()) {
            if (line.indexOf('%') >= 0) {
                return true;
            }
        }
        return false;
    }

    public Collection<DarkSnowItem> all() {
        return snapshot.all;
    }

    public List<String> ids() {
        return snapshot.ids;
    }

    /**
     * @return DarkSnow item id stored in the stack, or {@code null}
     */
    public String idOf(ItemStack stack) {
        return ItemKeys.idOf(stack);
    }

    public boolean isCustom(ItemStack stack) {
        return idOf(stack) != null;
    }

    private record Snapshot(
            Map<String, DarkSnowItem> items,
            Map<String, ItemStack> prototypes,
            List<DarkSnowItem> all,
            List<String> ids
    ) {
        static Snapshot empty() {
            return new Snapshot(Map.of(), Map.of(), List.of(), List.of());
        }
    }
}