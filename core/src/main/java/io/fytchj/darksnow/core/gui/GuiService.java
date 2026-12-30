package io.fytchj.darksnow.core.gui;

import io.fytchj.darksnow.core.blocks.BlockRegistry;
import io.fytchj.darksnow.core.furniture.FurnitureRegistry;
import io.fytchj.darksnow.core.glyphs.GlyphRegistry;
import io.fytchj.darksnow.core.hooks.PapiHook;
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
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

/**
 * Loads GUI definitions and opens built inventories.
 */
public final class GuiService {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final Plugin plugin;
    private final ItemRegistry items;
    private final BlockRegistry blocks;
    private final FurnitureRegistry furniture;
    private final PapiHook papi;
    private volatile Snapshot snapshot = Snapshot.empty();

    public GuiService(Plugin plugin, ItemRegistry items, BlockRegistry blocks,
                      FurnitureRegistry furniture, PapiHook papi) {
        this.plugin = plugin;
        this.items = items;
        this.blocks = blocks;
        this.furniture = furniture;
        this.papi = papi;
    }

    public void reload() {
        long started = System.nanoTime();
        Map<String, GuiDefinition> loaded = new GuiLoader(plugin).load();
        snapshot = new Snapshot(
                Collections.unmodifiableMap(new LinkedHashMap<>(loaded)),
                List.copyOf(loaded.values()),
                List.copyOf(loaded.keySet())
        );
        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        plugin.getLogger().info("Loaded " + loaded.size() + " GUI(s) in " + elapsedMs + " ms");
    }

    public Optional<GuiDefinition> get(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(snapshot.byId.get(id.toLowerCase(Locale.ROOT)));
    }

    public boolean exists(String id) {
        return get(id).isPresent();
    }

    public Collection<GuiDefinition> all() {
        return snapshot.all;
    }

    public List<String> ids() {
        return snapshot.ids;
    }

    public boolean open(Player player, String id) {
        GuiDefinition definition = get(id).orElse(null);
        if (definition == null) {
            return false;
        }
        GuiHolder holder = new GuiHolder(definition.id());
        String title = process(player, definition.title());
        Inventory inventory = Bukkit.createInventory(holder, definition.size(),
                MINI_MESSAGE.deserialize(title));
        holder.setInventory(inventory);
        if (definition.fill() != null) {
            ItemStack filler = buildItem(definition.fill(), player);
            for (int slot = 0; slot < definition.size(); slot++) {
                inventory.setItem(slot, filler.clone());
            }
        }
        for (GuiSlot slot : definition.slots().values()) {
            inventory.setItem(slot.slot(), buildItem(slot.item(), player));
        }
        player.openInventory(inventory);
        return true;
    }

    private ItemStack buildItem(GuiItem item, Player player) {
        ItemStack stack = null;
        if (item.itemId() != null) {
            stack = createReferenced(item.itemId(), player);
        }
        if (stack == null) {
            Material material = item.material() == null ? Material.PAPER : item.material();
            stack = new ItemStack(material);
        }
        stack.setAmount(Math.max(1, Math.min(64, item.amount())));

        boolean overrides = item.displayName() != null || !item.lore().isEmpty()
                || item.itemModel() != null || item.customModelData() != null;
        if (overrides) {
            ItemMeta meta = stack.getItemMeta();
            if (item.displayName() != null) {
                meta.displayName(noItalic(MINI_MESSAGE.deserialize(
                        process(player, item.displayName()))));
            }
            if (!item.lore().isEmpty()) {
                meta.lore(item.lore().stream()
                        .map(line -> noItalic(MINI_MESSAGE.deserialize(process(player, line))))
                        .toList());
            }
            if (item.itemModel() != null) {
                meta.setItemModel(item.itemModel());
            }
            if (item.customModelData() != null) {
                meta.setCustomModelData(item.customModelData());
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack createReferenced(String id, Player player) {
        try {
            if (items.get(id).isPresent()) {
                return items.create(id, player);
            }
            if (blocks.get(id).isPresent()) {
                return blocks.create(id, player);
            }
            if (furniture.get(id).isPresent()) {
                return furniture.create(id, player);
            }
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("GUI item '" + id + "' could not be built: " + exception.getMessage());
        }
        plugin.getLogger().warning("GUI references unknown item/block/furniture '" + id + "'");
        return null;
    }

    private String process(Player player, String text) {
        if (text == null) {
            return "";
        }
        String result = text.replace("%player%", player.getName());
        if (papi != null) {
            result = papi.resolve(player, result);
        }
        return GlyphRegistry.apply(result);
    }

    private static Component noItalic(Component component) {
        return component.decoration(TextDecoration.ITALIC, false);
    }

    private record Snapshot(
            Map<String, GuiDefinition> byId,
            List<GuiDefinition> all,
            List<String> ids
    ) {
        static Snapshot empty() {
            return new Snapshot(Map.of(), List.of(), List.of());
        }
    }
}
