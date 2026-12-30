package io.fytchj.darksnow.core.items;

import io.fytchj.darksnow.core.abilities.AbilityDefinition;
import io.fytchj.darksnow.core.recipes.RecipeDefinition;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;

/**
 * Immutable item definition loaded from {@code items/*.yml}.
 */
public record DarkSnowItem(
        String id,
        Material material,
        String displayName,
        List<String> lore,
        NamespacedKey itemModel,
        Integer customModelData,
        List<Float> customModelDataFloats,
        List<String> customModelDataStrings,
        List<Boolean> customModelDataFlags,
        List<String> customModelDataColors,
        boolean unbreakable,
        Integer durability,
        Integer maxStackSize,
        String rarity,
        NamespacedKey tooltipStyle,
        Boolean glintOverride,
        boolean hideTooltip,
        boolean fireResistant,
        boolean glider,
        Integer enchantable,
        String dyeColor,
        SkullSpec skull,
        FoodSpec food,
        TrimSpec trim,
        Map<Enchantment, Integer> enchantments,
        Set<ItemFlag> flags,
        List<AttributeSpec> attributes,
        ArmorSpec armor,
        EquipmentSpec equipment,
        Map<String, Object> placeholders,
        List<AbilityDefinition> abilities,
        String script,
        List<RecipeDefinition> recipes
) {

    public DarkSnowItem {
        lore = List.copyOf(lore);
        customModelDataFloats = List.copyOf(customModelDataFloats);
        customModelDataStrings = List.copyOf(customModelDataStrings);
        customModelDataFlags = List.copyOf(customModelDataFlags);
        customModelDataColors = List.copyOf(customModelDataColors);
        enchantments = Map.copyOf(enchantments);
        flags = Set.copyOf(flags);
        attributes = List.copyOf(attributes);
        placeholders = Map.copyOf(placeholders);
        abilities = List.copyOf(abilities);
        recipes = List.copyOf(recipes);
    }
}
