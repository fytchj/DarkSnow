package io.fytchj.darksnow.core.recipes;

import io.fytchj.darksnow.core.items.DarkSnowItem;
import io.fytchj.darksnow.core.items.ItemKeys;
import io.fytchj.darksnow.core.items.ItemRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.BlastingRecipe;
import org.bukkit.inventory.CampfireRecipe;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.SmithingTransformRecipe;
import org.bukkit.inventory.SmokingRecipe;
import org.bukkit.inventory.StonecuttingRecipe;
import org.bukkit.plugin.Plugin;

/**
 * Registers and reloads custom crafting/cooking/smithing recipes declared in
 * item files. Recipes are keyed as {@code darksnow:<item>_<recipe>} so reloads
 * replace them cleanly without touching vanilla recipes.
 */
public final class RecipeService {

    private final Plugin plugin;
    private final List<NamespacedKey> registered = new ArrayList<>();

    public RecipeService(Plugin plugin) {
        this.plugin = plugin;
    }

    public synchronized void reload(ItemRegistry items) {
        unregisterAll();

        int loaded = 0;
        int failed = 0;
        for (DarkSnowItem item : items.all()) {
            for (RecipeDefinition definition : item.recipes()) {
                NamespacedKey key = new NamespacedKey(ItemKeys.NAMESPACE, definition.key());
                try {
                    Recipe recipe = build(item, definition, key, items);
                    if (recipe == null) {
                        failed++;
                        continue;
                    }
                    if (plugin.getServer().addRecipe(recipe)) {
                        registered.add(key);
                        loaded++;
                    } else {
                        failed++;
                        plugin.getLogger().warning("Recipe '" + key + "' could not be registered");
                    }
                } catch (RuntimeException exception) {
                    failed++;
                    plugin.getLogger().warning("Recipe '" + key + "' in item '" + item.id()
                            + "' failed: " + exception.getMessage());
                }
            }
        }
        if (loaded > 0 || failed > 0) {
            plugin.getLogger().info("Registered " + loaded + " custom recipe(s)"
                    + (failed > 0 ? " (" + failed + " failed)" : ""));
        }
    }

    public synchronized void unregisterAll() {
        for (NamespacedKey key : registered) {
            plugin.getServer().removeRecipe(key);
        }
        registered.clear();
    }

    private Recipe build(DarkSnowItem item, RecipeDefinition definition, NamespacedKey key, ItemRegistry items) {
        ItemStack result = items.create(item.id());
        result.setAmount(definition.amount());

        return switch (definition.kind()) {
            case SHAPED -> {
                ShapedRecipe recipe = new ShapedRecipe(key, result);
                recipe.shape(definition.shape().toArray(String[]::new));
                for (Character symbol : shapeSymbols(definition.shape())) {
                    String ingredient = definition.ingredients().get(symbol);
                    if (ingredient == null) {
                        throw new IllegalArgumentException("No ingredient for shape symbol '" + symbol + "'");
                    }
                    recipe.setIngredient(symbol, ingredient(ingredient, items));
                }
                yield recipe;
            }
            case SHAPELESS -> {
                ShapelessRecipe recipe = new ShapelessRecipe(key, result);
                for (String ingredient : definition.shapeless()) {
                    recipe.addIngredient(ingredient(ingredient, items));
                }
                yield recipe;
            }
            case FURNACE -> new FurnaceRecipe(key, result, ingredient(definition.input(), items),
                    definition.experience(), definition.cookTime());
            case BLASTING -> new BlastingRecipe(key, result, ingredient(definition.input(), items),
                    definition.experience(), definition.cookTime());
            case SMOKING -> new SmokingRecipe(key, result, ingredient(definition.input(), items),
                    definition.experience(), definition.cookTime());
            case CAMPFIRE -> new CampfireRecipe(key, result, ingredient(definition.input(), items),
                    definition.experience(), definition.cookTime());
            case STONECUTTING -> {
                RecipeChoice choice = ingredient(definition.input(), items);
                if (choice instanceof RecipeChoice.MaterialChoice material) {
                    Material single = material.getChoices().size() == 1 ? material.getChoices().get(0) : null;
                    if (single != null) {
                        StonecuttingRecipe recipe = new StonecuttingRecipe(key, result, single);
                        if (!definition.group().isBlank()) recipe.setGroup(definition.group());
                        yield recipe;
                    }
                }
                yield new StonecuttingRecipe(key, result, choice);
            }
            case SMITHING -> new SmithingTransformRecipe(key, result,
                    ingredient(definition.template(), items),
                    ingredient(definition.base(), items),
                    ingredient(definition.addition(), items));
        };
    }

    private static List<Character> shapeSymbols(List<String> shape) {
        List<Character> symbols = new ArrayList<>();
        for (String row : shape) {
            for (int i = 0; i < row.length(); i++) {
                char symbol = row.charAt(i);
                if (symbol != ' ' && !symbols.contains(symbol)) {
                    symbols.add(symbol);
                }
            }
        }
        return symbols;
    }

    private RecipeChoice ingredient(String raw, ItemRegistry items) {
        String value = raw == null ? "" : raw.trim();
        String normalized = value.toLowerCase(Locale.ROOT);
        if (normalized.startsWith(ItemKeys.NAMESPACE + ":")) {
            normalized = normalized.substring(ItemKeys.NAMESPACE.length() + 1);
        }
        if (items.get(normalized).isPresent()) {
            ItemStack stack = items.create(normalized);
            stack.setAmount(1);
            return new RecipeChoice.ExactChoice(stack);
        }
        Material material = Material.matchMaterial(value);
        if (material == null) {
            material = Material.matchMaterial(value.toUpperCase(Locale.ROOT));
        }
        if (material == null || material.isAir() || !material.isItem()) {
            throw new IllegalArgumentException("Unknown ingredient '" + raw + "'");
        }
        return new RecipeChoice.MaterialChoice(material);
    }
}
