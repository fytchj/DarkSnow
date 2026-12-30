package io.fytchj.darksnow.core.items;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import io.fytchj.darksnow.core.abilities.AbilityDefinition;
import io.fytchj.darksnow.core.recipes.RecipeDefinition;
import io.fytchj.darksnow.core.recipes.RecipeParser;
import io.fytchj.darksnow.core.script.Triggers;
import io.fytchj.darksnow.core.script.ast.Ast;
import io.fytchj.darksnow.core.script.parser.Parser;
import io.fytchj.darksnow.core.script.parser.ScriptParseException;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.plugin.Plugin;

/**
 * Parses item definitions from {@code items/**}{@code /*.yml}.
 */
public final class ItemLoader {

    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_-]+");

    private final Plugin plugin;
    private final File dataFolder;

    public ItemLoader(Plugin plugin) {
        this.plugin = plugin;
        this.dataFolder = plugin.getDataFolder();
    }

    public Map<String, DarkSnowItem> load() {
        Map<String, DarkSnowItem> items = new LinkedHashMap<>();
        File itemsDirectory = new File(dataFolder, "items");
        if (!itemsDirectory.isDirectory()) {
            return items;
        }

        List<File> files;
        try (Stream<Path> stream = Files.walk(itemsDirectory.toPath(), 3)) {
            files = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".yml"))
                    .sorted()
                    .map(Path::toFile)
                    .toList();
        } catch (IOException exception) {
            logger().severe("Cannot scan items folder: " + exception.getMessage());
            return items;
        }

        for (File file : files) {
            loadFile(file, items);
        }
        return items;
    }

    private void loadFile(File file, Map<String, DarkSnowItem> items) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String rawId : yaml.getKeys(false)) {
            String id = rawId.toLowerCase(Locale.ROOT);
            if (!VALID_ID.matcher(id).matches()) {
                logger().warning("Skipping item with invalid id '" + rawId + "' in " + file.getName()
                        + " (allowed: a-z, 0-9, _ and -)");
                continue;
            }
            if (items.containsKey(id)) {
                logger().warning("Duplicate item id '" + id + "' in " + file.getName() + ", keeping the first one");
                continue;
            }

            ConfigurationSection section = yaml.getConfigurationSection(rawId);
            if (section == null) {
                logger().warning("Skipping item '" + id + "': expected a YAML section");
                continue;
            }

            try {
                DarkSnowItem item = parse(id, section);
                if (item != null) {
                    items.put(id, item);
                }
            } catch (RuntimeException exception) {
                logger().warning("Failed to load item '" + id + "' from " + file.getName()
                        + ": " + exception.getMessage());
            }
        }
    }

    private DarkSnowItem parse(String id, ConfigurationSection section) {
        String materialName = section.getString("material");
        Material material = materialName == null
                ? null
                : Material.matchMaterial(materialName.trim().toUpperCase(Locale.ROOT));
        if (material == null || !material.isItem()) {
            logger().warning("Item '" + id + "': unknown material '" + materialName + "'");
            return null;
        }

        NamespacedKey itemModel = parseKey(section.getString("item-model"));
        if (itemModel == null) {
            itemModel = autoItemModel(id);
        }

        Integer customModelData = section.get("custom-model-data") instanceof Number number
                ? number.intValue()
                : null;

        Map<Enchantment, Integer> enchantments = parseEnchantments(id, section.getConfigurationSection("enchantments"));
        Set<ItemFlag> flags = parseFlags(id, section.getStringList("flags"));
        List<AttributeSpec> attributes = parseAttributes(id, section.getConfigurationSection("attributes"));
        ArmorSpec armor = parseArmor(section.getConfigurationSection("armor"));
        EquipmentSpec equipment = parseEquipment(id, material, section.getConfigurationSection("equipment"));
        String script = section.getString("script");
        Map<String, Object> placeholders = parsePlaceholders(section.getConfigurationSection("placeholders"));
        List<AbilityDefinition> abilities = parseAbilities(id, script,
                section.getConfigurationSection("abilities"));
        List<RecipeDefinition> recipes = RecipeParser.parse(id, section.get("recipes"), logger());

        Integer durability = section.get("durability") instanceof Number number ? number.intValue() : null;
        if (durability == null && armor != null) {
            durability = armor.durability();
        }
        Integer maxStackSize = section.get("max-stack-size") instanceof Number number
                ? Math.max(1, Math.min(99, number.intValue()))
                : null;
        Integer enchantable = section.get("enchantable") instanceof Number number
                ? Math.max(1, number.intValue())
                : null;
        String rarity = section.getString("rarity");
        if (rarity != null) {
            rarity = rarity.trim().toUpperCase(Locale.ROOT);
        }
        NamespacedKey tooltipStyle = parseKey(section.getString("tooltip-style"));
        Boolean glintOverride = null;
        if (section.contains("glint")) {
            glintOverride = section.getBoolean("glint");
        } else if (section.contains("enchantment-glint-override")) {
            Object raw = section.get("enchantment-glint-override");
            if (raw instanceof Boolean bool) {
                glintOverride = bool;
            } else if (raw != null) {
                String text = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
                if (text.equals("none") || text.equals("default") || text.equals("off")) {
                    glintOverride = false;
                } else if (text.equals("true") || text.equals("on")) {
                    glintOverride = true;
                }
            }
        }

        List<Float> cdmFloats = new ArrayList<>();
        for (String raw : section.getStringList("custom-model-data-floats")) {
            try {
                cdmFloats.add(Float.parseFloat(raw.trim()));
            } catch (NumberFormatException exception) {
                logger().warning("Item '" + id + "': invalid custom-model-data float '" + raw + "'");
            }
        }
        List<String> cdmStrings = new ArrayList<>(section.getStringList("custom-model-data-strings"));
        List<Boolean> cdmFlags = new ArrayList<>();
        for (String raw : section.getStringList("custom-model-data-flags")) {
            cdmFlags.add(Boolean.parseBoolean(raw.trim()));
        }
        List<String> cdmColors = new ArrayList<>(section.getStringList("custom-model-data-colors"));

        return new DarkSnowItem(
                id,
                material,
                section.getString("display-name"),
                section.getStringList("lore"),
                itemModel,
                customModelData,
                cdmFloats,
                cdmStrings,
                cdmFlags,
                cdmColors,
                section.getBoolean("unbreakable", false),
                durability,
                maxStackSize,
                rarity,
                tooltipStyle,
                glintOverride,
                section.getBoolean("hide-tooltip", false),
                section.getBoolean("fire-resistant", false),
                section.getBoolean("glider", false),
                enchantable,
                section.getString("dye-color"),
                parseSkull(id, section),
                parseFood(id, section.getConfigurationSection("food")),
                parseTrim(id, section.getConfigurationSection("trim")),
                enchantments,
                flags,
                attributes,
                armor,
                equipment,
                placeholders,
                abilities,
                script,
                recipes
        );
    }

    private SkullSpec parseSkull(String id, ConfigurationSection section) {
        String owner = section.getString("skull-owner");
        String texture = section.getString("skull-texture");
        ConfigurationSection skull = section.getConfigurationSection("skull");
        if (skull != null) {
            if (owner == null || owner.isBlank()) owner = skull.getString("owner");
            if (texture == null || texture.isBlank()) texture = skull.getString("texture");
        }
        if ((owner == null || owner.isBlank()) && (texture == null || texture.isBlank())) {
            return null;
        }
        if (texture != null && texture.startsWith("textures=")) {
            texture = texture.substring("textures=".length());
        }
        if (texture != null && texture.isBlank()) {
            texture = null;
        }
        if (owner != null && owner.isBlank()) {
            owner = null;
        }
        return new SkullSpec(owner, texture);
    }

    private FoodSpec parseFood(String id, ConfigurationSection section) {
        if (section == null) {
            return null;
        }
        int nutrition = Math.max(0, section.getInt("nutrition", 0));
        float saturation = (float) Math.max(0.0, section.getDouble("saturation", 0.0));
        boolean always = section.getBoolean("can-always-eat", false);
        float cooldown = (float) Math.max(0.0, section.getDouble("use-cooldown",
                section.getDouble("cooldown", 0.0)));
        return new FoodSpec(nutrition, saturation, always, cooldown);
    }

    private TrimSpec parseTrim(String id, ConfigurationSection section) {
        if (section == null) {
            return null;
        }
        String pattern = section.getString("pattern");
        String material = section.getString("material");
        if (pattern == null || pattern.isBlank() || material == null || material.isBlank()) {
            logger().warning("Item '" + id + "': trim requires pattern and material");
            return null;
        }
        return new TrimSpec(pattern.trim(), material.trim());
    }

    private Map<String, Object> parsePlaceholders(ConfigurationSection section) {
        Map<String, Object> placeholders = new LinkedHashMap<>();
        if (section == null) {
            return placeholders;
        }
        for (String key : section.getKeys(false)) {
            Object value = section.get(key);
            if (value instanceof Number number) {
                placeholders.put(key, number.doubleValue());
            } else if (value != null) {
                placeholders.put(key, value);
            }
        }
        return placeholders;
    }

    private List<AbilityDefinition> parseAbilities(String itemId, String itemScript,
                                                   ConfigurationSection section) {
        if (section == null) {
            return List.of();
        }
        List<AbilityDefinition> abilities = new ArrayList<>();
        for (String rawAbilityId : section.getKeys(false)) {
            String abilityId = rawAbilityId.toLowerCase(Locale.ROOT);
            ConfigurationSection ability = section.getConfigurationSection(rawAbilityId);
            if (ability == null) {
                logger().warning("Item '" + itemId + "', ability '" + abilityId + "': expected a YAML section");
                continue;
            }

            String trigger = Triggers.canonical(ability.getString("trigger", ""));
            if (!Triggers.isKnown(trigger)) {
                logger().warning("Item '" + itemId + "', ability '" + abilityId
                        + "': unknown trigger '" + ability.getString("trigger") + "'");
                continue;
            }

            String script = ability.getString("script", itemScript);
            if (script == null || script.isBlank()) {
                logger().warning("Item '" + itemId + "', ability '" + abilityId
                        + "': neither ability.script nor item.script is set");
                continue;
            }

            String function = ability.getString("function");
            if (function != null && function.isBlank()) {
                function = null;
            }
            if (function != null && !function.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                logger().warning("Item '" + itemId + "', ability '" + abilityId
                        + "': invalid function name '" + function + "'");
                continue;
            }

            long cooldownTicks = parseCooldownTicks(itemId, abilityId, ability.getString("cooldown", "0"));
            boolean requireTarget = ability.getBoolean("require-target", false);

            String cooldownGroup = ability.getString("cooldown-group");
            if (cooldownGroup != null && cooldownGroup.isBlank()) {
                cooldownGroup = null;
            }

            Ast.Expr condition = null;
            String conditionText = ability.getString("condition");
            if (conditionText != null && !conditionText.isBlank()) {
                try {
                    condition = Parser.parseExpression(conditionText,
                            "item '" + itemId + "', ability '" + abilityId + "'");
                } catch (ScriptParseException exception) {
                    logger().warning("Item '" + itemId + "', ability '" + abilityId
                            + "': invalid condition: " + exception.getMessage());
                    continue;
                }
            }

            Map<String, Object> placeholders = new LinkedHashMap<>();
            ConfigurationSection placeholderSection = ability.getConfigurationSection("placeholders");
            if (placeholderSection != null) {
                for (String key : placeholderSection.getKeys(false)) {
                    Object value = placeholderSection.get(key);
                    if (value instanceof Number number) {
                        placeholders.put(key, number.doubleValue());
                    } else if (value != null) {
                        placeholders.put(key, value);
                    }
                }
            }

            abilities.add(new AbilityDefinition(
                    abilityId,
                    trigger,
                    script.trim(),
                    function,
                    cooldownTicks,
                    cooldownGroup,
                    requireTarget,
                    condition,
                    placeholders
            ));
        }
        return abilities;
    }

    private long parseCooldownTicks(String itemId, String abilityId, String raw) {
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        try {
            if (value.endsWith("ms")) {
                return Math.max(0L, Math.round(Double.parseDouble(value.substring(0, value.length() - 2)) / 50.0));
            }
            if (value.endsWith("s")) {
                return Math.max(0L, Math.round(Double.parseDouble(value.substring(0, value.length() - 1)) * 20.0));
            }
            if (value.endsWith("t")) {
                return Math.max(0L, Math.round(Double.parseDouble(value.substring(0, value.length() - 1))));
            }
            return Math.max(0L, Math.round(Double.parseDouble(value) * 20.0));
        } catch (NumberFormatException exception) {
            logger().warning("Item '" + itemId + "', ability '" + abilityId
                    + "': invalid cooldown '" + raw + "', using 0");
            return 0L;
        }
    }

    private Map<Enchantment, Integer> parseEnchantments(String id, ConfigurationSection section) {
        Map<Enchantment, Integer> enchantments = new LinkedHashMap<>();
        if (section == null) {
            return enchantments;
        }
        for (String key : section.getKeys(false)) {
            Enchantment enchantment = Registry.ENCHANTMENT.get(key(key));
            if (enchantment == null) {
                logger().warning("Item '" + id + "': unknown enchantment '" + key + "'");
                continue;
            }
            int level = section.getInt(key, 1);
            if (level > 0) {
                enchantments.put(enchantment, level);
            }
        }
        return enchantments;
    }

    private Set<ItemFlag> parseFlags(String id, List<String> rawFlags) {
        Set<ItemFlag> flags = EnumSet.noneOf(ItemFlag.class);
        for (String raw : rawFlags) {
            try {
                flags.add(ItemFlag.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException exception) {
                logger().warning("Item '" + id + "': unknown item flag '" + raw + "'");
            }
        }
        return flags;
    }

    private List<AttributeSpec> parseAttributes(String id, ConfigurationSection section) {
        List<AttributeSpec> attributes = new ArrayList<>();
        if (section == null) {
            return attributes;
        }

        for (String rawKey : section.getKeys(false)) {
            Attribute attribute = Registry.ATTRIBUTE.get(key(rawKey));
            if (attribute == null) {
                logger().warning("Item '" + id + "': unknown attribute '" + rawKey + "'");
                continue;
            }

            double amount;
            AttributeModifier.Operation operation = AttributeModifier.Operation.ADD_NUMBER;
            EquipmentSlotGroup slotGroup = EquipmentSlotGroup.ANY;

            if (section.isConfigurationSection(rawKey)) {
                ConfigurationSection settings = section.getConfigurationSection(rawKey);
                amount = settings.getDouble("amount", 0.0);
                operation = parseOperation(id, settings.getString("operation"));
                slotGroup = parseSlotGroup(settings.getString("slot"));
            } else {
                amount = section.getDouble(rawKey, 0.0);
            }

            attributes.add(new AttributeSpec(attribute, amount, operation, slotGroup));
        }
        return attributes;
    }

    private ArmorSpec parseArmor(ConfigurationSection section) {
        if (section == null) {
            return null;
        }
        return new ArmorSpec(
                section.getDouble("defense", 0.0),
                section.getDouble("toughness", 0.0),
                section.getDouble("knockback-resistance", 0.0),
                section.get("durability") instanceof Number number ? number.intValue() : null
        );
    }

    private EquipmentSpec parseEquipment(String id, Material material, ConfigurationSection section) {
        if (section == null) {
            return null;
        }

        EquipmentSlot slot = parseEquipmentSlot(section.getString("slot"));
        if (slot == null) {
            slot = slotFor(material);
        }
        if (slot == null) {
            logger().warning("Item '" + id + "': equipment.slot is required for " + material);
            return null;
        }

        NamespacedKey model = parseKey(section.getString("model"));
        if (model == null) {
            model = autoEquipmentModel(id, slot);
        }

        return new EquipmentSpec(slot, model, section.getBoolean("damage-on-hurt", true));
    }

    private AttributeModifier.Operation parseOperation(String id, String raw) {
        if (raw == null || raw.isBlank()) {
            return AttributeModifier.Operation.ADD_NUMBER;
        }
        try {
            return AttributeModifier.Operation.valueOf(raw.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException exception) {
            logger().warning("Item '" + id + "': unknown operation '" + raw + "', using ADD_NUMBER");
            return AttributeModifier.Operation.ADD_NUMBER;
        }
    }

    private EquipmentSlotGroup parseSlotGroup(String raw) {
        if (raw == null || raw.isBlank()) {
            return EquipmentSlotGroup.ANY;
        }
        EquipmentSlotGroup group = EquipmentSlotGroup.getByName(raw.trim().toUpperCase(Locale.ROOT));
        return group == null ? EquipmentSlotGroup.ANY : group;
    }

    private EquipmentSlot parseEquipmentSlot(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return EquipmentSlot.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static EquipmentSlot slotFor(Material material) {
        String name = material.name();
        if (name.endsWith("_HELMET") || name.endsWith("_HEAD") || name.equals("TURTLE_HELMET")) {
            return EquipmentSlot.HEAD;
        }
        if (name.endsWith("_CHESTPLATE") || name.equals("ELYTRA")) {
            return EquipmentSlot.CHEST;
        }
        if (name.endsWith("_LEGGINGS")) {
            return EquipmentSlot.LEGS;
        }
        if (name.endsWith("_BOOTS")) {
            return EquipmentSlot.FEET;
        }
        return null;
    }

    private NamespacedKey autoItemModel(String id) {
        File texture = new File(dataFolder, "pack/textures/item/" + id + ".png");
        return texture.isFile() ? new NamespacedKey(ItemKeys.NAMESPACE, id) : null;
    }

    private NamespacedKey autoEquipmentModel(String id, EquipmentSlot slot) {
        String layer = slot == EquipmentSlot.LEGS ? "humanoid_leggings" : "humanoid";
        File texture = new File(dataFolder, "pack/textures/entity/equipment/" + layer + "/" + id + ".png");
        return texture.isFile() ? new NamespacedKey(ItemKeys.NAMESPACE, id) : null;
    }

    private static NamespacedKey key(String raw) {
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.contains(":")) {
            return NamespacedKey.fromString(value);
        }
        return NamespacedKey.minecraft(value.replace('-', '_'));
    }

    private static NamespacedKey parseKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (!value.contains(":")) {
            value = ItemKeys.NAMESPACE + ":" + value;
        }
        return NamespacedKey.fromString(value);
    }

    private Logger logger() {
        return plugin.getLogger();
    }
}