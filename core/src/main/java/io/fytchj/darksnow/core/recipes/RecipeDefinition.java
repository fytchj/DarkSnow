package io.fytchj.darksnow.core.recipes;

import java.util.List;
import java.util.Map;

/**
 * Declarative recipe parsed from an item YAML {@code recipes:} section.
 */
public record RecipeDefinition(
        String key,
        Kind kind,
        List<String> shape,
        Map<Character, String> ingredients,
        List<String> shapeless,
        String input,
        String template,
        String base,
        String addition,
        int amount,
        float experience,
        int cookTime,
        String group
) {

    public enum Kind {
        SHAPED,
        SHAPELESS,
        FURNACE,
        BLASTING,
        SMOKING,
        CAMPFIRE,
        STONECUTTING,
        SMITHING
    }

    public RecipeDefinition {
        shape = List.copyOf(shape);
        ingredients = Map.copyOf(ingredients);
        shapeless = List.copyOf(shapeless);
    }
}
