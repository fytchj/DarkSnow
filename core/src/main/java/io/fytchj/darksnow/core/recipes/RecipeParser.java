package io.fytchj.darksnow.core.recipes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Parses {@code recipes:} blocks from item definitions.
 *
 * <pre>
 * recipes:
 *   blade:
 *     type: shaped
 *     shape: [" X ", " X ", " S "]
 *     ingredients:
 *       X: darksnow:ruby
 *       S: stick
 *     amount: 1
 *   smelt:
 *     type: furnace
 *     input: darksnow:raw_ruby
 *     experience: 0.5
 *     cook-time: 200
 *   upgrade:
 *     type: smithing
 *     template: netherite_upgrade_smithing_template
 *     base: darksnow:ruby_sword
 *     addition: darksnow:ruby
 * </pre>
 */
public final class RecipeParser {

    private RecipeParser() {
    }

    public static List<RecipeDefinition> parse(String itemId, Object raw, Logger logger) {
        List<RecipeDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        if (raw instanceof ConfigurationSection section) {
            for (String key : section.getKeys(false)) {
                Object node = section.get(key);
                if (node instanceof ConfigurationSection recipeSection) {
                    RecipeDefinition definition = parseOne(itemId, key, recipeSection, logger);
                    if (definition != null) {
                        result.add(definition);
                    }
                } else {
                    logger.warning("Item '" + itemId + "', recipe '" + key + "': expected a YAML section");
                }
            }
            return result;
        }
        if (raw instanceof List<?> list) {
            int index = 0;
            for (Object node : list) {
                index++;
                if (node instanceof ConfigurationSection recipeSection) {
                    String key = recipeSection.getString("id", "recipe_" + index);
                    RecipeDefinition definition = parseOne(itemId, key, recipeSection, logger);
                    if (definition != null) {
                        result.add(definition);
                    }
                } else if (node instanceof Map<?, ?> map) {
                    String key = map.get("id") == null ? "recipe_" + index : String.valueOf(map.get("id"));
                    RecipeDefinition definition = parseMap(itemId, key, map, logger);
                    if (definition != null) {
                        result.add(definition);
                    }
                } else {
                    logger.warning("Item '" + itemId + "', recipe #" + index + ": expected a YAML mapping");
                }
            }
        }
        return result;
    }

    private static RecipeDefinition parseOne(String itemId, String key, ConfigurationSection section, Logger logger) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (String name : section.getKeys(false)) {
            values.put(name, section.get(name));
        }
        return parseMap(itemId, key, values, logger);
    }

    private static RecipeDefinition parseMap(String itemId, String rawKey, Map<?, ?> map, Logger logger) {
        String key = sanitize(itemId + "_" + rawKey);
        String rawType = string(map, "type", "shaped");
        RecipeDefinition.Kind kind = parseKind(rawType);
        if (kind == null) {
            logger.warning("Item '" + itemId + "', recipe '" + rawKey + "': unknown type '" + rawType + "'");
            return null;
        }
        int amount = clampInt(intValue(map, "amount", 1), 1, 99);
        String group = string(map, "group", "");
        float experience = (float) doubleValue(map, "experience", 0.1);
        int cookTime = clampInt(intValue(map, "cook-time", intValue(map, "cooking-time", 200)), 1, 72_000);

        return switch (kind) {
            case SHAPED -> {
                List<String> shape = stringList(map.get("shape"));
                if (shape.isEmpty()) {
                    shape = stringList(map.get("pattern"));
                }
                Map<Character, String> ingredients = parseIngredients(map.get("ingredients"));
                if (shape.isEmpty() || ingredients.isEmpty()) {
                    logger.warning("Item '" + itemId + "', recipe '" + rawKey
                            + "': shaped recipe requires shape and ingredients");
                    yield null;
                }
                yield new RecipeDefinition(key, kind, shape, ingredients, List.of(),
                        "", "", "", "", amount, experience, cookTime, group);
            }
            case SHAPELESS -> {
                List<String> ingredients = stringList(map.get("ingredients"));
                if (ingredients.isEmpty()) {
                    logger.warning("Item '" + itemId + "', recipe '" + rawKey
                            + "': shapeless recipe requires ingredients");
                    yield null;
                }
                yield new RecipeDefinition(key, kind, List.of(), Map.of(), ingredients,
                        "", "", "", "", amount, experience, cookTime, group);
            }
            case FURNACE, BLASTING, SMOKING, CAMPFIRE -> {
                String input = string(map, "input", "");
                if (input.isBlank()) {
                    logger.warning("Item '" + itemId + "', recipe '" + rawKey + "': " + rawType
                            + " recipe requires input");
                    yield null;
                }
                yield new RecipeDefinition(key, kind, List.of(), Map.of(), List.of(),
                        input, "", "", "", amount, experience, cookTime, group);
            }
            case STONECUTTING -> {
                String input = string(map, "input", "");
                if (input.isBlank()) {
                    logger.warning("Item '" + itemId + "', recipe '" + rawKey + "': stonecutting recipe requires input");
                    yield null;
                }
                yield new RecipeDefinition(key, kind, List.of(), Map.of(), List.of(),
                        input, "", "", "", amount, experience, cookTime, group);
            }
            case SMITHING -> {
                String template = string(map, "template", "");
                String base = string(map, "base", "");
                String addition = string(map, "addition", "");
                if (template.isBlank() || base.isBlank() || addition.isBlank()) {
                    logger.warning("Item '" + itemId + "', recipe '" + rawKey
                            + "': smithing recipe requires template, base and addition");
                    yield null;
                }
                yield new RecipeDefinition(key, kind, List.of(), Map.of(), List.of(),
                        "", template, base, addition, amount, experience, cookTime, group);
            }
        };
    }

    private static RecipeDefinition.Kind parseKind(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return switch (value) {
            case "shaped", "crafting_shaped", "crafting" -> RecipeDefinition.Kind.SHAPED;
            case "shapeless", "crafting_shapeless" -> RecipeDefinition.Kind.SHAPELESS;
            case "furnace", "smelting" -> RecipeDefinition.Kind.FURNACE;
            case "blasting", "blast" -> RecipeDefinition.Kind.BLASTING;
            case "smoking", "smoke" -> RecipeDefinition.Kind.SMOKING;
            case "campfire", "campfire_cooking" -> RecipeDefinition.Kind.CAMPFIRE;
            case "stonecutting", "stonecutter", "cut" -> RecipeDefinition.Kind.STONECUTTING;
            case "smithing", "smithing_transform", "smithing_transform_recipe" -> RecipeDefinition.Kind.SMITHING;
            default -> null;
        };
    }

    private static Map<Character, String> parseIngredients(Object raw) {
        Map<Character, String> ingredients = new LinkedHashMap<>();
        if (raw instanceof ConfigurationSection section) {
            for (String key : section.getKeys(false)) {
                if (key.isEmpty()) continue;
                Object value = section.get(key);
                if (value != null) {
                    ingredients.put(key.charAt(0), String.valueOf(value));
                }
            }
        } else if (raw instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) continue;
                String key = String.valueOf(entry.getKey());
                if (key.isEmpty()) continue;
                ingredients.put(key.charAt(0), String.valueOf(entry.getValue()));
            }
        }
        return ingredients;
    }

    private static List<String> stringList(Object raw) {
        List<String> result = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object element : list) {
                if (element != null) {
                    result.add(String.valueOf(element));
                }
            }
        } else if (raw instanceof String text && !text.isBlank()) {
            result.add(text);
        }
        return result;
    }

    private static String string(Map<?, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    private static int intValue(Map<?, ?> map, String key, int fallback) {
        Object value = map.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return fallback;
    }

    private static double doubleValue(Map<?, ?> map, String key, double fallback) {
        Object value = map.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value != null) {
            try {
                return Double.parseDouble(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return fallback;
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String sanitize(String raw) {
        String value = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
        return value.isEmpty() ? "recipe" : value;
    }
}
