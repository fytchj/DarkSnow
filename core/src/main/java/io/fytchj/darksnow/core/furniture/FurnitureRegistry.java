package io.fytchj.darksnow.core.furniture;

import io.fytchj.darksnow.core.blocks.BlockRegistry;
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
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Holds loaded furniture definitions and builds placement/display items.
 */
public final class FurnitureRegistry {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final Plugin plugin;
    private final PapiHook papi;
    private volatile Snapshot snapshot = Snapshot.empty();

    public FurnitureRegistry(Plugin plugin, PapiHook papi) {
        this.plugin = plugin;
        this.papi = papi;
    }

    public void reload(ItemRegistry items, BlockRegistry blocks) {
        long started = System.nanoTime();
        Map<String, FurnitureDefinition> loaded = new FurnitureLoader(plugin, items, blocks).load();
        Map<String, ItemStack> prototypes = new LinkedHashMap<>();
        Map<String, FurnitureDefinition> definitions = new LinkedHashMap<>();
        for (FurnitureDefinition definition : loaded.values()) {
            try {
                prototypes.put(definition.id(), buildItem(definition, null, null));
                definitions.put(definition.id(), definition);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Skipping furniture '" + definition.id()
                        + "': cannot build item: " + exception.getMessage());
            }
        }
        Map<String, FurnitureDefinition> byId = Collections.unmodifiableMap(definitions);
        snapshot = new Snapshot(
                byId,
                Collections.unmodifiableMap(prototypes),
                List.copyOf(byId.values()),
                List.copyOf(byId.keySet())
        );
        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        plugin.getLogger().info("Loaded " + byId.size() + " furniture item(s) in " + elapsedMs + " ms");
    }

    public Optional<FurnitureDefinition> get(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(snapshot.byId.get(id.toLowerCase(Locale.ROOT)));
    }

    public Collection<FurnitureDefinition> all() {
        return snapshot.all;
    }

    public List<String> ids() {
        return snapshot.ids;
    }

    public ItemStack create(String id) {
        ItemStack prototype = snapshot.prototypes.get(id == null ? "" : id.toLowerCase(Locale.ROOT));
        if (prototype == null) {
            throw new IllegalArgumentException("Unknown furniture id: " + id);
        }
        return prototype.clone();
    }

    public ItemStack create(String id, Player player) {
        String key = id == null ? "" : id.toLowerCase(Locale.ROOT);
        FurnitureDefinition definition = snapshot.byId.get(key);
        if (definition == null) {
            throw new IllegalArgumentException("Unknown furniture id: " + id);
        }
        if (player != null && papi != null && papi.available() && hasPlaceholders(definition)) {
            return buildItem(definition, player, papi);
        }
        return snapshot.prototypes.get(key).clone();
    }

    public String displayName(String id) {
        FurnitureDefinition definition = snapshot.byId.get(id == null ? "" : id.toLowerCase(Locale.ROOT));
        return definition == null ? id : definition.displayName();
    }

    /**
     * @return furniture id stored on an Interaction/ItemDisplay entity, or {@code null}
     */
    public String idOf(Entity entity) {
        if (entity == null) {
            return null;
        }
        return entity.getPersistentDataContainer().get(ItemKeys.FURNITURE_ID, PersistentDataType.STRING);
    }

    private static boolean hasPlaceholders(FurnitureDefinition definition) {
        if (definition.displayName() != null && definition.displayName().indexOf('%') >= 0) {
            return true;
        }
        for (String line : definition.lore()) {
            if (line.indexOf('%') >= 0) {
                return true;
            }
        }
        return false;
    }

    private ItemStack buildItem(FurnitureDefinition definition, Player player, PapiHook resolver) {
        ItemStack stack = new ItemStack(definition.material());
        ItemMeta meta = stack.getItemMeta();
        String name = resolve(resolver, player, definition.displayName());
        if (name != null && !name.isBlank()) {
            meta.displayName(noItalic(MINI_MESSAGE.deserialize(GlyphRegistry.apply(name))));
        }
        if (!definition.lore().isEmpty()) {
            meta.lore(definition.lore().stream()
                    .map(line -> noItalic(MINI_MESSAGE.deserialize(
                            GlyphRegistry.apply(resolve(resolver, player, line)))))
                    .toList());
        }
        meta.setItemModel(definition.itemModel());
        meta.getPersistentDataContainer().set(ItemKeys.FURNITURE_ID, PersistentDataType.STRING, definition.id());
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

    private record Snapshot(
            Map<String, FurnitureDefinition> byId,
            Map<String, ItemStack> prototypes,
            List<FurnitureDefinition> all,
            List<String> ids
    ) {
        static Snapshot empty() {
            return new Snapshot(Map.of(), Map.of(), List.of(), List.of());
        }
    }
}
