package io.fytchj.darksnow.core.script.builtins;

import io.fytchj.darksnow.core.script.runtime.ScriptContext;
import io.fytchj.darksnow.core.script.runtime.ScriptRuntimeException;
import io.fytchj.darksnow.core.script.runtime.Values;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Runtime resolver for Denizen-style tags compiled into {@code dn_tag(path, args...)}.
 *
 * <p>The compiler flattens a tag such as {@code <player.flag[souls].as_int>} into
 * path {@code player.flag.as_int} and argument {@code "souls"}. This class maps
 * roots ({@code player}, {@code target}, {@code entity}, {@code context},
 * {@code server}, {@code world}, {@code util}, {@code location}, {@code item})
 * to whitelisted Bukkit/state access and applies trailing modifier segments
 * ({@code as_int}, {@code as_string}, {@code size}, {@code contains}, ...).</p>
 */
public final class DenizenTags {

    private static final Set<String> MODIFIERS = Set.of(
            "as_int", "as_integer", "as_double", "as_float", "as_number",
            "as_bool", "as_boolean", "as_string", "as_str", "as_list",
            "size", "length", "is_empty", "not_empty", "first", "last",
            "contains", "get", "join", "uppercase", "upper", "to_uppercase",
            "lowercase", "lower", "to_lowercase",
            "trim", "default", "split", "is_set", "exists", "is_number",
            "round", "abs", "floor", "ceil",
            "as_location", "as_entity", "as_player"
    );

    private DenizenTags() {}

    private static final Map<String, String[]> PATH_CACHE = new ConcurrentHashMap<>();

    private static String[] segments(String path) {
        if (path == null || path.isEmpty()) {
            return new String[0];
        }
        return PATH_CACHE.computeIfAbsent(path, key -> key.toLowerCase(Locale.ROOT).split("\\."));
    }

    public static Object resolve(ScriptContext context, GlobalState globals, String rawPath, List<Object> args) {
        if (rawPath == null || rawPath.isBlank()) {
            return null;
        }
        String[] segs = segments(rawPath);
        return switch (segs[0]) {
            case "player" -> resolvePlayer(context, segs, args, true);
            case "target" -> resolveTarget(context, segs, args, false);
            case "entity" -> resolveTarget(context, segs, args, true);
            case "context", "event" -> resolveEvent(context, segs, args);
            case "server", "global" -> resolveServer(context, globals, segs, args);
            case "world" -> resolveWorld(context, segs, args);
            case "util" -> resolveUtil(context, segs, args);
            case "location" -> resolveLocation(context, segs, args);
            case "item" -> resolveItem(context, segs, args);
            default -> null;
        };
    }

    private static Object resolvePlayer(ScriptContext context, String[] segs, List<Object> args, boolean primary) {
        int cursor = 0;
        Player player = context.player();
        int start = 1;
        if (segs.length > 1 && segs[1].startsWith("#")) {
            int index = parseMarker(segs[1]);
            cursor = index + 1;
            start = 2;
            Object selected = arg(args, index);
            if (selected != null) {
                String name = Values.asString(selected);
                Player exact = Bukkit.getPlayerExact(name);
                if (exact == null) {
                    try {
                        exact = Bukkit.getPlayer(UUID.fromString(name));
                    } catch (IllegalArgumentException ignored) {
                        // not a UUID
                    }
                }
                if (exact != null) {
                    player = exact;
                }
            }
        }
        int modStart = findModifier(segs, start);
        List<String> sub = subSegments(segs, start, modStart);
        Object value;
        int propIndex = 0;
        if (sub.isEmpty()) {
            value = player;
        } else {
            switch (sub.get(0)) {
                case "flag" -> {
                    String raw = Values.asString(arg(args, cursor++));
                    String[] parsed = splitDefault(raw);
                    String key = parsed[0];
                    Object defaultValue = parseLiteral(parsed[1]);
                    if (propIndexAfter(sub) && modStart < segs.length && "is_set".equals(segs[modStart])) {
                        return player != null && PlayerState.has(player, context.scriptName(), key);
                    }
                    value = player == null ? defaultValue : PlayerState.get(player, context.scriptName(), key, defaultValue);
                    propIndex = 1;
                }
                case "has_flag" -> {
                    String key = Values.asString(arg(args, cursor++));
                    value = player != null && PlayerState.has(player, context.scriptName(), key);
                    propIndex = 1;
                }
                case "has_permission" -> {
                    String node = Values.asString(arg(args, cursor++));
                    value = player != null && player.hasPermission(node);
                    propIndex = 1;
                }
                case "inventory" -> {
                    if (sub.size() >= 2 && player != null) {
                        String action = sub.get(1);
                        if ("contains".equals(action)) {
                            value = inventoryContains(player, Values.asString(arg(args, cursor++)));
                            propIndex = 2;
                        } else if ("quantity".equals(action) || "count".equals(action)) {
                            value = inventoryQuantity(player, Values.asString(arg(args, cursor++)));
                            propIndex = 2;
                        } else {
                            value = player.getInventory();
                            propIndex = 1;
                        }
                    } else {
                        value = player == null ? null : player.getInventory();
                        propIndex = 1;
                    }
                }
                case "item_in_hand" -> {
                    value = player == null ? null : player.getInventory().getItemInMainHand();
                    propIndex = 1;
                }
                case "item_in_offhand" -> {
                    value = player == null ? null : player.getInventory().getItemInOffHand();
                    propIndex = 1;
                }
                default -> value = player;
            }
        }
        for (int i = propIndex; i < sub.size(); i++) {
            value = Values.getProperty(value, sub.get(i));
        }
        return applyModifiers(value, segs, modStart, args, cursor, context);
    }

    private static boolean propIndexAfter(List<String> sub) {
        return sub.size() == 1;
    }

    private static Object resolveTarget(ScriptContext context, String[] segs, List<Object> args, boolean preferEvent) {
        int cursor = 0;
        int start = 1;
        Entity entity = null;
        if (preferEvent) {
            Object eventEntity = context.event().get("entity");
            if (eventEntity instanceof Entity e) {
                entity = e;
            }
        }
        if (entity == null) {
            entity = context.target();
        }
        if (entity == null) {
            Object eventTarget = context.event().get("target");
            if (eventTarget instanceof Entity e) {
                entity = e;
            } else if (context.event().get("entity") instanceof Entity e) {
                entity = e;
            }
        }
        if (segs.length > 1 && segs[1].startsWith("#")) {
            int index = parseMarker(segs[1]);
            cursor = index + 1;
            start = 2;
            Object selected = arg(args, index);
            if (selected instanceof Entity e) {
                entity = e;
            } else if (selected != null) {
                Entity found = Bukkit.getEntity(UUID.fromString(Values.asString(selected)));
                if (found != null) {
                    entity = found;
                }
            }
        }
        int modStart = findModifier(segs, start);
        List<String> sub = subSegments(segs, start, modStart);
        Object value;
        int propIndex = 0;
        if (sub.isEmpty()) {
            value = entity;
        } else {
            switch (sub.get(0)) {
                case "flag" -> {
                    String raw = Values.asString(arg(args, cursor++));
                    String[] parsed = splitDefault(raw);
                    String key = parsed[0];
                    Object defaultValue = parseLiteral(parsed[1]);
                    if (propIndexAfter(sub) && modStart < segs.length && "is_set".equals(segs[modStart])) {
                        return entity != null && EntityState.has(entity, context.scriptName(), key);
                    }
                    value = entity == null ? defaultValue
                            : EntityState.get(entity, context.scriptName(), key, defaultValue);
                    propIndex = 1;
                }
                case "has_flag" -> {
                    String key = Values.asString(arg(args, cursor++));
                    value = entity != null && EntityState.has(entity, context.scriptName(), key);
                    propIndex = 1;
                }
                case "has_permission" -> {
                    String node = Values.asString(arg(args, cursor++));
                    value = entity instanceof Player p && p.hasPermission(node);
                    propIndex = 1;
                }
                case "item_in_hand" -> {
                    value = entity instanceof LivingEntity living && living.getEquipment() != null
                            ? living.getEquipment().getItemInMainHand() : null;
                    propIndex = 1;
                }
                case "item_in_offhand" -> {
                    value = entity instanceof LivingEntity living && living.getEquipment() != null
                            ? living.getEquipment().getItemInOffHand() : null;
                    propIndex = 1;
                }
                case "inventory" -> {
                    if (sub.size() >= 2 && entity instanceof Player p) {
                        String action = sub.get(1);
                        if ("contains".equals(action)) {
                            value = inventoryContains(p, Values.asString(arg(args, cursor++)));
                            propIndex = 2;
                        } else if ("quantity".equals(action) || "count".equals(action)) {
                            value = inventoryQuantity(p, Values.asString(arg(args, cursor++)));
                            propIndex = 2;
                        } else {
                            value = p.getInventory();
                            propIndex = 1;
                        }
                    } else {
                        value = entity instanceof Player p ? p.getInventory() : null;
                        propIndex = 1;
                    }
                }
                default -> value = entity;
            }
        }
        for (int i = propIndex; i < sub.size(); i++) {
            value = Values.getProperty(value, sub.get(i));
        }
        return applyModifiers(value, segs, modStart, args, cursor, context);
    }

    private static Object resolveEvent(ScriptContext context, String[] segs, List<Object> args) {
        int cursor = 0;
        int start = 1;
        if (segs.length > 1 && segs[1].startsWith("#")) {
            int index = parseMarker(segs[1]);
            cursor = index + 1;
            start = 2;
        }
        int modStart = findModifier(segs, start);
        Object value = context.event();
        for (int i = start; i < modStart; i++) {
            value = Values.getProperty(value, segs[i]);
        }
        return applyModifiers(value, segs, modStart, args, cursor, context);
    }

    private static Object resolveServer(ScriptContext context, GlobalState globals, String[] segs, List<Object> args) {
        int cursor = 0;
        int start = 1;
        if (segs.length > 1 && segs[1].startsWith("#")) {
            int index = parseMarker(segs[1]);
            cursor = index + 1;
            start = 2;
        }
        int modStart = findModifier(segs, start);
        List<String> sub = subSegments(segs, start, modStart);
        Object value;
        int propIndex = 0;
        if (sub.isEmpty()) {
            value = Bukkit.getServer();
        } else {
            switch (sub.get(0)) {
                case "flag" -> {
                    String raw = Values.asString(arg(args, cursor++));
                    String[] parsed = splitDefault(raw);
                    String key = parsed[0];
                    Object defaultValue = parseLiteral(parsed[1]);
                    if (propIndexAfter(sub) && modStart < segs.length && "is_set".equals(segs[modStart])) {
                        return globals.has(key);
                    }
                    value = globals.get(key, defaultValue);
                    propIndex = 1;
                }
                case "has_flag" -> {
                    String key = Values.asString(arg(args, cursor++));
                    value = globals.has(key);
                    propIndex = 1;
                }
                case "online_players", "players" -> {
                    value = new ArrayList<>(Bukkit.getOnlinePlayers());
                    propIndex = 1;
                }
                case "max_players" -> {
                    value = (double) Bukkit.getMaxPlayers();
                    propIndex = 1;
                }
                case "name" -> {
                    value = Bukkit.getServer().getName();
                    propIndex = 1;
                }
                case "version" -> {
                    value = Bukkit.getServer().getVersion();
                    propIndex = 1;
                }
                case "motd" -> {
                    value = Bukkit.getServer().getMotd();
                    propIndex = 1;
                }
                case "worlds" -> {
                    value = new ArrayList<World>(Bukkit.getWorlds());
                    propIndex = 1;
                }
                case "tps" -> {
                    double[] tps = Bukkit.getServer().getTPS();
                    value = tps.length > 0 ? tps[0] : 20.0;
                    propIndex = 1;
                }
                case "current_tick" -> {
                    value = (double) Bukkit.getCurrentTick();
                    propIndex = 1;
                }
                case "online_players_count" -> {
                    value = (double) Bukkit.getOnlinePlayers().size();
                    propIndex = 1;
                }
                default -> value = null;
            }
        }
        for (int i = propIndex; i < sub.size(); i++) {
            value = Values.getProperty(value, sub.get(i));
        }
        return applyModifiers(value, segs, modStart, args, cursor, context);
    }

    private static Object resolveWorld(ScriptContext context, String[] segs, List<Object> args) {
        int cursor = 0;
        int start = 1;
        World world = null;
        if (segs.length > 1 && segs[1].startsWith("#")) {
            int index = parseMarker(segs[1]);
            cursor = index + 1;
            start = 2;
            Object selected = arg(args, index);
            if (selected instanceof World w) {
                world = w;
            } else if (selected != null) {
                world = Bukkit.getWorld(Values.asString(selected));
            }
        }
        if (world == null) {
            try {
                world = context.world();
            } catch (ScriptRuntimeException ignored) {
                // no world loaded
            }
        }
        int modStart = findModifier(segs, start);
        Object value = world;
        for (int i = start; i < modStart; i++) {
            value = Values.getProperty(value, segs[i]);
        }
        return applyModifiers(value, segs, modStart, args, cursor, context);
    }

    private static Object resolveUtil(ScriptContext context, String[] segs, List<Object> args) {
        int cursor = 0;
        int start = 1;
        if (segs.length > 1 && segs[1].startsWith("#")) {
            int index = parseMarker(segs[1]);
            cursor = index + 1;
            start = 2;
        }
        int modStart = findModifier(segs, start);
        List<String> sub = subSegments(segs, start, modStart);
        Object value = null;
        int a = cursor;
        if (sub.size() >= 2 && sub.get(0).equals("random")) {
            String kind = sub.get(1);
            String raw = Values.asString(arg(args, a++));
            cursor = a;
            if (kind.equals("int")) {
                double[] range = parseRange(raw);
                int min = (int) range[0];
                int max = (int) range[1];
                if (max < min) {
                    int tmp = min;
                    min = max;
                    max = tmp;
                }
                value = max == min ? (double) min : (double) ThreadLocalRandom.current().nextInt(min, max + 1);
            } else if (kind.equals("double") || kind.equals("float") || kind.equals("number")) {
                double[] range = parseRange(raw);
                double min = range[0];
                double max = range[1];
                if (max < min) {
                    double tmp = min;
                    min = max;
                    max = tmp;
                }
                value = max <= min ? min : ThreadLocalRandom.current().nextDouble(min, max);
            } else if (kind.equals("uuid")) {
                value = UUID.randomUUID().toString();
            } else if (kind.equals("list")) {
                List<String> options = splitList(raw);
                value = options.isEmpty() ? "" : options.get(ThreadLocalRandom.current().nextInt(options.size()));
            }
        } else if (sub.size() >= 1 && sub.get(0).equals("uuid") && sub.size() == 1) {
            value = UUID.randomUUID().toString();
        } else if (sub.size() >= 1 && (sub.get(0).equals("system_time") || sub.get(0).equals("now")
                || sub.get(0).equals("millis") || sub.get(0).equals("time"))) {
            value = (double) System.currentTimeMillis();
        } else if (sub.size() >= 1 && sub.get(0).equals("location")) {
            String raw = Values.asString(arg(args, a++));
            cursor = a;
            value = parseLocation(context, raw);
        } else if (sub.size() >= 2 && sub.get(0).equals("random") && sub.get(1).equals("uuid")) {
            value = UUID.randomUUID().toString();
        }
        return applyModifiers(value, segs, modStart, args, cursor, context);
    }

    private static Object resolveLocation(ScriptContext context, String[] segs, List<Object> args) {
        int cursor = 0;
        int start = 1;
        if (segs.length > 1 && segs[1].startsWith("#")) {
            int index = parseMarker(segs[1]);
            cursor = index + 1;
            start = 2;
        }
        int modStart = findModifier(segs, start);
        Object value = null;
        if (segs.length == start) {
            if (cursor < args.size()) {
                value = parseLocation(context, Values.asString(args.get(cursor++)));
            } else {
                value = context.event().get("location");
            }
        } else if (segs.length > start) {
            Object arg = arg(args, cursor);
            if (arg != null && (arg instanceof Location || Values.asString(arg).contains(","))) {
                value = parseLocation(context, Values.asString(args.get(cursor++)));
                start++;
            } else {
                value = context.event().get("location");
            }
        }
        for (int i = start; i < modStart; i++) {
            value = Values.getProperty(value, segs[i]);
        }
        return applyModifiers(value, segs, modStart, args, cursor, context);
    }

    private static Object resolveItem(ScriptContext context, String[] segs, List<Object> args) {
        int cursor = 0;
        int start = 1;
        if (segs.length > 1 && segs[1].startsWith("#")) {
            int index = parseMarker(segs[1]);
            cursor = index + 1;
            start = 2;
        }
        int modStart = findModifier(segs, start);
        Object value = context.item();
        for (int i = start; i < modStart; i++) {
            value = Values.getProperty(value, segs[i]);
        }
        return applyModifiers(value, segs, modStart, args, cursor, context);
    }

    /** Returns whether a path segment is a supported tag modifier. */
    public static boolean isModifier(String segment) {
        return segment != null && MODIFIERS.contains(segment.toLowerCase(Locale.ROOT));
    }

    /** Returns whether a modifier consumes a following bracket argument. */
    public static boolean modifierTakesArg(String modifier) {
        return switch (modifier.toLowerCase(Locale.ROOT)) {
            case "contains", "get", "join", "default", "split" -> true;
            default -> false;
        };
    }

    /** Applies a single modifier to a plain value (used for variable tag chains). */
    public static Object modify(Object value, String modifier, List<Object> args, ScriptContext context) {
        int[] cursor = {0};
        return applyModifier(value, modifier, args, cursor, context);
    }

    private static Object applyModifiers(Object initial, String[] segs, int modStart, List<Object> args, int argIndex, ScriptContext context) {
        Object value = initial;
        int[] cursor = {argIndex};
        for (int i = modStart; i < segs.length; i++) {
            value = applyModifier(value, segs[i], args, cursor, context);
        }
        return value;
    }

    private static Object applyModifier(Object value, String mod, List<Object> args, int[] cursor, ScriptContext context) {
        switch (mod) {
            case "as_location" -> {
                return context == null ? null : parseLocation(context, Values.toDisplayString(value));
            }
            case "as_entity" -> {
                try {
                    return Bukkit.getEntity(UUID.fromString(Values.toDisplayString(value).trim()));
                } catch (IllegalArgumentException exception) {
                    return null;
                }
            }
            case "as_player" -> {
                return Bukkit.getPlayerExact(Values.toDisplayString(value).trim());
            }
            case "as_int", "as_integer" -> {
                return (double) safeInt(value);
            }
            case "as_double", "as_float", "as_number" -> {
                return safeDouble(value);
            }
            case "as_bool", "as_boolean" -> {
                return toBool(value);
            }
            case "as_string", "as_str" -> {
                return Values.toDisplayString(value);
            }
            case "as_list" -> {
                return toList(value);
            }
            case "size", "length" -> {
                return (double) lengthOf(value);
            }
            case "is_empty" -> {
                return lengthOf(value) == 0;
            }
            case "not_empty" -> {
                return lengthOf(value) > 0;
            }
            case "first" -> {
                return firstLast(value, true);
            }
            case "last" -> {
                return firstLast(value, false);
            }
            case "contains" -> {
                return containsValue(value, arg(args, cursor[0]++));
            }
            case "get" -> {
                return getValue(value, arg(args, cursor[0]++));
            }
            case "join" -> {
                return joinList(value, Values.asString(arg(args, cursor[0]++)));
            }
            case "uppercase", "upper", "to_uppercase" -> {
                return Values.toDisplayString(value).toUpperCase(Locale.ROOT);
            }
            case "lowercase", "lower", "to_lowercase" -> {
                return Values.toDisplayString(value).toLowerCase(Locale.ROOT);
            }
            case "trim" -> {
                return Values.toDisplayString(value).trim();
            }
            case "is_number" -> {
                return isNumeric(value);
            }
            case "round" -> {
                return (double) Math.round(safeDouble(value));
            }
            case "abs" -> {
                return Math.abs(safeDouble(value));
            }
            case "floor" -> {
                return Math.floor(safeDouble(value));
            }
            case "ceil" -> {
                return Math.ceil(safeDouble(value));
            }
            case "default" -> {
                Object fallback = arg(args, cursor[0]++);
                return isMissing(value) ? fallback : value;
            }
            case "split" -> {
                String separator = Values.asString(arg(args, cursor[0]++));
                List<Object> parts = new ArrayList<>();
                if (!separator.isEmpty()) {
                    for (String part : Values.toDisplayString(value).split(java.util.regex.Pattern.quote(separator), -1)) {
                        parts.add(part);
                    }
                }
                return parts;
            }
            case "is_set", "exists" -> {
                return !isMissing(value);
            }
            default -> {
                // Unknown modifier: leave the value as is.
                return value;
            }
        }
    }

    private static boolean isNumeric(Object value) {
        if (value instanceof Number) {
            return true;
        }
        if (value == null) {
            return false;
        }
        try {
            Double.parseDouble(Values.toDisplayString(value).trim());
            return true;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private static boolean isMissing(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof String text) {
            return text.isEmpty();
        }
        if (value instanceof Collection<?> collection) {
            return collection.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        return false;
    }

    private static int lengthOf(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Collection<?> collection) {
            return collection.size();
        }
        if (value instanceof Map<?, ?> map) {
            return map.size();
        }
        if (value instanceof Object[] array) {
            return array.length;
        }
        if (value instanceof String text) {
            return text.length();
        }
        return 0;
    }

    private static Object firstLast(Object value, boolean first) {
        if (value instanceof List<?> list) {
            return list.isEmpty() ? null : list.get(first ? 0 : list.size() - 1);
        }
        if (value instanceof Collection<?> collection) {
            List<Object> list = new ArrayList<>(collection);
            return list.isEmpty() ? null : list.get(first ? 0 : list.size() - 1);
        }
        if (value instanceof String text) {
            return text.isEmpty() ? null : String.valueOf(text.charAt(first ? 0 : text.length() - 1));
        }
        return null;
    }

    private static boolean containsValue(Object value, Object needle) {
        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                if (Values.equalsValues(item, needle)
                        || Values.toDisplayString(item).equalsIgnoreCase(Values.toDisplayString(needle))) {
                    return true;
                }
            }
            return false;
        }
        if (value instanceof Map<?, ?> map) {
            String key = Values.asString(needle);
            return map.containsKey(key) || map.keySet().stream()
                    .anyMatch(k -> Values.toDisplayString(k).equalsIgnoreCase(key));
        }
        if (value instanceof String text) {
            return text.contains(Values.asString(needle));
        }
        return false;
    }

    private static Object getValue(Object value, Object key) {
        if (value instanceof Map<?, ?> map) {
            if (map.containsKey(key)) {
                return map.get(key);
            }
            String wanted = Values.asString(key);
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (Values.asString(entry.getKey()).equalsIgnoreCase(wanted)) {
                    return entry.getValue();
                }
            }
            return null;
        }
        if (value instanceof List<?> list) {
            int index = safeInt(key);
            return index >= 0 && index < list.size() ? list.get(index) : null;
        }
        if (value instanceof String text) {
            int index = safeInt(key);
            return index >= 0 && index < text.length() ? String.valueOf(text.charAt(index)) : null;
        }
        if (value instanceof Object[] array) {
            int index = safeInt(key);
            return index >= 0 && index < array.length ? array[index] : null;
        }
        return null;
    }

    private static String joinList(Object value, String separator) {
        if (!(value instanceof Collection<?> collection)) {
            return Values.toDisplayString(value);
        }
        StringBuilder builder = new StringBuilder();
        boolean first = true;
        for (Object item : collection) {
            if (!first) {
                builder.append(separator);
            }
            first = false;
            builder.append(Values.toDisplayString(item));
        }
        return builder.toString();
    }

    private static List<Object> toList(Object value) {
        if (value instanceof Collection<?> collection) {
            return new ArrayList<>(collection);
        }
        if (value instanceof Object[] array) {
            return new ArrayList<>(Arrays.asList(array));
        }
        if (value == null) {
            return new ArrayList<>();
        }
        String text = Values.toDisplayString(value);
        List<Object> result = new ArrayList<>();
        if (text.contains("|")) {
            for (String part : text.split("\\|", -1)) {
                result.add(part);
            }
        } else {
            result.add(value);
        }
        return result;
    }

    private static int safeInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof Boolean bool) {
            return bool ? 1 : 0;
        }
        if (value == null) {
            return 0;
        }
        try {
            return (int) Double.parseDouble(Values.asString(value).trim());
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private static double safeDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof Boolean bool) {
            return bool ? 1.0 : 0.0;
        }
        if (value == null) {
            return 0.0;
        }
        try {
            return Double.parseDouble(Values.asString(value).trim());
        } catch (NumberFormatException exception) {
            return 0.0;
        }
    }

    private static boolean toBool(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.doubleValue() != 0.0;
        }
        if (value == null) {
            return false;
        }
        String text = Values.asString(value).trim().toLowerCase(Locale.ROOT);
        return switch (text) {
            case "true", "yes", "on", "1" -> true;
            case "false", "no", "off", "0", "" -> false;
            default -> true;
        };
    }

    private static Object parseLiteral(String raw) {
        if (raw == null) {
            return 0.0;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return 0.0;
        }
        if (value.equalsIgnoreCase("true")) {
            return true;
        }
        if (value.equalsIgnoreCase("false")) {
            return false;
        }
        if (value.equalsIgnoreCase("null")) {
            return null;
        }
        if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            return value;
        }
    }

    private static String[] splitDefault(String raw) {
        int split = raw.indexOf('=');
        if (split < 0) {
            return new String[]{raw.trim(), "0"};
        }
        return new String[]{raw.substring(0, split).trim(), raw.substring(split + 1).trim()};
    }

    private static double[] parseRange(String raw) {
        String text = raw == null ? "" : raw.trim();
        String sep = text.contains("..") ? "\\.\\." : "[,|]";
        String[] parts = text.split(sep);
        if (parts.length < 2) {
            double single = safeDouble(text);
            return new double[]{single, single};
        }
        return new double[]{safeDouble(parts[0]), safeDouble(parts[1])};
    }

    private static List<String> splitList(String raw) {
        List<String> options = new ArrayList<>();
        for (String part : raw.split("\\s*\\|\\s*|\\s*,\\s*")) {
            if (!part.isEmpty()) {
                options.add(part);
            }
        }
        return options;
    }

    private static Location parseLocation(ScriptContext context, String raw) {
        String text = raw == null ? "" : raw.trim();
        String[] parts = text.split("\\s*,\\s*");
        if (parts.length < 3) {
            throw new ScriptRuntimeException("Invalid location tag '" + raw + "' (expected x,y,z[,world[,yaw,pitch]])");
        }
        World world = null;
        if (parts.length >= 4) {
            world = Bukkit.getWorld(parts[3].trim());
        }
        if (world == null) {
            try {
                world = context.world();
            } catch (ScriptRuntimeException ignored) {
                world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
            }
        }
        double x = safeDouble(parts[0]);
        double y = safeDouble(parts[1]);
        double z = safeDouble(parts[2]);
        float yaw = parts.length >= 5 ? (float) safeDouble(parts[4]) : 0f;
        float pitch = parts.length >= 6 ? (float) safeDouble(parts[5]) : 0f;
        return new Location(world, x, y, z, yaw, pitch);
    }

    private static boolean inventoryContains(Player player, String spec) {
        return inventoryQuantity(player, spec) > 0.0;
    }

    private static double inventoryQuantity(Player player, String spec) {
        double count = 0.0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            if (matchesSpec(stack, spec)) {
                count += stack.getAmount();
            }
        }
        return count;
    }

    private static boolean matchesSpec(ItemStack stack, String spec) {
        Material material = matchMaterial(spec);
        if (material != null && stack.getType() == material) {
            return true;
        }
        var meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        String id = meta.getPersistentDataContainer().get(
                io.fytchj.darksnow.core.items.ItemKeys.ITEM_ID,
                org.bukkit.persistence.PersistentDataType.STRING);
        return id != null && id.equalsIgnoreCase(spec);
    }

    private static Material matchMaterial(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Material material = Material.matchMaterial(raw.trim());
        if (material != null) {
            return material;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        if (normalized.contains(":")) {
            normalized = normalized.substring(normalized.indexOf(':') + 1);
        }
        material = Material.matchMaterial(normalized);
        if (material != null) {
            return material;
        }
        try {
            return Material.valueOf(normalized);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static int parseMarker(String segment) {
        try {
            return Integer.parseInt(segment.substring(1));
        } catch (RuntimeException exception) {
            return 0;
        }
    }

    private static Object arg(List<Object> args, int index) {
        return index >= 0 && index < args.size() ? args.get(index) : null;
    }

    private static int findModifier(String[] segs, int start) {
        for (int i = start; i < segs.length; i++) {
            if (i > start && "inventory".equals(segs[i - 1])
                    && ("contains".equals(segs[i]) || "quantity".equals(segs[i]) || "count".equals(segs[i]))) {
                continue;
            }
            if (MODIFIERS.contains(segs[i])) {
                return i;
            }
        }
        return segs.length;
    }

    private static List<String> subSegments(String[] segs, int start, int end) {
        List<String> result = new ArrayList<>(Math.max(0, end - start));
        for (int i = start; i < end; i++) {
            result.add(segs[i]);
        }
        return result;
    }
}
