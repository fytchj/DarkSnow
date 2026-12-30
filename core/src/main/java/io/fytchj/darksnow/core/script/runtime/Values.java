package io.fytchj.darksnow.core.script.runtime;

import io.fytchj.darksnow.core.items.ItemKeys;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Damageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * Value semantics and whitelisted property access for DarkScript.
 */
public final class Values {

    private Values() {
    }

    public static boolean truthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            double d = number.doubleValue();
            return d != 0.0 && !Double.isNaN(d);
        }
        if (value instanceof String text) {
            return !text.isEmpty();
        }
        if (value instanceof Collection<?> collection) {
            return !collection.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return !map.isEmpty();
        }
        return true;
    }

    public static double asDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException exception) {
                throw new ScriptRuntimeException("Expected a number, got '" + text + "'");
            }
        }
        if (value instanceof Boolean bool) {
            return bool ? 1.0 : 0.0;
        }
        throw new ScriptRuntimeException("Expected a number, got " + typeName(value));
    }

    public static int asInt(Object value) {
        return (int) asDouble(value);
    }

    public static String asString(Object value) {
        return toDisplayString(value);
    }

    public static boolean asBoolean(Object value) {
        return truthy(value);
    }

    public static String toDisplayString(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof Number number) {
            return formatNumber(number.doubleValue());
        }
        if (value instanceof Boolean bool) {
            return bool ? "true" : "false";
        }
        if (value instanceof Entity entity) {
            return entity.getName();
        }
        if (value instanceof Location location) {
            return formatNumber(location.getX()) + ", " + formatNumber(location.getY())
                    + ", " + formatNumber(location.getZ());
        }
        return String.valueOf(value);
    }

    public static String formatNumber(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return Double.toString(value);
        }
        if (value == Math.rint(value) && Math.abs(value) < 1.0e15) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    public static boolean equalsValues(Object left, Object right) {
        if (left == null || right == null) {
            return left == right;
        }
        if (left instanceof Number l && right instanceof Number r) {
            return l.doubleValue() == r.doubleValue();
        }
        return Objects.equals(left, right);
    }

    public static boolean compare(String operator, Object left, Object right) {
        if (left instanceof Number l && right instanceof Number r) {
            double a = l.doubleValue();
            double b = r.doubleValue();
            return switch (operator) {
                case "<" -> a < b;
                case "<=" -> a <= b;
                case ">" -> a > b;
                case ">=" -> a >= b;
                default -> throw new ScriptRuntimeException("Unknown comparison operator " + operator);
            };
        }
        if (left instanceof String a && right instanceof String b) {
            int result = a.compareTo(b);
            return switch (operator) {
                case "<" -> result < 0;
                case "<=" -> result <= 0;
                case ">" -> result > 0;
                case ">=" -> result >= 0;
                default -> throw new ScriptRuntimeException("Unknown comparison operator " + operator);
            };
        }
        throw new ScriptRuntimeException("Cannot compare " + typeName(left) + " and " + typeName(right));
    }

    public static Object binary(String operator, Object left, Object right) {
        return switch (operator) {
            case "==" -> equalsValues(left, right);
            case "!=" -> !equalsValues(left, right);
            case "<", "<=", ">", ">=" -> compare(operator, left, right);
            case "+" -> {
                if (left instanceof String || right instanceof String) {
                    yield toDisplayString(left) + toDisplayString(right);
                }
                yield asDouble(left) + asDouble(right);
            }
            case "-" -> asDouble(left) - asDouble(right);
            case "*" -> asDouble(left) * asDouble(right);
            case "/" -> {
                double divisor = asDouble(right);
                if (divisor == 0.0) {
                    throw new ScriptRuntimeException("Division by zero");
                }
                yield asDouble(left) / divisor;
            }
            case "%" -> {
                double divisor = asDouble(right);
                if (divisor == 0.0) {
                    throw new ScriptRuntimeException("Division by zero");
                }
                yield asDouble(left) % divisor;
            }
            default -> throw new ScriptRuntimeException("Unknown operator " + operator);
        };
    }

    public static int length(Object value) {
        if (value instanceof Collection<?> collection) {
            return collection.size();
        }
        if (value instanceof Map<?, ?> map) {
            return map.size();
        }
        if (value instanceof String text) {
            return text.length();
        }
        if (value instanceof Object[] array) {
            return array.length;
        }
        if (value == null) {
            return 0;
        }
        throw new ScriptRuntimeException("len() does not support " + typeName(value));
    }

    /**
     * Whitelisted property access. No reflection is involved.
     */
    public static Object getProperty(Object target, String name) {
        if (target == null) {
            return null;
        }
        if (target instanceof Map<?, ?> map) {
            return map.get(name);
        }
        if (target instanceof Location location) {
            return switch (name) {
                case "x" -> location.getX();
                case "y" -> location.getY();
                case "z" -> location.getZ();
                case "yaw" -> (double) location.getYaw();
                case "pitch" -> (double) location.getPitch();
                case "world" -> location.getWorld() == null ? null : location.getWorld().getName();
                case "block_x" -> Math.floor(location.getX());
                case "block_y" -> Math.floor(location.getY());
                case "block_z" -> Math.floor(location.getZ());
                case "direction_x" -> (double) location.getDirection().getX();
                case "direction_y" -> (double) location.getDirection().getY();
                case "direction_z" -> (double) location.getDirection().getZ();
                case "block_type" -> location.getBlock().getType().name();
                case "chunk_x" -> (double) location.getChunk().getX();
                case "chunk_z" -> (double) location.getChunk().getZ();
                case "sea_level" -> location.getWorld() == null ? null
                        : (double) location.getWorld().getSeaLevel();
                default -> null;
            };
        }
        if (target instanceof Player player) {
            switch (name) {
                case "name" -> {
                    return player.getName();
                }
                case "display_name" -> {
                    return PlainTextComponentSerializer.plainText().serialize(player.displayName());
                }
                case "health" -> {
                    return player.getHealth();
                }
                case "max_health" -> {
                    return player.getMaxHealth();
                }
                case "location" -> {
                    return player.getLocation();
                }
                case "eye_location" -> {
                    return player.getEyeLocation();
                }
                case "sneaking", "is_sneaking" -> {
                    return player.isSneaking();
                }
                case "food", "food_level" -> {
                    return (double) player.getFoodLevel();
                }
                case "saturation" -> {
                    return (double) player.getSaturation();
                }
                case "absorption" -> {
                    return player.getAbsorptionAmount();
                }
                case "gamemode" -> {
                    return player.getGameMode().name();
                }
                case "on_ground" -> {
                    return player.isOnGround();
                }
                case "in_water" -> {
                    return player.isInWater();
                }
                case "sprinting" -> {
                    return player.isSprinting();
                }
                case "flying" -> {
                    return player.isFlying();
                }
                case "allow_flight" -> {
                    return player.getAllowFlight();
                }
                case "oxygen", "remaining_air", "air" -> {
                    return (double) player.getRemainingAir();
                }
                case "max_air", "maximum_air" -> {
                    return (double) player.getMaximumAir();
                }
                case "fire_ticks" -> {
                    return (double) player.getFireTicks();
                }
                case "burning" -> {
                    return player.getFireTicks() > 0;
                }
                case "invisible" -> {
                    return player.isInvisible();
                }
                case "glowing" -> {
                    return player.isGlowing();
                }
                case "level" -> {
                    return (double) player.getLevel();
                }
                case "exp", "exp_progress" -> {
                    return (double) player.getExp();
                }
                case "total_exp", "experience" -> {
                    return (double) player.getTotalExperience();
                }
                case "walk_speed" -> {
                    return (double) player.getWalkSpeed();
                }
                case "fly_speed" -> {
                    return (double) player.getFlySpeed();
                }
                case "ping" -> {
                    return (double) player.getPing();
                }
                case "is_op", "op" -> {
                    return player.isOp();
                }
                case "is_player" -> {
                    return true;
                }
                case "item_in_hand" -> {
                    return player.getInventory().getItemInMainHand();
                }
                case "item_in_offhand" -> {
                    return player.getInventory().getItemInOffHand();
                }
                case "inventory_size" -> {
                    return (double) player.getInventory().getSize();
                }
                case "direction_x" -> {
                    return (double) player.getLocation().getDirection().getX();
                }
                case "direction_y" -> {
                    return (double) player.getLocation().getDirection().getY();
                }
                case "direction_z" -> {
                    return (double) player.getLocation().getDirection().getZ();
                }
                case "dead", "is_dead" -> {
                    return player.isDead();
                }
                case "type" -> {
                    return player.getType().name();
                }
                case "uuid" -> {
                    return player.getUniqueId().toString();
                }
                case "world" -> {
                    return player.getWorld().getName();
                }
                default -> {
                    return livingProperty(player, name);
                }
            }
        }
        if (target instanceof LivingEntity living) {
            switch (name) {
                case "name" -> {
                    return living.getName();
                }
                case "display_name", "custom_name" -> {
                    return living.customName() == null ? living.getName()
                            : PlainTextComponentSerializer.plainText().serialize(living.customName());
                }
                case "health" -> {
                    return living.getHealth();
                }
                case "max_health" -> {
                    return living.getMaxHealth();
                }
                case "absorption" -> {
                    return living.getAbsorptionAmount();
                }
                case "location" -> {
                    return living.getLocation();
                }
                case "eye_location" -> {
                    return living.getEyeLocation();
                }
                case "dead", "is_dead" -> {
                    return living.isDead();
                }
                case "type" -> {
                    return living.getType().name();
                }
                case "uuid" -> {
                    return living.getUniqueId().toString();
                }
                case "world" -> {
                    return living.getWorld().getName();
                }
                case "height" -> {
                    return living.getHeight();
                }
                case "width" -> {
                    return living.getWidth();
                }
                case "direction_x" -> {
                    return (double) living.getLocation().getDirection().getX();
                }
                case "direction_y" -> {
                    return (double) living.getLocation().getDirection().getY();
                }
                case "direction_z" -> {
                    return (double) living.getLocation().getDirection().getZ();
                }
                case "is_player" -> {
                    return false;
                }
                default -> {
                    return livingProperty(living, name);
                }
            }
        }
        if (target instanceof Entity entity) {
            return switch (name) {
                case "name" -> entity.getName();
                case "display_name", "custom_name" -> entity.customName() == null ? entity.getName()
                        : PlainTextComponentSerializer.plainText().serialize(entity.customName());
                case "health" -> entity instanceof Damageable damageable ? damageable.getHealth() : null;
                case "max_health" -> entity instanceof Damageable damageable ? damageable.getMaxHealth() : null;
                case "location" -> entity.getLocation();
                case "eye_location" -> entity instanceof LivingEntity living ? living.getEyeLocation() : null;
                case "dead", "is_dead" -> entity.isDead();
                case "type" -> entity.getType().name();
                case "uuid" -> entity.getUniqueId().toString();
                case "world" -> entity.getWorld().getName();
                case "sneaking", "is_sneaking" -> false;
                case "is_player" -> false;
                case "direction_x" -> (double) entity.getLocation().getDirection().getX();
                case "direction_y" -> (double) entity.getLocation().getDirection().getY();
                case "direction_z" -> (double) entity.getLocation().getDirection().getZ();
                case "height" -> entity.getHeight();
                case "width" -> entity.getWidth();
                case "on_ground" -> entity.isOnGround();
                case "in_water" -> entity.isInWater();
                case "fire_ticks" -> (double) entity.getFireTicks();
                case "burning" -> entity.getFireTicks() > 0;
                case "glowing" -> entity.isGlowing();
                case "invisible" -> entity.isInvisible();
                case "velocity_x" -> entity.getVelocity().getX();
                case "velocity_y" -> entity.getVelocity().getY();
                case "velocity_z" -> entity.getVelocity().getZ();
                default -> null;
            };
        }
        if (target instanceof World world) {
            return switch (name) {
                case "name" -> world.getName();
                case "uuid" -> world.getUID().toString();
                case "time" -> (double) world.getTime();
                case "full_time" -> (double) world.getFullTime();
                case "day" -> (double) (world.getFullTime() / 24000L);
                case "is_day", "daytime", "is_daytime" -> world.isDayTime();
                case "weather" -> world.isThundering() ? "thunder" : (world.hasStorm() ? "rain" : "clear");
                case "storm", "has_storm" -> world.hasStorm();
                case "thundering" -> world.isThundering();
                case "difficulty" -> world.getDifficulty().name();
                case "players" -> new java.util.ArrayList<>(world.getPlayers());
                case "entities" -> new java.util.ArrayList<>(world.getEntities());
                case "seed" -> (double) world.getSeed();
                case "environment" -> world.getEnvironment().name();
                case "max_height" -> (double) world.getMaxHeight();
                case "min_height" -> (double) world.getMinHeight();
                case "pvp" -> world.getPVP();
                case "sea_level" -> (double) world.getSeaLevel();
                case "spawn_location" -> world.getSpawnLocation();
                default -> null;
            };
        }
        if (target instanceof ItemStack stack) {
            return switch (name) {
                case "id" -> {
                    ItemMeta meta = stack.getItemMeta();
                    yield meta == null ? null
                            : meta.getPersistentDataContainer().get(ItemKeys.ITEM_ID, PersistentDataType.STRING);
                }
                case "type" -> stack.getType().name();
                case "amount" -> (double) stack.getAmount();
                case "max_stack_size" -> (double) stack.getMaxStackSize();
                case "name", "display_name" -> {
                    ItemMeta meta = stack.getItemMeta();
                    if (meta == null || !meta.hasDisplayName()) {
                        yield stack.getType().name();
                    }
                    yield PlainTextComponentSerializer.plainText().serialize(meta.displayName());
                }
                case "lore" -> {
                    ItemMeta meta = stack.getItemMeta();
                    if (meta == null || meta.lore() == null) {
                        yield List.of();
                    }
                    List<String> lines = new java.util.ArrayList<>();
                    for (var line : meta.lore()) {
                        lines.add(PlainTextComponentSerializer.plainText().serialize(line));
                    }
                    yield lines;
                }
                case "durability", "damage" -> {
                    ItemMeta meta = stack.getItemMeta();
                    yield meta instanceof org.bukkit.inventory.meta.Damageable damageable
                            ? (double) damageable.getDamage() : 0.0;
                }
                case "max_durability" -> (double) stack.getType().getMaxDurability();
                case "enchanted" -> {
                    ItemMeta meta = stack.getItemMeta();
                    yield meta != null && meta.hasEnchants();
                }
                case "unbreakable" -> {
                    ItemMeta meta = stack.getItemMeta();
                    yield meta != null && meta.isUnbreakable();
                }
                default -> null;
            };
        }
        if (target instanceof List<?> list) {
            return "size".equals(name) ? (double) list.size() : null;
        }
        if (target instanceof Collection<?> collection) {
            return "size".equals(name) ? (double) collection.size() : null;
        }
        if (target instanceof Object[] array) {
            return "size".equals(name) ? (double) array.length : null;
        }
        if (target instanceof String text) {
            return "length".equals(name) ? (double) text.length() : null;
        }
        return null;
    }

    private static Object livingProperty(LivingEntity living, String name) {
        return switch (name) {
            case "oxygen", "remaining_air", "air" -> (double) living.getRemainingAir();
            case "max_air", "maximum_air" -> (double) living.getMaximumAir();
            case "fire_ticks" -> (double) living.getFireTicks();
            case "burning" -> living.getFireTicks() > 0;
            case "glowing" -> living.isGlowing();
            case "invisible" -> living.isInvisible();
            case "gravity" -> attributeBase(living, Attribute.GRAVITY);
            case "walk_speed", "movement_speed" -> attributeBase(living, Attribute.MOVEMENT_SPEED);
            case "attack_damage" -> attributeBase(living, Attribute.ATTACK_DAMAGE);
            case "armor" -> attributeBase(living, Attribute.ARMOR);
            case "armor_toughness" -> attributeBase(living, Attribute.ARMOR_TOUGHNESS);
            case "knockback_resistance" -> attributeBase(living, Attribute.KNOCKBACK_RESISTANCE);
            case "scale" -> attributeBase(living, Attribute.SCALE);
            default -> null;
        };
    }

    private static Double attributeBase(LivingEntity living, Attribute attribute) {
        AttributeInstance instance = living.getAttribute(attribute);
        return instance == null ? null : instance.getBaseValue();
    }

    public static String typeName(Object value) {
        return value == null ? "null" : value.getClass().getSimpleName();
    }
}