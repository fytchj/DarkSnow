package io.fytchj.darksnow.core.items;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.Multimap;
import io.fytchj.darksnow.core.glyphs.GlyphRegistry;
import io.fytchj.darksnow.core.hooks.PapiHook;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemRarity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.inventory.meta.components.FoodComponent;
import org.bukkit.inventory.meta.components.UseCooldownComponent;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.entity.Player;

/**
 * Builds fresh {@link ItemStack}s from {@link DarkSnowItem} definitions.
 */
public final class ItemBuilder {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private ItemBuilder() {
    }

    public static ItemStack build(DarkSnowItem item) {
        return build(item, null, null);
    }

    public static ItemStack build(DarkSnowItem item, Player player, PapiHook papi) {
        ItemStack stack = new ItemStack(item.material());
        ItemMeta meta = stack.getItemMeta();

        if (item.displayName() != null && !item.displayName().isBlank()) {
            meta.displayName(noItalic(MINI_MESSAGE.deserialize(
                    GlyphRegistry.apply(resolvePlaceholders(papi, player, item.displayName())))));
        }
        if (!item.lore().isEmpty()) {
            meta.lore(item.lore().stream()
                    .map(line -> noItalic(MINI_MESSAGE.deserialize(
                            GlyphRegistry.apply(resolvePlaceholders(papi, player, line)))))
                    .toList());
        }

        if (item.itemModel() != null) {
            meta.setItemModel(item.itemModel());
        }
        if (item.customModelData() != null) {
            meta.setCustomModelData(item.customModelData());
        }
        if (!item.customModelDataFloats().isEmpty() || !item.customModelDataStrings().isEmpty()
                || !item.customModelDataFlags().isEmpty() || !item.customModelDataColors().isEmpty()) {
            CustomModelDataComponent component = meta.getCustomModelDataComponent();
            if (!item.customModelDataFloats().isEmpty()) component.setFloats(item.customModelDataFloats());
            if (!item.customModelDataStrings().isEmpty()) component.setStrings(item.customModelDataStrings());
            if (!item.customModelDataFlags().isEmpty()) component.setFlags(item.customModelDataFlags());
            if (!item.customModelDataColors().isEmpty()) {
                List<Color> colors = new ArrayList<>();
                for (String raw : item.customModelDataColors()) {
                    Color color = parseColor(raw);
                    if (color != null) colors.add(color);
                }
                if (!colors.isEmpty()) component.setColors(colors);
            }
            meta.setCustomModelDataComponent(component);
        }

        if (item.durability() != null && meta instanceof Damageable damageable) {
            damageable.setMaxDamage(Math.max(1, item.durability()));
            damageable.setDamage(0);
        }
        if (item.maxStackSize() != null) {
            meta.setMaxStackSize(item.maxStackSize());
        }
        if (item.rarity() != null) {
            try {
                meta.setRarity(ItemRarity.valueOf(item.rarity()));
            } catch (IllegalArgumentException ignored) {
                // Unknown rarity: leave vanilla default.
            }
        }
        if (item.tooltipStyle() != null) {
            meta.setTooltipStyle(item.tooltipStyle());
        }
        if (item.glintOverride() != null) {
            meta.setEnchantmentGlintOverride(item.glintOverride());
        }
        if (item.hideTooltip()) {
            meta.setHideTooltip(true);
        }
        if (item.fireResistant()) {
            meta.setFireResistant(true);
        }
        if (item.glider()) {
            meta.setGlider(true);
        }
        if (item.enchantable() != null) {
            meta.setEnchantable(item.enchantable());
        }
        if (item.dyeColor() != null && meta instanceof LeatherArmorMeta leather) {
            Color color = parseColor(item.dyeColor());
            if (color != null) {
                leather.setColor(color);
            }
        }
        applySkull(meta, item.skull());
        applyFood(meta, item.food());
        applyTrim(meta, item.trim());

        for (Map.Entry<Enchantment, Integer> entry : item.enchantments().entrySet()) {
            meta.addEnchant(entry.getKey(), entry.getValue(), true);
        }
        if (!item.flags().isEmpty()) {
            meta.addItemFlags(item.flags().toArray(ItemFlag[]::new));
        }
        if (item.unbreakable()) {
            meta.setUnbreakable(true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        }

        applyAttributes(meta, item);
        applyEquipment(meta, item);

        meta.getPersistentDataContainer().set(ItemKeys.ITEM_ID, PersistentDataType.STRING, item.id());

        stack.setItemMeta(meta);
        return stack;
    }

    private static void applyAttributes(ItemMeta meta, DarkSnowItem item) {
        List<AttributeSpec> attributes = item.attributes();
        ArmorSpec armor = item.armor();
        if (attributes.isEmpty() && armor == null) {
            return;
        }

        Multimap<Attribute, AttributeModifier> modifiers = ArrayListMultimap.create();
        EquipmentSlotGroup armorSlot = item.equipment() == null
                ? EquipmentSlotGroup.ARMOR
                : item.equipment().slot().getGroup();

        if (armor != null && armor.durability() != null && meta instanceof Damageable damageable) {
            damageable.setMaxDamage(armor.durability());
        }

        if (armor != null) {
            if (armor.defense() != 0.0) {
                modifiers.put(Attribute.ARMOR, modifier(item, "armor", armor.defense(), armorSlot));
            }
            if (armor.toughness() != 0.0) {
                modifiers.put(Attribute.ARMOR_TOUGHNESS, modifier(item, "toughness", armor.toughness(), armorSlot));
            }
            if (armor.knockbackResistance() != 0.0) {
                modifiers.put(Attribute.KNOCKBACK_RESISTANCE,
                        modifier(item, "knockback_resistance", armor.knockbackResistance(), armorSlot));
            }
        }

        for (AttributeSpec spec : attributes) {
            modifiers.put(spec.attribute(), modifier(
                    item,
                    spec.attribute().getKey().getKey(),
                    spec.amount(),
                    spec.slotGroup()
            ));
        }

        meta.setAttributeModifiers(modifiers);
    }

    private static AttributeModifier modifier(DarkSnowItem item,
                                              String suffix,
                                              double amount,
                                              EquipmentSlotGroup slotGroup) {
        NamespacedKey key = new NamespacedKey(ItemKeys.NAMESPACE, item.id() + "_" + suffix);
        return new AttributeModifier(key, amount, AttributeModifier.Operation.ADD_NUMBER, slotGroup);
    }

    private static void applyEquipment(ItemMeta meta, DarkSnowItem item) {
        EquipmentSpec equipment = item.equipment();
        if (equipment == null) {
            return;
        }

        // getEquippable() creates an empty component when none is set (e.g. vanilla armor).
        EquippableComponent component = meta.getEquippable();
        component.setSlot(equipment.slot());
        if (equipment.model() != null) {
            component.setModel(equipment.model());
        }
        component.setDamageOnHurt(equipment.damageOnHurt());
        meta.setEquippable(component);
    }

    private static void applySkull(ItemMeta meta, SkullSpec skull) {
        if (skull == null || !(meta instanceof SkullMeta skullMeta)) {
            return;
        }
        if (skull.texture() != null) {
            PlayerProfile profile = Bukkit.createProfile(
                    UUID.nameUUIDFromBytes(("DarkSnow:" + skull.texture()).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    skull.owner() == null ? "DarkSnow" : skull.owner());
            profile.setProperty(new ProfileProperty("textures", skull.texture(), ""));
            skullMeta.setPlayerProfile(profile);
        } else if (skull.owner() != null) {
            skullMeta.setOwner(skull.owner());
        }
    }

    private static void applyFood(ItemMeta meta, FoodSpec food) {
        if (food == null) {
            return;
        }
        FoodComponent component = meta.getFood();
        component.setNutrition(food.nutrition());
        component.setSaturation(food.saturation());
        component.setCanAlwaysEat(food.canAlwaysEat());
        meta.setFood(component);
        if (food.useCooldownSeconds() > 0f) {
            UseCooldownComponent cooldown = meta.getUseCooldown();
            cooldown.setCooldownSeconds(food.useCooldownSeconds());
            meta.setUseCooldown(cooldown);
        }
    }

    private static void applyTrim(ItemMeta meta, TrimSpec trim) {
        if (trim == null || !(meta instanceof ArmorMeta armorMeta)) {
            return;
        }
        TrimPattern pattern = trimPattern(trim.pattern());
        TrimMaterial material = trimMaterial(trim.material());
        if (pattern != null && material != null) {
            armorMeta.setTrim(new ArmorTrim(material, pattern));
        }
    }

    private static TrimPattern trimPattern(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT).replace("minecraft:", "")) {
            case "bolt" -> TrimPattern.BOLT;
            case "coast" -> TrimPattern.COAST;
            case "dune" -> TrimPattern.DUNE;
            case "eye" -> TrimPattern.EYE;
            case "flow" -> TrimPattern.FLOW;
            case "host" -> TrimPattern.HOST;
            case "raiser" -> TrimPattern.RAISER;
            case "rib" -> TrimPattern.RIB;
            case "sentry" -> TrimPattern.SENTRY;
            case "shaper" -> TrimPattern.SHAPER;
            case "silence" -> TrimPattern.SILENCE;
            case "snout" -> TrimPattern.SNOUT;
            case "spire" -> TrimPattern.SPIRE;
            case "tide" -> TrimPattern.TIDE;
            case "vex" -> TrimPattern.VEX;
            case "ward" -> TrimPattern.WARD;
            case "wayfinder" -> TrimPattern.WAYFINDER;
            case "wild" -> TrimPattern.WILD;
            default -> null;
        };
    }

    private static TrimMaterial trimMaterial(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT).replace("minecraft:", "")) {
            case "amethyst" -> TrimMaterial.AMETHYST;
            case "copper" -> TrimMaterial.COPPER;
            case "diamond" -> TrimMaterial.DIAMOND;
            case "emerald" -> TrimMaterial.EMERALD;
            case "gold", "golden" -> TrimMaterial.GOLD;
            case "iron" -> TrimMaterial.IRON;
            case "lapis", "lapis_lazuli" -> TrimMaterial.LAPIS;
            case "netherite" -> TrimMaterial.NETHERITE;
            case "quartz" -> TrimMaterial.QUARTZ;
            case "redstone" -> TrimMaterial.REDSTONE;
            case "resin" -> TrimMaterial.RESIN;
            default -> null;
        };
    }

    private static Color parseColor(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("#")) {
            value = value.substring(1);
        } else if (value.startsWith("0x")) {
            value = value.substring(2);
        }
        if (value.matches("[0-9a-f]{6}")) {
            int rgb = Integer.parseInt(value, 16);
            return Color.fromRGB(rgb);
        }
        return switch (value) {
            case "black" -> Color.BLACK;
            case "blue" -> Color.BLUE;
            case "dark_blue" -> Color.fromRGB(0x0000AA);
            case "green", "dark_green" -> Color.fromRGB(0x00AA00);
            case "aqua", "cyan" -> Color.AQUA;
            case "dark_aqua" -> Color.fromRGB(0x00AAAA);
            case "red", "dark_red" -> Color.fromRGB(0xAA0000);
            case "purple", "dark_purple" -> Color.fromRGB(0xAA00AA);
            case "yellow" -> Color.YELLOW;
            case "gray", "grey", "dark_gray" -> Color.fromRGB(0x555555);
            case "gold", "orange" -> Color.fromRGB(0xFFAA00);
            case "white" -> Color.WHITE;
            case "lime" -> Color.LIME;
            case "pink" -> Color.FUCHSIA;
            default -> null;
        };
    }

    private static Component noItalic(Component component) {
        return Component.empty()
                .decoration(TextDecoration.ITALIC, false)
                .append(component);
    }

    private static String resolvePlaceholders(PapiHook papi, Player player, String text) {
        return papi == null ? text : papi.resolve(player, text);
    }
}