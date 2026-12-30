package io.fytchj.darksnow.core.script.builtins;

import io.fytchj.darksnow.core.blocks.BlockRegistry;
import io.fytchj.darksnow.core.blocks.CustomBlock;
import io.fytchj.darksnow.core.furniture.FurnitureRegistry;
import io.fytchj.darksnow.core.glyphs.GlyphRegistry;
import io.fytchj.darksnow.core.gui.GuiService;
import io.fytchj.darksnow.core.hooks.ModelEngineHook;
import io.fytchj.darksnow.core.hooks.MythicMobsHook;
import io.fytchj.darksnow.core.hooks.PapiHook;
import io.fytchj.darksnow.core.items.ItemKeys;
import io.fytchj.darksnow.core.items.ItemRegistry;
import io.fytchj.darksnow.core.script.effects.EffectScheduler;
import io.fytchj.darksnow.core.script.runtime.ScriptContext;
import io.fytchj.darksnow.core.script.runtime.ScriptEngine;
import io.fytchj.darksnow.core.script.runtime.ScriptRuntimeException;
import io.fytchj.darksnow.core.script.runtime.Values;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Damageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.WaterMob;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Whitelisted DarkScript built-in functions.
 *
 * <p>Scripts cannot access reflection, files, network or arbitrary Bukkit
 * methods: every capability is listed here explicitly.</p>
 */
public final class Builtins {

    @FunctionalInterface
    public interface Builtin {
        Object invoke(ScriptContext context, List<Object> args);
    }

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final Map<String, Builtin> functions = new HashMap<>();
    private final Plugin plugin;
    private final GlobalState globals;
    private final EffectScheduler effects;
    private final Supplier<ItemRegistry> items;
    private final Supplier<BlockRegistry> blocks;
    private final Supplier<FurnitureRegistry> furniture;
    private final Supplier<GuiService> guis;
    private final PapiHook papi;
    private final ModelEngineHook modelEngine;
    private final MythicMobsHook mythicMobs;
    private volatile ScriptEngine engine;

    public Builtins(Plugin plugin, EffectScheduler effects, Supplier<ItemRegistry> items,
                    Supplier<BlockRegistry> blocks, Supplier<FurnitureRegistry> furniture,
                    Supplier<GuiService> guis, PapiHook papi,
                    ModelEngineHook modelEngine, MythicMobsHook mythicMobs) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.globals = new GlobalState(plugin);
        this.effects = Objects.requireNonNull(effects, "effects");
        this.items = Objects.requireNonNull(items, "items");
        this.blocks = Objects.requireNonNull(blocks, "blocks");
        this.furniture = Objects.requireNonNull(furniture, "furniture");
        this.guis = Objects.requireNonNull(guis, "guis");
        this.papi = Objects.requireNonNull(papi, "papi");
        this.modelEngine = Objects.requireNonNull(modelEngine, "modelEngine");
        this.mythicMobs = Objects.requireNonNull(mythicMobs, "mythicMobs");
        registerAll();
    }

    /** Persists server-wide script state; called on plugin disable. */
    public void saveGlobals() {
        globals.save();
    }

    /** Called once after the engine is constructed so scripts can chain-run other scripts. */
    public void attachEngine(ScriptEngine engine) {
        this.engine = engine;
    }

    public boolean has(String name) {
        return functions.containsKey(name);
    }

    public Object invoke(String name, ScriptContext context, List<Object> args) {
        Builtin builtin = functions.get(name);
        if (builtin == null) {
            throw new ScriptRuntimeException("Unknown function '" + name + "'");
        }
        return builtin.invoke(context, args);
    }

    /**
     * Resolves a builtin once so hot call sites can avoid a second map lookup.
     */
    public Builtin function(String name) {
        return functions.get(name);
    }

    private void register(String name, Builtin builtin) {
        functions.put(name, builtin);
    }

    private void registerAll() {
        register("say", this::say);
        register("actionbar", this::actionbar);
        register("damage", this::damage);
        register("heal", this::heal);
        register("particle", this::particle);
        register("ring", this::ring);
        register("sound", this::sound);
        register("potion", this::potion);
        register("velocity", this::velocity);
        register("launch", this::velocity);
        register("push", this::push);
        register("pull", this::pull);
        register("rotate", this::rotate);
        register("face", this::face);
        register("shoot", this::shoot);
        register("teleport", this::teleport);
        register("teleport_self", this::teleportSelf);
        register("summon", this::summon);
        register("spawn", this::summon);
        register("lightning", this::lightning);
        register("strike", this::lightning);
        register("inventory_clear", this::inventoryClear);
        register("loc", this::loc);
        register("offset", this::offset);
        register("distance", this::distance);
        register("entities_near", this::entitiesNear);
        register("random", (ctx, args) -> {
            arity("random", args, 2, 2);
            double min = Values.asDouble(args.get(0));
            double max = Values.asDouble(args.get(1));
            return max <= min ? min : ThreadLocalRandom.current().nextDouble(min, max);
        });
        register("irandom", (ctx, args) -> {
            arity("irandom", args, 2, 2);
            int min = Values.asInt(args.get(0));
            int max = Values.asInt(args.get(1));
            if (max <= min) {
                return (double) min;
            }
            return (double) ThreadLocalRandom.current().nextInt(min, max + 1);
        });
        register("chance", (ctx, args) -> {
            arity("chance", args, 1, 1);
            return ThreadLocalRandom.current().nextDouble(100.0) < Values.asDouble(args.get(0));
        });
        register("sin", (ctx, args) -> math1("sin", args, Math::sin));
        register("cos", (ctx, args) -> math1("cos", args, Math::cos));
        register("sqrt", (ctx, args) -> math1("sqrt", args, Math::sqrt));
        register("floor", (ctx, args) -> math1("floor", args, Math::floor));
        register("ceil", (ctx, args) -> math1("ceil", args, Math::ceil));
        register("round", (ctx, args) -> math1("round", args, value -> (double) Math.round(value)));
        register("abs", (ctx, args) -> math1("abs", args, Math::abs));
        register("min", (ctx, args) -> {
            arity("min", args, 2, 2);
            return Math.min(Values.asDouble(args.get(0)), Values.asDouble(args.get(1)));
        });
        register("max", (ctx, args) -> {
            arity("max", args, 2, 2);
            return Math.max(Values.asDouble(args.get(0)), Values.asDouble(args.get(1)));
        });
        register("len", (ctx, args) -> {
            arity("len", args, 1, 1);
            return (double) Values.length(args.get(0));
        });
        register("upper", (ctx, args) -> {
            arity("upper", args, 1, 1);
            return Values.asString(args.get(0)).toUpperCase(Locale.ROOT);
        });
        register("lower", (ctx, args) -> {
            arity("lower", args, 1, 1);
            return Values.asString(args.get(0)).toLowerCase(Locale.ROOT);
        });
        register("str", (ctx, args) -> {
            arity("str", args, 1, 1);
            return Values.toDisplayString(args.get(0));
        });
        register("int", (ctx, args) -> {
            arity("int", args, 1, 1);
            return (double) Values.asInt(args.get(0));
        });
        register("dn_modify", (ctx, args) -> {
            if (args.size() < 2) {
                return args.isEmpty() ? null : args.get(0);
            }
            String modifier = Values.asString(args.get(1)).toLowerCase(Locale.ROOT);
            List<Object> rest = args.size() > 2 ? args.subList(2, args.size()) : List.of();
            return DenizenTags.modify(args.get(0), modifier, rest, ctx);
        });
        register("dn_tag", (ctx, args) -> {
            arity("dn_tag", args, 1, 32);
            String path = Values.asString(args.get(0));
            List<Object> tagArgs = args.size() > 1 ? args.subList(1, args.size()) : List.of();
            return DenizenTags.resolve(ctx, globals, path, tagArgs);
        });
        register("var_remove", (ctx, args) -> {
            arity("var_remove", args, 1, 1);
            String name = Values.asString(args.get(0));
            if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                throw new ScriptRuntimeException("var_remove() expects a variable name");
            }
            ctx.removeVariable(name);
            return null;
        });
        register("state_get", this::stateGet);
        register("state_set", this::stateSet);
        register("state_has", this::stateHas);
        register("state_remove", this::stateRemove);
        register("item_id", this::itemId);
        register("has_permission", this::hasPermission);
        register("papi", (ctx, args) -> {
            arity("papi", args, 1, 1);
            return papi.resolve(ctx.player(), Values.asString(args.get(0)));
        });
        register("model_spawn", this::modelSpawn);
        register("model_remove", this::modelRemove);
        register("model_animate", this::modelAnimate);
        register("model_stop", this::modelStop);
        register("model_exists", this::modelExists);
        register("mythic_spawn", this::mythicSpawn);
        register("mythic_skill", this::mythicSkill);
        register("mythic_is_mob", this::mythicIsMob);
        register("mythic_mob_type", this::mythicMobType);
        register("mythic_level", this::mythicLevel);
        register("mythic_despawn", this::mythicDespawn);
        register("run_script", this::runScript);

        register("tell", this::tell);
        register("broadcast", this::broadcast);
        register("title", this::title);
        register("log", this::log);
        register("explosion", this::explosion);
        register("feed", this::feed);

        register("entity_category", this::entityCategory);
        register("soul_cap", this::soulCap);
        register("is_boss", (ctx, args) -> {
            arity("is_boss", args, 1, 1);
            return isBoss(asEntity(args.get(0), "is_boss"));
        });
        register("is_player", (ctx, args) -> {
            arity("is_player", args, 1, 1);
            return args.get(0) instanceof Player;
        });
        register("is_monster", (ctx, args) -> {
            arity("is_monster", args, 1, 1);
            return asEntity(args.get(0), "is_monster") instanceof Monster;
        });
        register("is_animal", (ctx, args) -> {
            arity("is_animal", args, 1, 1);
            return asEntity(args.get(0), "is_animal") instanceof org.bukkit.entity.Animals;
        });
        register("nearest_entity", this::nearestEntity);
        register("ray_target", this::rayTarget);
        register("ray_block", this::rayBlock);
        register("line_of_sight", this::lineOfSight);
        register("entity_velocity", this::entityVelocity);
        register("entity_state_get", this::entityStateGet);
        register("entity_state_set", this::entityStateSet);
        register("entity_state_has", this::entityStateHas);
        register("entity_state_remove", this::entityStateRemove);
        register("state_add", this::stateAdd);
        register("entity_state_add", this::entityStateAdd);
        register("global_state_get", this::globalStateGet);
        register("global_state_set", this::globalStateSet);
        register("global_state_has", this::globalStateHas);
        register("global_state_remove", this::globalStateRemove);
        register("global_state_add", this::globalStateAdd);
        register("global_state_keys", (ctx, args) -> {
            arity("global_state_keys", args, 0, 0);
            return new ArrayList<>(globals.keys());
        });
        register("global_state_clear", (ctx, args) -> {
            arity("global_state_clear", args, 0, 0);
            globals.clear();
            return null;
        });
        register("give_item", this::giveItem);
        register("open_gui", this::openGui);
        register("close_gui", this::closeGui);
        register("glyph", this::glyph);
        register("custom_block_id", this::customBlockId);
        register("set_custom_block", this::setCustomBlock);
        register("count_item", this::countItem);
        register("take_item", this::takeItem);
        register("item_in_hand", this::itemInHand);
        register("inventory_contains", this::inventoryContains);
        register("inventory_quantity", this::inventoryQuantity);
        register("equip_item", this::equipItem);
        register("unequip_item", this::unequipItem);
        register("drop_item", this::dropItem);
        register("block_type", this::blockType);
        register("set_block", this::setBlock);
        register("break_block", this::breakBlock);
        register("set_health", this::setHealth);
        register("kill", this::kill);
        register("set_fire", this::setFire);
        register("clear_potions", this::clearPotions);
        register("has_potion", this::hasPotion);
        register("set_glowing", this::setGlowing);
        register("set_invisible", this::setInvisible);
        register("set_oxygen", this::setOxygen);
        register("set_flying", this::setFlying);
        register("set_level", this::setLevel);
        register("give_exp", this::giveExp);
        register("set_experience", this::setExperience);
        register("set_exp_progress", this::setExpProgress);
        register("set_food_level", this::setFoodLevel);
        register("set_walk_speed", this::setWalkSpeed);
        register("set_fly_speed", this::setFlySpeed);
        register("adjust_entity", this::adjustEntity);
        register("teleport_relative", this::teleportRelative);
        register("set_world_time", this::setWorldTime);
        register("set_weather", this::setWeather);
        register("world_weather", this::worldWeather);
        register("set_gamerule", this::setGameRule);
        register("play_sound_to", this::playSoundTo);
        register("map_of", this::mapOf);
        register("map_keys", this::mapKeys);
        register("map_values", this::mapValues);
        register("map_entries", this::mapEntries);
        register("wave", this::wave);
        register("beam", this::beam);
        register("helix", this::helix);
        register("sphere", this::sphere);
        register("clamp", (ctx, args) -> {
            arity("clamp", args, 3, 3);
            double value = Values.asDouble(args.get(0));
            double min = Values.asDouble(args.get(1));
            double max = Values.asDouble(args.get(2));
            return Math.max(min, Math.min(max, value));
        });
        register("lerp", (ctx, args) -> {
            arity("lerp", args, 3, 3);
            double a = Values.asDouble(args.get(0));
            double b = Values.asDouble(args.get(1));
            return a + (b - a) * Values.asDouble(args.get(2));
        });
        register("sign", (ctx, args) -> {
            arity("sign", args, 1, 1);
            return Math.signum(Values.asDouble(args.get(0)));
        });
        register("atan2", (ctx, args) -> {
            arity("atan2", args, 2, 2);
            return Math.atan2(Values.asDouble(args.get(0)), Values.asDouble(args.get(1)));
        });
        register("hypot", (ctx, args) -> {
            arity("hypot", args, 2, 2);
            return Math.hypot(Values.asDouble(args.get(0)), Values.asDouble(args.get(1)));
        });
        register("pi", (ctx, args) -> {
            arity("pi", args, 0, 0);
            return Math.PI;
        });
        register("join", (ctx, args) -> {
            arity("join", args, 2, 2);
            if (!(args.get(0) instanceof Collection<?> collection)) {
                throw new ScriptRuntimeException("join() expects a list");
            }
            String separator = Values.asString(args.get(1));
            StringBuilder builder = new StringBuilder();
            Iterator<?> iterator = collection.iterator();
            boolean first = true;
            while (iterator.hasNext()) {
                if (!first) {
                    builder.append(separator);
                }
                first = false;
                builder.append(Values.toDisplayString(iterator.next()));
            }
            return builder.toString();
        });
        register("split", (ctx, args) -> {
            arity("split", args, 2, 2);
            String text = Values.asString(args.get(0));
            String separator = Values.asString(args.get(1));
            if (separator.isEmpty()) {
                throw new ScriptRuntimeException("split() separator must not be empty");
            }
            List<Object> parts = new ArrayList<>();
            for (String part : text.split(java.util.regex.Pattern.quote(separator), -1)) {
                parts.add(part);
            }
            return parts;
        });
        register("replace", (ctx, args) -> {
            arity("replace", args, 3, 3);
            return Values.asString(args.get(0)).replace(
                    Values.asString(args.get(1)),
                    Values.asString(args.get(2))
            );
        });
        register("substring", (ctx, args) -> {
            arity("substring", args, 2, 3);
            String text = Values.asString(args.get(0));
            int start = Math.max(0, Math.min(text.length(), Values.asInt(args.get(1))));
            int end = args.size() >= 3
                    ? Math.max(start, Math.min(text.length(), Values.asInt(args.get(2))))
                    : text.length();
            return text.substring(start, end);
        });
        register("contains", (ctx, args) -> {
            arity("contains", args, 2, 2);
            return Values.asString(args.get(0)).contains(Values.asString(args.get(1)));
        });
        register("starts_with", (ctx, args) -> {
            arity("starts_with", args, 2, 2);
            return Values.asString(args.get(0)).startsWith(Values.asString(args.get(1)));
        });
        register("ends_with", (ctx, args) -> {
            arity("ends_with", args, 2, 2);
            return Values.asString(args.get(0)).endsWith(Values.asString(args.get(1)));
        });
        register("list_add", (ctx, args) -> {
            arity("list_add", args, 2, 2);
            if (!(args.get(0) instanceof List<?> rawList)) {
                throw new ScriptRuntimeException("list_add() expects a list");
            }
            @SuppressWarnings("unchecked")
            List<Object> list = (List<Object>) rawList;
            list.add(args.get(1));
            return list;
        });
        register("list_get", (ctx, args) -> {
            arity("list_get", args, 2, 3);
            Object source = args.get(0);
            int index = Values.asInt(args.get(1));
            Object fallback = args.size() >= 3 ? args.get(2) : null;
            if (source instanceof List<?> list) {
                return index >= 0 && index < list.size() ? list.get(index) : fallback;
            }
            if (source instanceof Object[] array) {
                return index >= 0 && index < array.length ? array[index] : fallback;
            }
            if (source instanceof String text) {
                return index >= 0 && index < text.length() ? String.valueOf(text.charAt(index)) : fallback;
            }
            return fallback;
        });
        register("toggle_block", this::toggleBlock);
        register("list_contains", (ctx, args) -> {
            arity("list_contains", args, 2, 2);
            if (!(args.get(0) instanceof Collection<?> collection)) {
                throw new ScriptRuntimeException("list_contains() expects a list");
            }
            for (Object value : collection) {
                if (Values.equalsValues(value, args.get(1))) {
                    return true;
                }
            }
            return false;
        });
        register("list_remove", (ctx, args) -> {
            arity("list_remove", args, 2, 2);
            if (!(args.get(0) instanceof List<?> rawList)) {
                throw new ScriptRuntimeException("list_remove() expects a list");
            }
            @SuppressWarnings("unchecked")
            List<Object> list = (List<Object>) rawList;
            list.removeIf(value -> Values.equalsValues(value, args.get(1)));
            return list;
        });
        register("world_time", (ctx, args) -> {
            arity("world_time", args, 0, 0);
            return (double) ctx.world().getTime();
        });
        register("is_daytime", (ctx, args) -> {
            arity("is_daytime", args, 0, 0);
            long time = ctx.world().getTime() % 24000L;
            return time < 12000L;
        });
    }

    private Object say(ScriptContext context, List<Object> args) {
        arity("say", args, 1, 1);
        String text = Values.toDisplayString(args.get(0));
        Player player = context.player();
        if (player != null) {
            player.sendMessage(component(text, player));
        } else {
            context.plugin().getLogger().info("[DarkScript:" + context.scriptName() + "] " + text);
        }
        return null;
    }

    private Object actionbar(ScriptContext context, List<Object> args) {
        arity("actionbar", args, 1, 1);
        Player player = context.player();
        if (player != null) {
            player.sendActionBar(component(Values.toDisplayString(args.get(0)), player));
        }
        return null;
    }

    private Object damage(ScriptContext context, List<Object> args) {
        arity("damage", args, 2, 3);
        Object target = args.get(0);
        if (!(target instanceof Damageable damageable)) {
            throw new ScriptRuntimeException("damage() expects a living entity");
        }
        double amount = Values.asDouble(args.get(1));
        if (amount <= 0.0) {
            return null;
        }
        Entity source = context.player();
        if (args.size() >= 3 && args.get(2) instanceof Entity entity) {
            source = entity;
        }
        ScriptDamage.enter();
        try {
            if (source != null) {
                damageable.damage(amount, source);
            } else {
                damageable.damage(amount);
            }
        } finally {
            ScriptDamage.exit();
        }
        return null;
    }

    private Object heal(ScriptContext context, List<Object> args) {
        arity("heal", args, 2, 2);
        if (!(args.get(0) instanceof Damageable damageable)) {
            throw new ScriptRuntimeException("heal() expects a living entity");
        }
        double amount = Values.asDouble(args.get(1));
        if (amount < 0.0) {
            damageable.setHealth(damageable.getMaxHealth());
        } else if (amount > 0.0) {
            damageable.heal(amount);
        }
        return null;
    }

    private Object particle(ScriptContext context, List<Object> args) {
        arity("particle", args, 2, 5);
        Particle particle = resolveParticle(Values.asString(args.get(0)));
        Location location = withWorld(asLocation(args.get(1)), context);
        int count = args.size() >= 3 ? Math.max(0, Values.asInt(args.get(2))) : 1;
        double spread = args.size() >= 4 ? Values.asDouble(args.get(3)) : 0.0;
        double speed = args.size() >= 5 ? Values.asDouble(args.get(4)) : 0.0;
        location.getWorld().spawnParticle(particle, location, count, spread, spread, spread, speed);
        return null;
    }

    private Object ring(ScriptContext context, List<Object> args) {
        arity("ring", args, 4, 4);
        Particle particle = resolveParticle(Values.asString(args.get(0)));
        Location location = withWorld(asLocation(args.get(1)), context);
        double radius = Math.max(0.0, Values.asDouble(args.get(2)));
        int points = Math.max(1, Math.min(512, Values.asInt(args.get(3))));
        World world = location.getWorld();
        double y = location.getY() + 0.1;
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0 * i) / points;
            double x = location.getX() + Math.cos(angle) * radius;
            double z = location.getZ() + Math.sin(angle) * radius;
            world.spawnParticle(particle, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        return null;
    }

    private Object sound(ScriptContext context, List<Object> args) {
        arity("sound", args, 2, 4);
        Sound sound = resolveSound(Values.asString(args.get(0)));
        Location location = withWorld(asLocation(args.get(1)), context);
        float volume = args.size() >= 3 ? (float) Values.asDouble(args.get(2)) : 1.0f;
        float pitch = args.size() >= 4 ? (float) Values.asDouble(args.get(3)) : 1.0f;
        location.getWorld().playSound(location, sound, volume, pitch);
        return null;
    }

    private Object potion(ScriptContext context, List<Object> args) {
        arity("potion", args, 3, 4);
        if (!(args.get(0) instanceof LivingEntity living)) {
            throw new ScriptRuntimeException("potion() expects a living entity");
        }
        PotionEffectType type = resolvePotion(Values.asString(args.get(1)));
        int duration = Math.max(1, Values.asInt(args.get(2)));
        int amplifier = args.size() >= 4 ? Math.max(0, Values.asInt(args.get(3))) : 0;
        living.addPotionEffect(new PotionEffect(type, duration, amplifier, false, true, true));
        return null;
    }

    private Object velocity(ScriptContext context, List<Object> args) {
        arity("velocity", args, 4, 4);
        Entity entity = asEntity(args.get(0), "velocity");
        entity.setVelocity(new Vector(
                Values.asDouble(args.get(1)),
                Values.asDouble(args.get(2)),
                Values.asDouble(args.get(3))
        ));
        return null;
    }

    private Object push(ScriptContext context, List<Object> args) {
        arity("push", args, 2, 2);
        Entity entity = asEntity(args.get(0), "push");
        Player player = context.player();
        if (player == null) {
            throw new ScriptRuntimeException("push() requires a player context");
        }
        double power = Values.asDouble(args.get(1));
        Vector direction = entity.getLocation().toVector().subtract(player.getLocation().toVector());
        direction.setY(0.0);
        if (direction.lengthSquared() < 0.0001) {
            direction = player.getLocation().getDirection().setY(0.0);
        }
        if (direction.lengthSquared() < 0.0001) {
            direction = new Vector(0, 0, 1);
        }
        direction.normalize().multiply(power).setY(0.35);
        entity.setVelocity(direction);
        return null;
    }

    private Object pull(ScriptContext context, List<Object> args) {
        arity("pull", args, 2, 2);
        Entity entity = asEntity(args.get(0), "pull");
        Player player = context.player();
        if (player == null) {
            throw new ScriptRuntimeException("pull() requires a player context");
        }
        double power = Values.asDouble(args.get(1));
        Vector direction = player.getLocation().toVector().subtract(entity.getLocation().toVector());
        direction.setY(0.0);
        if (direction.lengthSquared() < 0.0001) {
            direction = player.getLocation().getDirection().setY(0.0).multiply(-1.0);
        }
        if (direction.lengthSquared() < 0.0001) {
            direction = new Vector(0, 0, 1);
        }
        direction.normalize().multiply(power).setY(0.25);
        entity.setVelocity(direction);
        return null;
    }

    private Object rotate(ScriptContext context, List<Object> args) {
        arity("rotate", args, 3, 3);
        Entity entity = asEntity(args.get(0), "rotate");
        Location location = entity.getLocation().clone();
        location.setYaw((float) Values.asDouble(args.get(1)));
        location.setPitch((float) Values.asDouble(args.get(2)));
        entity.teleport(location);
        return location;
    }

    private Object face(ScriptContext context, List<Object> args) {
        arity("face", args, 2, 2);
        Entity entity = asEntity(args.get(0), "face");
        Location target = withWorld(asLocation(args.get(1)), context);
        Location location = entity.getLocation().clone();
        Vector direction = target.toVector().subtract(
                entity instanceof LivingEntity living ? living.getEyeLocation().toVector() : location.toVector());
        if (direction.lengthSquared() > 0.000001) {
            location.setDirection(direction);
        }
        entity.teleport(location);
        return location;
    }

    private Object shoot(ScriptContext context, List<Object> args) {
        arity("shoot", args, 3, 4);
        Entity shooter = asEntity(args.get(0), "shoot");
        EntityType type = resolveEntityType(Values.asString(args.get(1)));
        double speed = Math.max(0.0, Values.asDouble(args.get(2)));
        double spread = args.size() >= 4 ? Math.max(0.0, Values.asDouble(args.get(3))) : 0.0;
        Location origin = shooter instanceof LivingEntity living ? living.getEyeLocation() : shooter.getLocation();
        Entity spawned = origin.getWorld().spawnEntity(origin, type);
        if (spawned instanceof Projectile projectile
                && shooter instanceof org.bukkit.projectiles.ProjectileSource source) {
            projectile.setShooter(source);
        }
        Vector velocity = origin.getDirection().normalize().multiply(speed);
        if (spread > 0.0) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            velocity.add(new Vector(
                    random.nextDouble(-spread, spread),
                    random.nextDouble(-spread, spread),
                    random.nextDouble(-spread, spread)));
        }
        spawned.setVelocity(velocity);
        return spawned;
    }

    private Object inventoryClear(ScriptContext context, List<Object> args) {
        arity("inventory_clear", args, 1, 1);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("inventory_clear() expects a player");
        }
        player.getInventory().clear();
        return null;
    }

    private Object teleport(ScriptContext context, List<Object> args) {
        arity("teleport", args, 2, 2);
        Entity entity = asEntity(args.get(0), "teleport");
        Location location = withWorld(asLocation(args.get(1)), context);
        entity.teleport(location);
        return null;
    }

    private Object teleportSelf(ScriptContext context, List<Object> args) {
        arity("teleport_self", args, 1, 1);
        Player player = context.player();
        if (player == null) {
            throw new ScriptRuntimeException("teleport_self() requires a player context");
        }
        Location location = withWorld(asLocation(args.get(0)), context);
        player.teleport(location);
        return null;
    }

    private Object summon(ScriptContext context, List<Object> args) {
        arity("summon", args, 2, 2);
        EntityType type = resolveEntityType(Values.asString(args.get(0)));
        Location location = withWorld(asLocation(args.get(1)), context);
        return location.getWorld().spawnEntity(location, type);
    }

    private Object lightning(ScriptContext context, List<Object> args) {
        arity("lightning", args, 1, 1);
        Location location = withWorld(asLocation(args.get(0)), context);
        location.getWorld().strikeLightningEffect(location);
        return null;
    }

    private Object loc(ScriptContext context, List<Object> args) {
        arity("loc", args, 3, 3);
        return new Location(
                context.world(),
                Values.asDouble(args.get(0)),
                Values.asDouble(args.get(1)),
                Values.asDouble(args.get(2))
        );
    }

    private Object offset(ScriptContext context, List<Object> args) {
        arity("offset", args, 4, 4);
        Location location = withWorld(asLocation(args.get(0)), context);
        return location.clone().add(
                Values.asDouble(args.get(1)),
                Values.asDouble(args.get(2)),
                Values.asDouble(args.get(3))
        );
    }

    private Object distance(ScriptContext context, List<Object> args) {
        arity("distance", args, 2, 2);
        return asLocation(args.get(0)).distance(asLocation(args.get(1)));
    }

    private Object entitiesNear(ScriptContext context, List<Object> args) {
        arity("entities_near", args, 2, 2);
        Location location = withWorld(asLocation(args.get(0)), context);
        double radius = Math.max(0.0, Values.asDouble(args.get(1)));
        Collection<Entity> nearby = location.getWorld().getNearbyEntities(location, radius, radius, radius);
        List<Object> result = new ArrayList<>();
        Player self = context.player();
        for (Entity entity : nearby) {
            if (entity instanceof LivingEntity && !(entity instanceof ArmorStand) && !entity.equals(self)) {
                result.add(entity);
            }
        }
        return result;
    }

    private Object stateGet(ScriptContext context, List<Object> args) {
        arity("state_get", args, 1, 2);
        String key = Values.asString(args.get(0));
        Object defaultValue = args.size() >= 2 ? args.get(1) : 0.0;
        Player player = context.player();
        if (player == null) {
            return defaultValue;
        }
        return PlayerState.get(player, context.scriptName(), key, defaultValue);
    }

    private Object stateSet(ScriptContext context, List<Object> args) {
        arity("state_set", args, 2, 3);
        String key = Values.asString(args.get(0));
        Player player = context.player();
        if (player == null) {
            return null;
        }
        PlayerState.set(player, context.scriptName(), key, args.get(1), expiryMillis(args, 2));
        return null;
    }

    private Object stateHas(ScriptContext context, List<Object> args) {
        arity("state_has", args, 1, 1);
        Player player = context.player();
        return player != null && PlayerState.has(player, context.scriptName(), Values.asString(args.get(0)));
    }

    private Object stateRemove(ScriptContext context, List<Object> args) {
        arity("state_remove", args, 1, 1);
        Player player = context.player();
        if (player == null) {
            return false;
        }
        String key = Values.asString(args.get(0));
        boolean existed = PlayerState.has(player, context.scriptName(), key);
        PlayerState.remove(player, context.scriptName(), key);
        return existed;
    }

    private static double ttlSeconds(List<Object> args, int index) {
        return args.size() > index ? Math.max(0.0, Values.asDouble(args.get(index))) : 0.0;
    }

    private static long expiryMillis(List<Object> args, int index) {
        double ttl = ttlSeconds(args, index);
        return ttl > 0.0 ? System.currentTimeMillis() + (long) Math.ceil(ttl * 1000.0) : 0L;
    }

    private Object itemId(ScriptContext context, List<Object> args) {
        arity("item_id", args, 0, 0);
        ItemStack item = context.item();
        if (item == null) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        return meta == null ? null
                : meta.getPersistentDataContainer().get(ItemKeys.ITEM_ID, PersistentDataType.STRING);
    }

    private Object hasPermission(ScriptContext context, List<Object> args) {
        arity("has_permission", args, 1, 2);
        Player player;
        String node;
        if (args.size() == 2) {
            if (!(args.get(0) instanceof Player explicit)) {
                throw new ScriptRuntimeException("has_permission() expects a player as first argument");
            }
            player = explicit;
            node = Values.asString(args.get(1));
        } else {
            player = context.player();
            node = Values.asString(args.get(0));
        }
        return player == null || player.hasPermission(node);
    }

    private Object tell(ScriptContext context, List<Object> args) {
        arity("tell", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("tell() expects a player");
        }
        player.sendMessage(component(Values.toDisplayString(args.get(1)), player));
        return null;
    }

    private Object broadcast(ScriptContext context, List<Object> args) {
        arity("broadcast", args, 1, 1);
        String text = Values.toDisplayString(args.get(0));
        for (Player player : context.plugin().getServer().getOnlinePlayers()) {
            player.sendMessage(component(text, player));
        }
        return null;
    }

    private Object explosion(ScriptContext context, List<Object> args) {
        arity("explosion", args, 2, 4);
        Location location = withWorld(asLocation(args.get(0)), context);
        float power = (float) Math.max(0.0, Math.min(20.0, Values.asDouble(args.get(1))));
        boolean fire = args.size() >= 3 && Values.truthy(args.get(2));
        boolean breakBlocks = args.size() >= 4 && Values.truthy(args.get(3));
        location.getWorld().createExplosion(location, power, fire, breakBlocks);
        return null;
    }

    private Object feed(ScriptContext context, List<Object> args) {
        arity("feed", args, 2, 3);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("feed() expects a player");
        }
        int amount = Values.asInt(args.get(1));
        int food = Math.max(0, Math.min(20, player.getFoodLevel() + amount));
        player.setFoodLevel(food);
        if (args.size() >= 3) {
            float saturation = (float) Math.max(0.0, Math.min(20.0, Values.asDouble(args.get(2))));
            player.setSaturation(saturation);
        }
        return (double) food;
    }

    private Object title(ScriptContext context, List<Object> args) {
        arity("title", args, 1, 5);
        Player player = context.player();
        if (player == null) {
            throw new ScriptRuntimeException("title() requires a player context");
        }
        Component title = component(Values.toDisplayString(args.get(0)), player);
        Component subtitle = args.size() >= 2
                ? component(Values.toDisplayString(args.get(1)), player)
                : Component.empty();
        long fadeIn = args.size() >= 3 ? Math.max(0L, Values.asInt(args.get(2))) : 10L;
        long stay = args.size() >= 4 ? Math.max(1L, Values.asInt(args.get(3))) : 40L;
        long fadeOut = args.size() >= 5 ? Math.max(0L, Values.asInt(args.get(4))) : 10L;
        player.showTitle(Title.title(title, subtitle, Title.Times.times(
                Duration.ofMillis(fadeIn * 50L),
                Duration.ofMillis(stay * 50L),
                Duration.ofMillis(fadeOut * 50L)
        )));
        return null;
    }

    private Object log(ScriptContext context, List<Object> args) {
        arity("log", args, 1, 1);
        context.plugin().getLogger().info("[DarkScript:" + context.scriptName() + "] "
                + Values.toDisplayString(args.get(0)));
        return null;
    }

    private Object entityCategory(ScriptContext context, List<Object> args) {
        arity("entity_category", args, 1, 1);
        return category(asEntity(args.get(0), "entity_category"));
    }

    private Object soulCap(ScriptContext context, List<Object> args) {
        arity("soul_cap", args, 1, 1);
        Entity entity = asEntity(args.get(0), "soul_cap");
        return switch (category(entity)) {
            case "boss" -> 9999.0;
            case "peaceful" -> 1.0;
            default -> 2.0;
        };
    }

    private Object nearestEntity(ScriptContext context, List<Object> args) {
        arity("nearest_entity", args, 2, 2);
        Location location = withWorld(asLocation(args.get(0)), context);
        double radius = Math.max(0.0, Values.asDouble(args.get(1)));
        Entity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        Player self = context.player();
        for (Entity entity : location.getWorld().getNearbyEntities(location, radius, radius, radius)) {
            if (!(entity instanceof LivingEntity) || entity instanceof ArmorStand || entity.equals(self)) {
                continue;
            }
            double distance = entity.getLocation().distanceSquared(location);
            if (distance < nearestDistance) {
                nearest = entity;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    private Object rayTarget(ScriptContext context, List<Object> args) {
        arity("ray_target", args, 2, 2);
        Entity entity = asEntity(args.get(0), "ray_target");
        double range = Math.max(0.0, Values.asDouble(args.get(1)));
        Location eye = entity instanceof LivingEntity living
                ? living.getEyeLocation()
                : entity.getLocation().add(0, entity.getHeight() * 0.8, 0);
        Vector direction = entity.getLocation().getDirection();
        RayTraceResult entityHit = entity.getWorld().rayTraceEntities(
                eye, direction, range, 0.35,
                candidate -> candidate != entity
                        && candidate instanceof LivingEntity
                        && !(candidate instanceof ArmorStand)
        );
        if (entityHit == null || entityHit.getHitEntity() == null) {
            return null;
        }
        RayTraceResult blockHit = entity.getWorld().rayTraceBlocks(eye, direction, range);
        if (blockHit != null && blockHit.getHitPosition().distanceSquared(eye.toVector())
                < entityHit.getHitPosition().distanceSquared(eye.toVector())) {
            return null;
        }
        return entityHit.getHitEntity();
    }

    private Object rayBlock(ScriptContext context, List<Object> args) {
        arity("ray_block", args, 2, 2);
        Entity entity = asEntity(args.get(0), "ray_block");
        double range = Math.max(0.0, Values.asDouble(args.get(1)));
        Location eye = entity instanceof LivingEntity living ? living.getEyeLocation() : entity.getLocation();
        RayTraceResult hit = entity.getWorld().rayTraceBlocks(eye, entity.getLocation().getDirection(), range);
        return hit == null || hit.getHitBlock() == null
                ? null
                : hit.getHitBlock().getLocation().add(0.5, 0.5, 0.5);
    }

    private Object lineOfSight(ScriptContext context, List<Object> args) {
        arity("line_of_sight", args, 2, 2);
        Location from = withWorld(asLocation(args.get(0)), context);
        Location to = withWorld(asLocation(args.get(1)), context);
        if (from.getWorld() != to.getWorld()) {
            return false;
        }
        Vector direction = to.toVector().subtract(from.toVector());
        double distance = direction.length();
        if (distance < 0.001) {
            return true;
        }
        RayTraceResult hit = from.getWorld().rayTraceBlocks(from, direction.normalize(), distance);
        return hit == null || hit.getHitBlock() == null;
    }

    private Object entityVelocity(ScriptContext context, List<Object> args) {
        arity("entity_velocity", args, 1, 1);
        Vector velocity = asEntity(args.get(0), "entity_velocity").getVelocity();
        return List.of(velocity.getX(), velocity.getY(), velocity.getZ());
    }

    private Object entityStateGet(ScriptContext context, List<Object> args) {
        arity("entity_state_get", args, 2, 3);
        Entity entity = asEntity(args.get(0), "entity_state_get");
        String key = Values.asString(args.get(1));
        Object defaultValue = args.size() >= 3 ? args.get(2) : 0.0;
        return EntityState.get(entity, context.scriptName(), key, defaultValue);
    }

    private Object entityStateSet(ScriptContext context, List<Object> args) {
        arity("entity_state_set", args, 3, 4);
        Entity entity = asEntity(args.get(0), "entity_state_set");
        EntityState.set(entity, context.scriptName(), Values.asString(args.get(1)), args.get(2),
                expiryMillis(args, 3));
        return null;
    }

    private Object entityStateHas(ScriptContext context, List<Object> args) {
        arity("entity_state_has", args, 2, 2);
        Entity entity = asEntity(args.get(0), "entity_state_has");
        return EntityState.has(entity, context.scriptName(), Values.asString(args.get(1)));
    }

    private Object entityStateRemove(ScriptContext context, List<Object> args) {
        arity("entity_state_remove", args, 2, 2);
        Entity entity = asEntity(args.get(0), "entity_state_remove");
        String key = Values.asString(args.get(1));
        boolean existed = EntityState.has(entity, context.scriptName(), key);
        EntityState.remove(entity, context.scriptName(), key);
        return existed;
    }

    private Object stateAdd(ScriptContext context, List<Object> args) {
        arity("state_add", args, 2, 3);
        Player player = requirePlayer(context, "state_add");
        String key = Values.asString(args.get(0));
        Object current = PlayerState.get(player, context.scriptName(), key, 0.0);
        double value = Values.asDouble(current) + Values.asDouble(args.get(1));
        PlayerState.set(player, context.scriptName(), key, value, expiryMillis(args, 2));
        return value;
    }

    private Object entityStateAdd(ScriptContext context, List<Object> args) {
        arity("entity_state_add", args, 3, 4);
        Entity entity = asEntity(args.get(0), "entity_state_add");
        String key = Values.asString(args.get(1));
        Object current = EntityState.get(entity, context.scriptName(), key, 0.0);
        double value = Values.asDouble(current) + Values.asDouble(args.get(2));
        EntityState.set(entity, context.scriptName(), key, value, expiryMillis(args, 3));
        return value;
    }

    private Object globalStateGet(ScriptContext context, List<Object> args) {
        arity("global_state_get", args, 1, 2);
        String key = Values.asString(args.get(0));
        return globals.get(key, args.size() >= 2 ? args.get(1) : null);
    }

    private Object globalStateSet(ScriptContext context, List<Object> args) {
        arity("global_state_set", args, 2, 3);
        globals.set(Values.asString(args.get(0)), args.get(1), ttlSeconds(args, 2));
        return null;
    }

    private Object globalStateHas(ScriptContext context, List<Object> args) {
        arity("global_state_has", args, 1, 1);
        return globals.has(Values.asString(args.get(0)));
    }

    private Object globalStateRemove(ScriptContext context, List<Object> args) {
        arity("global_state_remove", args, 1, 1);
        return globals.remove(Values.asString(args.get(0)));
    }

    private Object globalStateAdd(ScriptContext context, List<Object> args) {
        arity("global_state_add", args, 2, 3);
        return globals.add(Values.asString(args.get(0)), Values.asDouble(args.get(1)), ttlSeconds(args, 2));
    }

    private Object giveItem(ScriptContext context, List<Object> args) {
        arity("give_item", args, 2, 3);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("give_item() expects a player");
        }
        ItemRegistry registry = items.get();
        String itemSpec = Values.asString(args.get(1));
        int amount = args.size() >= 3 ? Math.max(1, Values.asInt(args.get(2))) : 1;
        ItemStack prototype = buildItemSpec(registry, itemSpec, player);
        int maxStack = Math.max(1, prototype.getMaxStackSize());
        int remaining = amount;
        while (remaining > 0) {
            int stackAmount = Math.min(remaining, maxStack);
            ItemStack stack = prototype.clone();
            stack.setAmount(stackAmount);
            for (ItemStack leftover : player.getInventory().addItem(stack).values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
            remaining -= stackAmount;
        }
        return (double) amount;
    }

    /**
     * Resolves either a DarkSnow item id or a Bukkit material name (optionally
     * {@code minecraft:} prefixed). Returns a fresh stack.
     */
    private ItemStack buildItemSpec(ItemRegistry registry, String spec, Player player) {
        if (registry != null && registry.get(spec).isPresent()) {
            return registry.create(spec, player);
        }
        BlockRegistry blockRegistry = blocks.get();
        if (blockRegistry != null && blockRegistry.get(spec).isPresent()) {
            return blockRegistry.create(spec, player);
        }
        FurnitureRegistry furnitureRegistry = furniture.get();
        if (furnitureRegistry != null && furnitureRegistry.get(spec).isPresent()) {
            return furnitureRegistry.create(spec, player);
        }
        Material material = matchMaterial(spec);
        if (material == null || !material.isItem()) {
            throw new ScriptRuntimeException("Unknown item or material '" + spec + "'");
        }
        return new ItemStack(material);
    }

    private Object openGui(ScriptContext context, List<Object> args) {
        arity("open_gui", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("open_gui() expects a player");
        }
        GuiService guiService = guis.get();
        String guiId = Values.asString(args.get(1));
        return guiService != null && guiService.open(player, guiId);
    }

    private Object closeGui(ScriptContext context, List<Object> args) {
        arity("close_gui", args, 1, 1);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("close_gui() expects a player");
        }
        player.closeInventory();
        return true;
    }

    private Object glyph(ScriptContext context, List<Object> args) {
        arity("glyph", args, 1, 1);
        return GlyphRegistry.glyph(Values.asString(args.get(0)));
    }

    private Object customBlockId(ScriptContext context, List<Object> args) {
        arity("custom_block_id", args, 1, 1);
        Location location = withWorld(asLocation(args.get(0)), context);
        BlockRegistry registry = blocks.get();
        if (registry == null) {
            return null;
        }
        return registry.idAt(location.getBlock());
    }

    private Object setCustomBlock(ScriptContext context, List<Object> args) {
        arity("set_custom_block", args, 2, 2);
        Location location = withWorld(asLocation(args.get(0)), context);
        BlockRegistry registry = blocks.get();
        String id = Values.asString(args.get(1));
        if (registry == null) {
            return false;
        }
        CustomBlock definition = registry.get(id).orElseThrow(() ->
                new ScriptRuntimeException("set_custom_block(): unknown block '" + id + "'"));
        registry.place(location.getBlock(), definition);
        return true;
    }

    private static Material matchMaterial(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        Material direct = Material.matchMaterial(value);
        if (direct != null) {
            return direct;
        }
        String upper = value.toUpperCase(Locale.ROOT).replace(' ', '_');
        while (upper.startsWith("MINECRAFT:")) {
            upper = upper.substring("MINECRAFT:".length());
        }
        if (upper.contains(":")) {
            String last = upper.substring(upper.indexOf(':') + 1);
            direct = Material.matchMaterial(last);
            return direct != null ? direct : Material.matchMaterial(upper);
        }
        direct = Material.matchMaterial(upper);
        if (direct != null) {
            return direct;
        }
        try {
            return Material.valueOf(upper);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean itemMatches(ItemStack stack, String spec, ItemRegistry registry) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        if (registry != null) {
            String id = registry.idOf(stack);
            if (id != null) {
                return id.equalsIgnoreCase(spec);
            }
        }
        Material material = matchMaterial(spec);
        return material != null && stack.getType() == material;
    }

    private Object countItem(ScriptContext context, List<Object> args) {
        arity("count_item", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("count_item() expects a player");
        }
        ItemRegistry registry = items.get();
        String spec = Values.asString(args.get(1));
        int count = 0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (itemMatches(stack, spec, registry)) {
                count += stack.getAmount();
            }
        }
        return (double) count;
    }

    private Object takeItem(ScriptContext context, List<Object> args) {
        arity("take_item", args, 2, 3);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("take_item() expects a player");
        }
        ItemRegistry registry = items.get();
        String spec = Values.asString(args.get(1));
        int requested = args.size() >= 3 ? Math.max(1, Values.asInt(args.get(2))) : 1;
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        int removed = 0;
        for (int slot = 0; slot < contents.length && removed < requested; slot++) {
            ItemStack stack = contents[slot];
            if (!itemMatches(stack, spec, registry)) {
                continue;
            }
            int take = Math.min(requested - removed, stack.getAmount());
            removed += take;
            if (take >= stack.getAmount()) {
                inventory.setItem(slot, null);
            } else {
                stack.setAmount(stack.getAmount() - take);
                inventory.setItem(slot, stack);
            }
        }
        return (double) removed;
    }

    private Object inventoryContains(ScriptContext context, List<Object> args) {
        arity("inventory_contains", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("inventory_contains() expects a player");
        }
        ItemRegistry registry = items.get();
        String spec = Values.asString(args.get(1));
        for (ItemStack stack : player.getInventory().getContents()) {
            if (itemMatches(stack, spec, registry)) {
                return true;
            }
        }
        return false;
    }

    private Object inventoryQuantity(ScriptContext context, List<Object> args) {
        arity("inventory_quantity", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("inventory_quantity() expects a player");
        }
        ItemRegistry registry = items.get();
        String spec = Values.asString(args.get(1));
        int count = 0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (itemMatches(stack, spec, registry)) {
                count += stack.getAmount();
            }
        }
        return (double) count;
    }

    private static EquipmentSlot resolveSlot(String raw) {
        String slot = raw == null ? "hand" : raw.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return switch (slot) {
            case "hand", "main_hand", "mainhand" -> EquipmentSlot.HAND;
            case "offhand", "off_hand", "shield" -> EquipmentSlot.OFF_HAND;
            case "head", "helmet", "armor_head" -> EquipmentSlot.HEAD;
            case "chest", "chestplate", "body" -> EquipmentSlot.CHEST;
            case "legs", "leggings", "leg" -> EquipmentSlot.LEGS;
            case "feet", "boots", "foot" -> EquipmentSlot.FEET;
            default -> throw new ScriptRuntimeException("Unknown equipment slot '" + raw + "'");
        };
    }

    private Object equipItem(ScriptContext context, List<Object> args) {
        arity("equip_item", args, 2, 3);
        if (!(args.get(0) instanceof LivingEntity living)) {
            throw new ScriptRuntimeException("equip_item() expects a living entity");
        }
        ItemRegistry registry = items.get();
        Object spec = args.get(1);
        ItemStack stack;
        if (spec instanceof ItemStack given) {
            stack = given.clone();
        } else {
            stack = buildItemSpec(registry, Values.asString(spec), living instanceof Player p ? p : context.player());
        }
        EquipmentSlot slot = resolveSlot(args.size() >= 3 ? Values.asString(args.get(2)) : "hand");
        if (living.getEquipment() == null) {
            return false;
        }
        living.getEquipment().setItem(slot, stack);
        return true;
    }

    private Object unequipItem(ScriptContext context, List<Object> args) {
        arity("unequip_item", args, 1, 2);
        if (!(args.get(0) instanceof LivingEntity living)) {
            throw new ScriptRuntimeException("unequip_item() expects a living entity");
        }
        EquipmentSlot slot = resolveSlot(args.size() >= 2 ? Values.asString(args.get(1)) : "hand");
        if (living.getEquipment() == null) {
            return false;
        }
        living.getEquipment().setItem(slot, null);
        return true;
    }

    private Object dropItem(ScriptContext context, List<Object> args) {
        arity("drop_item", args, 2, 3);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("drop_item() expects a player");
        }
        ItemRegistry registry = items.get();
        String spec = Values.asString(args.get(1));
        int amount = args.size() >= 3 ? Math.max(1, Values.asInt(args.get(2))) : 1;
        ItemStack stack = buildItemSpec(registry, spec, player);
        stack.setAmount(Math.min(amount, Math.max(1, stack.getMaxStackSize())));
        player.getWorld().dropItemNaturally(player.getLocation(), stack);
        return (double) stack.getAmount();
    }

    private Object itemInHand(ScriptContext context, List<Object> args) {
        arity("item_in_hand", args, 1, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("item_in_hand() expects a player");
        }
        boolean offhand = args.size() >= 2 && Values.truthy(args.get(1));
        return offhand ? player.getInventory().getItemInOffHand() : player.getInventory().getItemInMainHand();
    }

    private Object blockType(ScriptContext context, List<Object> args) {
        arity("block_type", args, 1, 1);
        return withWorld(asLocation(args.get(0)), context).getBlock().getType().name();
    }

    private Object setBlock(ScriptContext context, List<Object> args) {
        arity("set_block", args, 2, 3);
        Location location = withWorld(asLocation(args.get(0)), context);
        Material material = Material.matchMaterial(Values.asString(args.get(1)));
        if (material == null || !material.isBlock()) {
            throw new ScriptRuntimeException("set_block(): unknown block material '"
                    + Values.asString(args.get(1)) + "'");
        }
        boolean physics = args.size() < 3 || Values.truthy(args.get(2));
        Block block = location.getBlock();
        BlockRegistry blockRegistry = blocks.get();
        if (blockRegistry != null && blockRegistry.idAt(block) != null) {
            blockRegistry.removeAt(block);
        }
        block.setType(material, physics);
        return null;
    }

    private Object breakBlock(ScriptContext context, List<Object> args) {
        arity("break_block", args, 1, 2);
        Location location = withWorld(asLocation(args.get(0)), context);
        boolean drops = args.size() < 2 || Values.truthy(args.get(1));
        Block block = location.getBlock();
        BlockRegistry blockRegistry = blocks.get();
        if (blockRegistry != null && blockRegistry.idAt(block) != null) {
            blockRegistry.removeAt(block);
        }
        ScriptDamage.enter();
        try {
            if (drops) {
                block.breakNaturally();
            } else {
                block.setType(Material.AIR, false);
            }
        } finally {
            ScriptDamage.exit();
        }
        return null;
    }

    private Object setHealth(ScriptContext context, List<Object> args) {
        arity("set_health", args, 2, 2);
        if (!(args.get(0) instanceof Damageable damageable)) {
            throw new ScriptRuntimeException("set_health() expects a living entity");
        }
        double health = Math.max(0.0, Math.min(damageable.getMaxHealth(), Values.asDouble(args.get(1))));
        damageable.setHealth(health);
        return null;
    }

    private Object kill(ScriptContext context, List<Object> args) {
        arity("kill", args, 1, 1);
        Entity entity = asEntity(args.get(0), "kill");
        if (entity instanceof Damageable damageable) {
            damageable.setHealth(0.0);
        } else {
            entity.remove();
        }
        return null;
    }

    private Object setFire(ScriptContext context, List<Object> args) {
        arity("set_fire", args, 2, 2);
        asEntity(args.get(0), "set_fire").setFireTicks(Math.max(0, Values.asInt(args.get(1))));
        return null;
    }

    private Object clearPotions(ScriptContext context, List<Object> args) {
        arity("clear_potions", args, 1, 1);
        if (args.get(0) instanceof LivingEntity living) {
            living.clearActivePotionEffects();
        } else {
            throw new ScriptRuntimeException("clear_potions() expects a living entity");
        }
        return null;
    }

    private Object hasPotion(ScriptContext context, List<Object> args) {
        arity("has_potion", args, 2, 2);
        if (!(args.get(0) instanceof LivingEntity living)) {
            throw new ScriptRuntimeException("has_potion() expects a living entity");
        }
        return living.hasPotionEffect(resolvePotion(Values.asString(args.get(1))));
    }

    private Object wave(ScriptContext context, List<Object> args) {
        arity("wave", args, 5, 8);
        Particle particle = resolveParticle(Values.asString(args.get(0)));
        Location center = withWorld(asLocation(args.get(1)), context);
        double start = Values.asDouble(args.get(2));
        double end = Values.asDouble(args.get(3));
        int duration = Math.max(1, Values.asInt(args.get(4)));
        int points = args.size() >= 6 ? Values.asInt(args.get(5)) : 32;
        int rings = args.size() >= 7 ? Values.asInt(args.get(6)) : 3;
        double yOffset = args.size() >= 8 ? Values.asDouble(args.get(7)) : 0.1;
        effects.wave(particle, center, start, end, duration, points, rings, yOffset);
        return null;
    }

    private Object beam(ScriptContext context, List<Object> args) {
        arity("beam", args, 4, 5);
        Particle particle = resolveParticle(Values.asString(args.get(0)));
        Location from = withWorld(asLocation(args.get(1)), context);
        Location to = withWorld(asLocation(args.get(2)), context);
        int points = Math.max(2, Math.min(256, Values.asInt(args.get(3))));
        double spread = args.size() >= 5 ? Values.asDouble(args.get(4)) : 0.0;
        World world = from.getWorld();
        for (int i = 0; i < points; i++) {
            double t = i / (double) (points - 1);
            double x = from.getX() + (to.getX() - from.getX()) * t;
            double y = from.getY() + (to.getY() - from.getY()) * t;
            double z = from.getZ() + (to.getZ() - from.getZ()) * t;
            world.spawnParticle(particle, x, y, z, 1, spread, spread, spread, 0.0);
        }
        return null;
    }

    private Object helix(ScriptContext context, List<Object> args) {
        arity("helix", args, 4, 6);
        Particle particle = resolveParticle(Values.asString(args.get(0)));
        Location center = withWorld(asLocation(args.get(1)), context);
        double radius = Math.max(0.0, Values.asDouble(args.get(2)));
        double height = Values.asDouble(args.get(3));
        int points = args.size() >= 5 ? Math.max(2, Math.min(256, Values.asInt(args.get(4)))) : 32;
        double turns = args.size() >= 6 ? Values.asDouble(args.get(5)) : 2.0;
        World world = center.getWorld();
        for (int i = 0; i < points; i++) {
            double t = i / (double) (points - 1);
            double angle = Math.PI * 2.0 * turns * t;
            double x = center.getX() + Math.cos(angle) * radius;
            double y = center.getY() + height * t;
            double z = center.getZ() + Math.sin(angle) * radius;
            world.spawnParticle(particle, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        return null;
    }

    private Object sphere(ScriptContext context, List<Object> args) {
        arity("sphere", args, 3, 4);
        Particle particle = resolveParticle(Values.asString(args.get(0)));
        Location center = withWorld(asLocation(args.get(1)), context);
        double radius = Math.max(0.0, Values.asDouble(args.get(2)));
        int points = args.size() >= 4 ? Math.max(4, Math.min(256, Values.asInt(args.get(3)))) : 32;
        World world = center.getWorld();
        double goldenAngle = Math.PI * (3.0 - Math.sqrt(5.0));
        for (int i = 0; i < points; i++) {
            double y = points == 1 ? 0.0 : 1.0 - 2.0 * i / (points - 1);
            double ringRadius = Math.sqrt(Math.max(0.0, 1.0 - y * y));
            double angle = goldenAngle * i;
            double x = Math.cos(angle) * ringRadius * radius;
            double z = Math.sin(angle) * ringRadius * radius;
            world.spawnParticle(particle, center.getX() + x, center.getY() + y * radius, center.getZ() + z,
                    1, 0.0, 0.0, 0.0, 0.0);
        }
        return null;
    }

    private static String category(Entity entity) {
        if (isBoss(entity)) {
            return "boss";
        }
        if (entity instanceof Monster) {
            return "hostile";
        }
        EntityType type = entity.getType();
        if (NEUTRAL_TYPES.contains(type)) {
            return "neutral";
        }
        if (entity instanceof org.bukkit.entity.Animals
                || entity instanceof org.bukkit.entity.AbstractVillager
                || entity instanceof WaterMob
                || type == EntityType.ALLAY
                || type == EntityType.BAT) {
            return "peaceful";
        }
        return "neutral";
    }

    private static boolean isBoss(Entity entity) {
        return entity instanceof Boss || BOSS_TYPES.contains(entity.getType());
    }

    private static final java.util.Set<EntityType> BOSS_TYPES = java.util.Set.of(
            EntityType.ENDER_DRAGON,
            EntityType.WITHER,
            EntityType.WARDEN,
            EntityType.ELDER_GUARDIAN
    );

    private static final java.util.Set<EntityType> NEUTRAL_TYPES = java.util.Set.of(
            EntityType.WOLF,
            EntityType.POLAR_BEAR,
            EntityType.BEE,
            EntityType.LLAMA,
            EntityType.TRADER_LLAMA,
            EntityType.PANDA,
            EntityType.OCELOT,
            EntityType.CAT,
            EntityType.GOAT,
            EntityType.HORSE,
            EntityType.DONKEY,
            EntityType.MULE,
            EntityType.SKELETON_HORSE,
            EntityType.ZOMBIE_HORSE,
            EntityType.IRON_GOLEM,
            EntityType.SNOW_GOLEM,
            EntityType.DOLPHIN
    );

    private Object math1(String name, List<Object> args, java.util.function.DoubleUnaryOperator operator) {
        arity(name, args, 1, 1);
        return operator.applyAsDouble(Values.asDouble(args.get(0)));
    }

    private static Player requirePlayer(ScriptContext context, String function) {
        Player player = context.player();
        if (player == null) {
            throw new ScriptRuntimeException(function + "() requires a player context");
        }
        return player;
    }

    private static void arity(String name, List<Object> args, int min, int max) {
        if (args.size() < min || args.size() > max) {
            String expected = min == max ? Integer.toString(min) : min + ".." + max;
            throw new ScriptRuntimeException(name + "() expects " + expected + " argument(s), got " + args.size());
        }
    }

    private static Entity asEntity(Object value, String function) {
        if (value instanceof Entity entity) {
            return entity;
        }
        throw new ScriptRuntimeException(function + "() expects an entity, got " + Values.typeName(value));
    }

    private static Location asLocation(Object value) {
        if (value instanceof Location location) {
            return location;
        }
        if (value instanceof Entity entity) {
            return entity.getLocation();
        }
        throw new ScriptRuntimeException("Expected a location or entity, got " + Values.typeName(value));
    }

    private static Location withWorld(Location location, ScriptContext context) {
        if (location.getWorld() != null) {
            return location;
        }
        return new Location(
                context.world(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch()
        );
    }

    private Component component(String text) {
        return component(text, null);
    }

    private Component component(String text, Player player) {
        String resolved = papi.resolve(player, text);
        try {
            return MINI_MESSAGE.deserialize(GlyphRegistry.apply(resolved));
        } catch (RuntimeException exception) {
            return Component.text(GlyphRegistry.apply(resolved));
        }
    }

    /**
     * Starts another script asynchronously. Supports the forms
     * {@code run_script(name [, arg...])},
     * {@code run_script(name, [arg, ...])} and
     * {@code run_script(player, name [, arg...])}.
     */
    private Object runScript(ScriptContext context, List<Object> args) {
        arity("run_script", args, 1, 256);
        ScriptEngine current = engine;
        if (current == null) return false;
        int offset = 0;
        Player target = context.player();
        if (args.get(0) instanceof Player player && args.size() >= 2) {
            target = player;
            offset = 1;
        }
        String scriptName = Values.asString(args.get(offset++));
        List<String> scriptArgs = new ArrayList<>();
        if (offset == args.size() - 1 && args.get(offset) instanceof List<?> list) {
            for (Object value : list) {
                scriptArgs.add(Values.toDisplayString(value));
            }
        } else {
            for (int i = offset; i < args.size(); i++) {
                scriptArgs.add(Values.toDisplayString(args.get(i)));
            }
        }
        return current.runScript(scriptName, target, scriptArgs) == ScriptEngine.RunResult.STARTED;
    }

    private Object modelSpawn(ScriptContext context, List<Object> args) {
        arity("model_spawn", args, 2, 4);
        Entity entity = asEntity(args.get(0), "model_spawn");
        String modelId = Values.asString(args.get(1));
        double scale = args.size() >= 3 ? Values.asDouble(args.get(2)) : 1.0;
        boolean hideBase = args.size() < 4 || Values.asBoolean(args.get(3));
        return modelEngine.spawn(entity, modelId, scale, hideBase);
    }

    private Object modelRemove(ScriptContext context, List<Object> args) {
        arity("model_remove", args, 1, 2);
        Entity entity = asEntity(args.get(0), "model_remove");
        String modelId = args.size() >= 2 ? Values.asString(args.get(1)) : null;
        return modelEngine.remove(entity, modelId);
    }

    private Object modelAnimate(ScriptContext context, List<Object> args) {
        arity("model_animate", args, 3, 7);
        Entity entity = asEntity(args.get(0), "model_animate");
        String modelId = Values.asString(args.get(1));
        String animation = Values.asString(args.get(2));
        double speed = args.size() >= 4 ? Values.asDouble(args.get(3)) : 1.0;
        double lerpIn = args.size() >= 5 ? Values.asDouble(args.get(4)) : 0.0;
        double lerpOut = args.size() >= 6 ? Values.asDouble(args.get(5)) : 0.0;
        boolean force = args.size() < 7 || Values.asBoolean(args.get(6));
        return modelEngine.animate(entity, modelId, animation, speed, lerpIn, lerpOut, force);
    }

    private Object modelStop(ScriptContext context, List<Object> args) {
        arity("model_stop", args, 2, 4);
        Entity entity = asEntity(args.get(0), "model_stop");
        String modelId = Values.asString(args.get(1));
        String animation = args.size() >= 3 ? Values.asString(args.get(2)) : null;
        boolean immediate = args.size() >= 4 && Values.asBoolean(args.get(3));
        return modelEngine.stop(entity, modelId, animation, immediate);
    }

    private Object modelExists(ScriptContext context, List<Object> args) {
        arity("model_exists", args, 1, 2);
        Entity entity = asEntity(args.get(0), "model_exists");
        String modelId = args.size() >= 2 ? Values.asString(args.get(1)) : null;
        return modelEngine.exists(entity, modelId);
    }

    private Object mythicSpawn(ScriptContext context, List<Object> args) {
        arity("mythic_spawn", args, 2, 3);
        String type = Values.asString(args.get(0));
        Location location = withWorld(asLocation(args.get(1)), context);
        Integer level = args.size() >= 3 ? Values.asInt(args.get(2)) : null;
        return mythicMobs.spawn(type, location, level);
    }

    private Object mythicSkill(ScriptContext context, List<Object> args) {
        arity("mythic_skill", args, 2, 2);
        Entity entity = asEntity(args.get(0), "mythic_skill");
        return mythicMobs.castSkill(entity, Values.asString(args.get(1)));
    }

    private Object mythicIsMob(ScriptContext context, List<Object> args) {
        arity("mythic_is_mob", args, 1, 1);
        return mythicMobs.isMythic(asEntity(args.get(0), "mythic_is_mob"));
    }

    private Object mythicMobType(ScriptContext context, List<Object> args) {
        arity("mythic_mob_type", args, 1, 1);
        return mythicMobs.mobType(asEntity(args.get(0), "mythic_mob_type"));
    }

    private Object mythicLevel(ScriptContext context, List<Object> args) {
        arity("mythic_level", args, 1, 1);
        return mythicMobs.level(asEntity(args.get(0), "mythic_level"));
    }

    private Object mythicDespawn(ScriptContext context, List<Object> args) {
        arity("mythic_despawn", args, 1, 1);
        return mythicMobs.despawn(asEntity(args.get(0), "mythic_despawn"));
    }

    private static Particle resolveParticle(String raw) {
        String name = normalizeEnumName(raw);
        if (name.startsWith("MINECRAFT_")) {
            name = name.substring(10);
        }
        try {
            return Particle.valueOf(name);
        } catch (IllegalArgumentException exception) {
            throw new ScriptRuntimeException("Unknown particle '" + raw + "'");
        }
    }

    private static Sound resolveSound(String raw) {
        String name = normalizeEnumName(raw);
        if (name.startsWith("MINECRAFT_")) {
            name = name.substring(10);
        }
        try {
            return Sound.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            NamespacedKey key = raw.contains(":")
                    ? NamespacedKey.fromString(raw.trim().toLowerCase(Locale.ROOT))
                    : NamespacedKey.minecraft(raw.trim().toLowerCase(Locale.ROOT));
            Sound sound = key == null ? null : Registry.SOUNDS.get(key);
            if (sound == null) {
                throw new ScriptRuntimeException("Unknown sound '" + raw + "'");
            }
            return sound;
        }
    }

    private static PotionEffectType resolvePotion(String raw) {
        String normalized = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        NamespacedKey key = normalized.contains(":")
                ? NamespacedKey.fromString(normalized)
                : NamespacedKey.minecraft(normalized);
        PotionEffectType type = key == null ? null : Registry.EFFECT.get(key);
        if (type == null) {
            throw new ScriptRuntimeException("Unknown potion effect '" + raw + "'");
        }
        return type;
    }

    private static EntityType resolveEntityType(String raw) {
        String name = normalizeEnumName(raw);
        if (name.startsWith("MINECRAFT_")) {
            name = name.substring(10);
        }
        try {
            return EntityType.valueOf(name);
        } catch (IllegalArgumentException exception) {
            EntityType type = EntityType.fromName(raw.trim().toLowerCase(Locale.ROOT));
            if (type == null) {
                throw new ScriptRuntimeException("Unknown entity type '" + raw + "'");
            }
            return type;
        }
    }

    private static String normalizeEnumName(String raw) {
        return raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
    }

    private Object setGlowing(ScriptContext context, List<Object> args) {
        arity("set_glowing", args, 2, 3);
        Entity entity = asEntity(args.get(0), "set_glowing");
        boolean glowing = Values.truthy(args.get(1));
        applyGlow(entity, glowing);
        if (glowing && args.size() >= 3) {
            scheduleRevert(args.get(2), () -> applyGlow(entity, false));
        }
        return glowing;
    }

    private static void applyGlow(Entity entity, boolean glowing) {
        if (!entity.isDead()) {
            entity.setGlowing(glowing);
        }
    }

    private Object setInvisible(ScriptContext context, List<Object> args) {
        arity("set_invisible", args, 2, 3);
        Entity entity = asEntity(args.get(0), "set_invisible");
        boolean invisible = Values.truthy(args.get(1));
        applyInvisible(entity, invisible);
        if (invisible && args.size() >= 3) {
            scheduleRevert(args.get(2), () -> applyInvisible(entity, false));
        }
        return invisible;
    }

    private static void applyInvisible(Entity entity, boolean invisible) {
        if (!entity.isDead()) {
            entity.setInvisible(invisible);
        }
    }

    private void scheduleRevert(Object durationArg, Runnable action) {
        int ticks = Math.max(1, Values.asInt(durationArg));
        try {
            plugin.getServer().getScheduler().runTaskLater(plugin, action, ticks);
        } catch (RuntimeException ignored) {
            // Plugin disabling or non-main thread: skip delayed reset.
        }
    }

    private Object setOxygen(ScriptContext context, List<Object> args) {
        arity("set_oxygen", args, 2, 4);
        if (!(args.get(0) instanceof LivingEntity living)) {
            throw new ScriptRuntimeException("set_oxygen() expects a living entity");
        }
        String type = args.size() >= 3 ? Values.asString(args.get(2)).trim().toLowerCase(Locale.ROOT) : "remaining";
        if (type.equals("max") || type.equals("maximum")) {
            int maximum = Math.max(0, Values.asInt(args.get(1)));
            living.setMaximumAir(maximum);
            if (living.getRemainingAir() > maximum) {
                living.setRemainingAir(maximum);
            }
            return (double) maximum;
        }
        String mode = args.size() >= 4 ? Values.asString(args.get(3)).trim().toLowerCase(Locale.ROOT) : "set";
        int current = living.getRemainingAir();
        int requested = Values.asInt(args.get(1));
        int value = switch (mode) {
            case "add" -> current + requested;
            case "remove" -> current - requested;
            default -> requested;
        };
        value = Math.max(-20, Math.min(Math.max(0, living.getMaximumAir()), value));
        living.setRemainingAir(value);
        return (double) value;
    }

    private Object setFlying(ScriptContext context, List<Object> args) {
        arity("set_flying", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("set_flying() expects a player");
        }
        boolean flying = Values.truthy(args.get(1));
        player.setAllowFlight(flying);
        player.setFlying(flying);
        return flying;
    }

    private Object setLevel(ScriptContext context, List<Object> args) {
        arity("set_level", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("set_level() expects a player");
        }
        int level = Math.max(0, Values.asInt(args.get(1)));
        player.setLevel(level);
        return (double) level;
    }

    private Object giveExp(ScriptContext context, List<Object> args) {
        arity("give_exp", args, 2, 3);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("give_exp() expects a player");
        }
        double amount = Values.asDouble(args.get(1));
        if (args.size() >= 3 && Values.truthy(args.get(2))) {
            // Third argument true means "levels", otherwise experience points.
            int levels = (int) amount;
            if (levels >= 0) {
                player.giveExpLevels(levels);
            } else {
                player.setLevel(Math.max(0, player.getLevel() + levels));
            }
            return (double) player.getLevel();
        }
        int points = (int) amount;
        if (points >= 0) {
            player.giveExp(points);
        } else {
            player.setExp(Math.max(0.0f, player.getExp() - (float) (-points)));
        }
        return (double) points;
    }

    private Object setExperience(ScriptContext context, List<Object> args) {
        arity("set_experience", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("set_experience() expects a player");
        }
        int points = Math.max(0, Values.asInt(args.get(1)));
        player.setTotalExperience(points);
        return (double) points;
    }

    private Object setExpProgress(ScriptContext context, List<Object> args) {
        arity("set_exp_progress", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("set_exp_progress() expects a player");
        }
        float progress = (float) Math.max(0.0, Math.min(1.0, Values.asDouble(args.get(1))));
        player.setExp(progress);
        return (double) progress;
    }

    private Object setFoodLevel(ScriptContext context, List<Object> args) {
        arity("set_food_level", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("set_food_level() expects a player");
        }
        int value = Math.max(0, Math.min(20, Values.asInt(args.get(1))));
        player.setFoodLevel(value);
        return (double) value;
    }

    private Object setWalkSpeed(ScriptContext context, List<Object> args) {
        arity("set_walk_speed", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("set_walk_speed() expects a player");
        }
        float speed = (float) Math.max(-1.0, Math.min(1.0, Values.asDouble(args.get(1))));
        player.setWalkSpeed(speed);
        return (double) speed;
    }

    private Object setFlySpeed(ScriptContext context, List<Object> args) {
        arity("set_fly_speed", args, 2, 2);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("set_fly_speed() expects a player");
        }
        float speed = (float) Math.max(-1.0, Math.min(1.0, Values.asDouble(args.get(1))));
        player.setFlySpeed(speed);
        return (double) speed;
    }

    private Object adjustEntity(ScriptContext context, List<Object> args) {
        arity("adjust_entity", args, 3, 3);
        Object target = args.get(0);
        String key = Values.asString(args.get(1)).trim().toLowerCase(Locale.ROOT).replace('-', '_');
        Object raw = args.get(2);
        if (!(target instanceof Entity entity)) {
            throw new ScriptRuntimeException("adjust_entity() expects an entity");
        }
        switch (key) {
            case "health", "set_health" -> {
                if (!(entity instanceof Damageable damageable)) {
                    return null;
                }
                double health = Math.max(0.0, Math.min(damageable.getMaxHealth(), Values.asDouble(raw)));
                damageable.setHealth(health);
                return health;
            }
            case "max_health" -> {
                if (!(entity instanceof LivingEntity living)) {
                    return null;
                }
                AttributeInstance attribute = living.getAttribute(Attribute.MAX_HEALTH);
                if (attribute == null) {
                    return null;
                }
                double value = Math.max(1.0, Math.min(2048.0, Values.asDouble(raw)));
                attribute.setBaseValue(value);
                if (living.getHealth() > value) {
                    living.setHealth(value);
                }
                return value;
            }
            case "absorption" -> {
                if (!(entity instanceof LivingEntity living)) {
                    return null;
                }
                double value = Math.max(0.0, Values.asDouble(raw));
                living.setAbsorptionAmount(value);
                return value;
            }
            case "food", "food_level" -> {
                if (!(entity instanceof Player player)) {
                    return null;
                }
                int value = Math.max(0, Math.min(20, Values.asInt(raw)));
                player.setFoodLevel(value);
                return (double) value;
            }
            case "saturation" -> {
                if (!(entity instanceof Player player)) {
                    return null;
                }
                float value = (float) Math.max(0.0, Math.min(20.0, Values.asDouble(raw)));
                player.setSaturation(value);
                return (double) value;
            }
            case "oxygen", "air", "remaining_air" -> {
                if (!(entity instanceof LivingEntity living)) {
                    return null;
                }
                int value = Math.max(-20, Values.asInt(raw));
                living.setRemainingAir(value);
                return (double) value;
            }
            case "fire", "fire_ticks", "burning" -> {
                int value = Math.max(0, Values.asInt(raw));
                entity.setFireTicks(value);
                return (double) value;
            }
            case "glowing", "glow" -> {
                boolean value = Values.truthy(raw);
                entity.setGlowing(value);
                return value;
            }
            case "invisible" -> {
                boolean value = Values.truthy(raw);
                entity.setInvisible(value);
                return value;
            }
            case "gravity" -> {
                if (!(entity instanceof LivingEntity living)) {
                    return null;
                }
                AttributeInstance attribute = living.getAttribute(Attribute.GRAVITY);
                if (attribute == null) {
                    return null;
                }
                double value = Values.asDouble(raw);
                attribute.setBaseValue(value);
                return value;
            }
            case "walk_speed", "movement_speed" -> {
                if (!(entity instanceof LivingEntity living)) {
                    return null;
                }
                AttributeInstance attribute = living.getAttribute(Attribute.MOVEMENT_SPEED);
                if (attribute == null) {
                    return null;
                }
                double value = Values.asDouble(raw);
                attribute.setBaseValue(value);
                return value;
            }
            case "fly_speed", "flying_speed" -> {
                if (!(entity instanceof Player player)) {
                    return null;
                }
                float value = (float) Math.max(-1.0, Math.min(1.0, Values.asDouble(raw)));
                player.setFlySpeed(value);
                return (double) value;
            }
            case "level" -> {
                if (!(entity instanceof Player player)) {
                    return null;
                }
                int value = Math.max(0, Values.asInt(raw));
                player.setLevel(value);
                return (double) value;
            }
            case "exp", "experience" -> {
                if (!(entity instanceof Player player)) {
                    return null;
                }
                float value = (float) Math.max(0.0, Math.min(1.0, Values.asDouble(raw)));
                player.setExp(value);
                return (double) value;
            }
            case "attack_damage", "armor", "armor_toughness", "knockback_resistance", "scale" -> {
                if (!(entity instanceof LivingEntity living)) {
                    return null;
                }
                Attribute attribute = switch (key) {
                    case "attack_damage" -> Attribute.ATTACK_DAMAGE;
                    case "armor" -> Attribute.ARMOR;
                    case "armor_toughness" -> Attribute.ARMOR_TOUGHNESS;
                    case "knockback_resistance" -> Attribute.KNOCKBACK_RESISTANCE;
                    default -> Attribute.SCALE;
                };
                AttributeInstance instance = living.getAttribute(attribute);
                if (instance == null) {
                    return null;
                }
                double value = Values.asDouble(raw);
                instance.setBaseValue(value);
                return value;
            }
            default -> throw new ScriptRuntimeException("adjust_entity(): unknown property '" + key + "'");
        }
    }

    private Object teleportRelative(ScriptContext context, List<Object> args) {
        arity("teleport_relative", args, 4, 6);
        Entity entity = asEntity(args.get(0), "teleport_relative");
        Location location = entity.getLocation().clone();
        location.add(Values.asDouble(args.get(1)), Values.asDouble(args.get(2)), Values.asDouble(args.get(3)));
        if (args.size() >= 5) {
            location.setYaw((float) Values.asDouble(args.get(4)));
        }
        if (args.size() >= 6) {
            location.setPitch((float) Values.asDouble(args.get(5)));
        }
        entity.teleport(location);
        return location;
    }

    private static World resolveWorld(ScriptContext context, Object raw) {
        if (raw instanceof World world) {
            return world;
        }
        if (raw != null) {
            World world = Bukkit.getWorld(Values.asString(raw));
            if (world != null) {
                return world;
            }
        }
        return context.world();
    }

    private Object setWorldTime(ScriptContext context, List<Object> args) {
        arity("set_world_time", args, 1, 2);
        World world = args.size() >= 2 ? resolveWorld(context, args.get(1)) : context.world();
        long time = parseTimeValue(args.get(0));
        world.setTime(time);
        return (double) time;
    }

    private static long parseTimeValue(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        String text = Values.asString(raw).trim().toLowerCase(Locale.ROOT);
        return switch (text) {
            case "day", "morning" -> 1000L;
            case "noon" -> 6000L;
            case "sunset", "evening" -> 12000L;
            case "night" -> 13000L;
            case "midnight" -> 18000L;
            case "sunrise", "dawn" -> 23000L;
            default -> {
                try {
                    yield Long.parseLong(text);
                } catch (NumberFormatException exception) {
                    throw new ScriptRuntimeException("Unknown time value '" + text + "'");
                }
            }
        };
    }

    private Object setWeather(ScriptContext context, List<Object> args) {
        arity("set_weather", args, 1, 2);
        World world = args.size() >= 2 ? resolveWorld(context, args.get(1)) : context.world();
        String weather = Values.asString(args.get(0)).trim().toLowerCase(Locale.ROOT);
        switch (weather) {
            case "clear", "sun", "sunny", "none" -> {
                world.setStorm(false);
                world.setThundering(false);
            }
            case "rain", "raining", "storm", "rainy" -> {
                world.setStorm(true);
                world.setThundering("storm".equals(weather));
            }
            case "thunder", "thunderstorm", "lightning" -> {
                world.setStorm(true);
                world.setThundering(true);
            }
            default -> throw new ScriptRuntimeException("Unknown weather '" + weather + "'");
        }
        return weather;
    }

    private Object worldWeather(ScriptContext context, List<Object> args) {
        arity("world_weather", args, 0, 1);
        World world = args.isEmpty() ? context.world() : resolveWorld(context, args.get(0));
        if (world.isThundering()) {
            return "thunder";
        }
        return world.hasStorm() ? "rain" : "clear";
    }

    private Object setGameRule(ScriptContext context, List<Object> args) {
        arity("set_gamerule", args, 2, 3);
        World world = args.size() >= 3 ? resolveWorld(context, args.get(2)) : context.world();
        String ruleName = Values.asString(args.get(0)).trim();
        GameRule<?> rule = resolveGameRule(ruleName);
        if (rule == null) {
            throw new ScriptRuntimeException("Unknown game rule '" + ruleName + "'");
        }
        Object raw = args.get(1);
        return setRuleValue(world, rule, raw);
    }

    /**
     * Resolves a game rule across both the modern snake_case registry names
     * (Minecraft 1.21.11+/26.x) and the historical camelCase Bukkit names.
     */
    private static GameRule<?> resolveGameRule(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) return null;
        GameRule<?> rule = GameRule.getByName(trimmed);
        if (rule != null) return rule;
        String stripped = trimmed.contains(":") ? trimmed.substring(trimmed.indexOf(':') + 1) : trimmed;
        String snake = toSnakeCase(stripped);
        if (!snake.equals(trimmed)) {
            rule = GameRule.getByName(snake);
            if (rule != null) return rule;
        }
        String normalized = stripped.toLowerCase(Locale.ROOT).replace("_", "");
        rule = LEGACY_GAMERULES.get(normalized);
        if (rule != null) return rule;
        return LEGACY_GAMERULES.get(snake.replace("_", ""));
    }

    private static String toSnakeCase(String value) {
        StringBuilder out = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '-' || c == ' ') {
                out.append('_');
                continue;
            }
            if (Character.isUpperCase(c)) {
                if (i > 0 && out.length() > 0 && out.charAt(out.length() - 1) != '_'
                        && !Character.isUpperCase(value.charAt(i - 1))) {
                    out.append('_');
                }
                out.append(Character.toLowerCase(c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    @SuppressWarnings("deprecation")
    private static Map<String, GameRule<?>> legacyGameRules() {
        Map<String, GameRule<?>> rules = new HashMap<>();
        rules.put("announceadvancements", GameRule.ANNOUNCE_ADVANCEMENTS);
        rules.put("commandblockoutput", GameRule.COMMAND_BLOCK_OUTPUT);
        rules.put("disableplayermovementcheck", GameRule.DISABLE_PLAYER_MOVEMENT_CHECK);
        rules.put("disableelytramovementcheck", GameRule.DISABLE_ELYTRA_MOVEMENT_CHECK);
        rules.put("dodaylightcycle", GameRule.DO_DAYLIGHT_CYCLE);
        rules.put("doentitydrops", GameRule.DO_ENTITY_DROPS);
        rules.put("dofiretick", GameRule.DO_FIRE_TICK);
        rules.put("dolimitedcrafting", GameRule.DO_LIMITED_CRAFTING);
        rules.put("projectilescanbreakblocks", GameRule.PROJECTILES_CAN_BREAK_BLOCKS);
        rules.put("domobloot", GameRule.DO_MOB_LOOT);
        rules.put("domobspawning", GameRule.DO_MOB_SPAWNING);
        rules.put("dotiledrops", GameRule.DO_TILE_DROPS);
        rules.put("doweathercycle", GameRule.DO_WEATHER_CYCLE);
        rules.put("keepinventory", GameRule.KEEP_INVENTORY);
        rules.put("logadmincommands", GameRule.LOG_ADMIN_COMMANDS);
        rules.put("mobgriefing", GameRule.MOB_GRIEFING);
        rules.put("naturalregeneration", GameRule.NATURAL_REGENERATION);
        rules.put("reduceddebuginfo", GameRule.REDUCED_DEBUG_INFO);
        rules.put("sendcommandfeedback", GameRule.SEND_COMMAND_FEEDBACK);
        rules.put("showdeathmessages", GameRule.SHOW_DEATH_MESSAGES);
        rules.put("spectatorsgeneratechunks", GameRule.SPECTATORS_GENERATE_CHUNKS);
        rules.put("disableraids", GameRule.DISABLE_RAIDS);
        rules.put("doinsomnia", GameRule.DO_INSOMNIA);
        rules.put("doimmediaterespawn", GameRule.DO_IMMEDIATE_RESPAWN);
        rules.put("drowningdamage", GameRule.DROWNING_DAMAGE);
        rules.put("falldamage", GameRule.FALL_DAMAGE);
        rules.put("firedamage", GameRule.FIRE_DAMAGE);
        rules.put("freezedamage", GameRule.FREEZE_DAMAGE);
        rules.put("dopatrolspawning", GameRule.DO_PATROL_SPAWNING);
        rules.put("dotraderspawning", GameRule.DO_TRADER_SPAWNING);
        rules.put("dowardenspawning", GameRule.DO_WARDEN_SPAWNING);
        rules.put("forgivedeadplayers", GameRule.FORGIVE_DEAD_PLAYERS);
        rules.put("universalanger", GameRule.UNIVERSAL_ANGER);
        rules.put("blockexplosiondropdecay", GameRule.BLOCK_EXPLOSION_DROP_DECAY);
        rules.put("mobexplosiondropdecay", GameRule.MOB_EXPLOSION_DROP_DECAY);
        rules.put("tntexplosiondropdecay", GameRule.TNT_EXPLOSION_DROP_DECAY);
        rules.put("watersourceconversion", GameRule.WATER_SOURCE_CONVERSION);
        rules.put("lavasourceconversion", GameRule.LAVA_SOURCE_CONVERSION);
        rules.put("globalsoundevents", GameRule.GLOBAL_SOUND_EVENTS);
        rules.put("dovinesspread", GameRule.DO_VINES_SPREAD);
        rules.put("enderpearlsvanishondeath", GameRule.ENDER_PEARLS_VANISH_ON_DEATH);
        rules.put("allowfireticksawayfromplayer", GameRule.ALLOW_FIRE_TICKS_AWAY_FROM_PLAYER);
        rules.put("tntexplodes", GameRule.TNT_EXPLODES);
        rules.put("locatorbar", GameRule.LOCATOR_BAR);
        rules.put("pvp", GameRule.PVP);
        rules.put("spawnmonsters", GameRule.SPAWN_MONSTERS);
        rules.put("allowenteringnetherusingportals", GameRule.ALLOW_ENTERING_NETHER_USING_PORTALS);
        rules.put("commandblocksenabled", GameRule.COMMAND_BLOCKS_ENABLED);
        rules.put("spawnerblocksenabled", GameRule.SPAWNER_BLOCKS_ENABLED);
        rules.put("randomtickspeed", GameRule.RANDOM_TICK_SPEED);
        rules.put("spawnradius", GameRule.SPAWN_RADIUS);
        rules.put("maxentitycramming", GameRule.MAX_ENTITY_CRAMMING);
        rules.put("maxcommandchainlength", GameRule.MAX_COMMAND_CHAIN_LENGTH);
        rules.put("maxcommandforkcount", GameRule.MAX_COMMAND_FORK_COUNT);
        rules.put("commandmodificationblocklimit", GameRule.COMMAND_MODIFICATION_BLOCK_LIMIT);
        rules.put("playerssleepingpercentage", GameRule.PLAYERS_SLEEPING_PERCENTAGE);
        rules.put("snowaccumulationheight", GameRule.SNOW_ACCUMULATION_HEIGHT);
        rules.put("playersnetherportaldefaultdelay", GameRule.PLAYERS_NETHER_PORTAL_DEFAULT_DELAY);
        rules.put("playersnetherportalcreativedelay", GameRule.PLAYERS_NETHER_PORTAL_CREATIVE_DELAY);
        rules.put("minecartmaxspeed", GameRule.MINECART_MAX_SPEED);
        return Map.copyOf(rules);
    }

    private static final Map<String, GameRule<?>> LEGACY_GAMERULES = legacyGameRules();

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean setRuleValue(World world, GameRule rule, Object raw) {
        Object current = world.getGameRuleValue(rule);
        if (current instanceof Boolean) {
            boolean value = raw instanceof Boolean bool ? bool : Values.truthy(raw);
            return world.setGameRule(rule, value);
        }
        if (current instanceof Integer) {
            int value;
            if (raw instanceof Number number) {
                value = number.intValue();
            } else {
                try {
                    value = Integer.parseInt(Values.asString(raw).trim());
                } catch (NumberFormatException exception) {
                    throw new ScriptRuntimeException("Game rule expects an integer, got '" + raw + "'");
                }
            }
            return world.setGameRule(rule, value);
        }
        return world.setGameRule(rule, Values.asString(raw));
    }

    private Object playSoundTo(ScriptContext context, List<Object> args) {
        arity("play_sound_to", args, 2, 4);
        if (!(args.get(0) instanceof Player player)) {
            throw new ScriptRuntimeException("play_sound_to() expects a player");
        }
        Sound sound = resolveSound(Values.asString(args.get(1)));
        float volume = args.size() >= 3 ? (float) Values.asDouble(args.get(2)) : 1.0f;
        float pitch = args.size() >= 4 ? (float) Values.asDouble(args.get(3)) : 1.0f;
        player.playSound(player.getLocation(), sound, volume, pitch);
        return null;
    }

    private Object toggleBlock(ScriptContext context, List<Object> args) {
        arity("toggle_block", args, 1, 3);
        Location location = withWorld(asLocation(args.get(0)), context);
        String state = args.size() >= 2 ? Values.asString(args.get(1)).trim().toLowerCase(Locale.ROOT) : "toggle";
        boolean physics = args.size() < 3 || Values.truthy(args.get(2));
        Block block = location.getBlock();
        BlockData data = block.getBlockData();
        boolean current;
        if (data instanceof org.bukkit.block.data.Openable openable) {
            current = openable.isOpen();
            openable.setOpen(switchState(state, current));
            data = openable;
        } else if (data instanceof org.bukkit.block.data.Powerable powerable) {
            current = powerable.isPowered();
            powerable.setPowered(switchState(state, current));
            data = powerable;
        } else if (data instanceof org.bukkit.block.data.Lightable lightable) {
            current = lightable.isLit();
            lightable.setLit(switchState(state, current));
            data = lightable;
        } else {
            throw new ScriptRuntimeException("Block at " + Values.toDisplayString(location) + " cannot be switched");
        }
        block.setBlockData(data, physics);
        return stateResult(data);
    }

    private static boolean switchState(String state, boolean current) {
        return switch (state) {
            case "on", "true", "open", "lit" -> true;
            case "off", "false", "close", "closed", "unlit" -> false;
            default -> !current;
        };
    }

    private static boolean stateResult(BlockData data) {
        if (data instanceof org.bukkit.block.data.Openable openable) return openable.isOpen();
        if (data instanceof org.bukkit.block.data.Powerable powerable) return powerable.isPowered();
        if (data instanceof org.bukkit.block.data.Lightable lightable) return lightable.isLit();
        return false;
    }

    private Object mapOf(ScriptContext context, List<Object> args) {
        if (args.size() % 2 != 0) {
            throw new ScriptRuntimeException("map_of() expects key/value pairs");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < args.size(); i += 2) {
            map.put(Values.asString(args.get(i)), args.get(i + 1));
        }
        return map;
    }

    private static Map<?, ?> asMap(Object value, String function) {
        if (value instanceof Map<?, ?> map) {
            return map;
        }
        throw new ScriptRuntimeException(function + "() expects a map, got " + Values.typeName(value));
    }

    private Object mapKeys(ScriptContext context, List<Object> args) {
        arity("map_keys", args, 1, 1);
        return new ArrayList<>(asMap(args.get(0), "map_keys").keySet());
    }

    private Object mapValues(ScriptContext context, List<Object> args) {
        arity("map_values", args, 1, 1);
        return new ArrayList<>(asMap(args.get(0), "map_values").values());
    }

    private Object mapEntries(ScriptContext context, List<Object> args) {
        arity("map_entries", args, 1, 1);
        List<Object> entries = new ArrayList<>();
        for (Map.Entry<?, ?> entry : asMap(args.get(0), "map_entries").entrySet()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", Values.asString(entry.getKey()));
            item.put("value", entry.getValue());
            entries.add(item);
        }
        return entries;
    }
}