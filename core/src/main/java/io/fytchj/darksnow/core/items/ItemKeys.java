package io.fytchj.darksnow.core.items;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * Keys used in item persistent data.
 */
public final class ItemKeys {

    public static final String NAMESPACE = "darksnow";
    public static final NamespacedKey ITEM_ID = new NamespacedKey(NAMESPACE, "item_id");
    public static final NamespacedKey BLOCK_ID = new NamespacedKey(NAMESPACE, "block_id");
    public static final NamespacedKey FURNITURE_ID = new NamespacedKey(NAMESPACE, "furniture_id");

    private ItemKeys() {
    }

    /**
     * @return custom DarkSnow id stored in the stack (item, block or furniture),
     *         or {@code null} for vanilla stacks
     */
    public static String idOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = stack.getItemMeta();
        var pdc = meta.getPersistentDataContainer();
        String id = pdc.get(ITEM_ID, PersistentDataType.STRING);
        if (id != null) {
            return id;
        }
        id = pdc.get(BLOCK_ID, PersistentDataType.STRING);
        if (id != null) {
            return id;
        }
        return pdc.get(FURNITURE_ID, PersistentDataType.STRING);
    }

    public static String blockIdOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer().get(BLOCK_ID, PersistentDataType.STRING);
    }

    public static String furnitureIdOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer().get(FURNITURE_ID, PersistentDataType.STRING);
    }
}
