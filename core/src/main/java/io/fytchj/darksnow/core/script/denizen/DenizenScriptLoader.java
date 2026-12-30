package io.fytchj.darksnow.core.script.denizen;

import io.fytchj.darksnow.core.script.Triggers;
import io.fytchj.darksnow.core.script.ast.Ast;
import io.fytchj.darksnow.core.script.builtins.DenizenTags;
import io.fytchj.darksnow.core.script.parser.ParsedScript;
import io.fytchj.darksnow.core.script.parser.Parser;
import io.fytchj.darksnow.core.script.parser.ScriptParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.Yaml;

/**
 * Native Denizen-style YAML script compiler for DarkSnow.
 *
 * <p>This is not a bridge to the Denizen plugin: YAML scripts are compiled once
 * into the same immutable {@link Ast} used by DarkScript and executed by the
 * resumable DarkSnow interpreter (single scheduler, AST cache, step/time limits).
 * Supported YAML shape:</p>
 *
 * <pre>
 * my_script:
 *   type: task
 *   script:
 *     - narrate "Hello &lt;player.name&gt;!"
 *     - define mood:&lt;player.health&gt;
 *     - if &lt;mood&gt; &lt; 10:
 *       - narrate "Careful..."
 *     - else:
 *       - narrate "Ready."
 *   events:
 *     player breaks block:
 *       - narrate "Block broken by &lt;player.name&gt;"
 * </pre>
 *
 * <p>Commands map onto whitelisted DarkScript builtins; there is no reflection,
 * file or network access from scripts.</p>
 */
public final class DenizenScriptLoader {

    private static final Pattern DEFINE = Pattern.compile(
            "(?i)^define\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*[: ]\\s*(.+)$");
    private static final Pattern NUMBER_LITERAL = Pattern.compile("-?\\d+(\\.\\d+)?");
    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern CALL_TOKEN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*\\(.*\\)");

    private static final Map<String, String> EVENT_ALIASES = Map.ofEntries(
            Map.entry("player_breaks_block", Triggers.BLOCK_BREAK),
            Map.entry("player_places_block", Triggers.BLOCK_PLACE),
            Map.entry("player_attacks", Triggers.PLAYER_ATTACK),
            Map.entry("player_attacks_entity", Triggers.PLAYER_ATTACK),
            Map.entry("player_is_damaged", Triggers.PLAYER_DAMAGED),
            Map.entry("player_kills_entity", Triggers.PLAYER_KILL),
            Map.entry("player_kills", Triggers.PLAYER_KILL),
            Map.entry("player_dies", Triggers.PLAYER_DEATH),
            Map.entry("player_respawns", Triggers.PLAYER_RESPAWN),
            Map.entry("player_consumes_item", Triggers.PLAYER_CONSUME),
            Map.entry("player_jumps", Triggers.PLAYER_JUMP),
            Map.entry("player_sneaks", Triggers.PLAYER_SNEAK),
            Map.entry("projectile_hits", Triggers.PROJECTILE_HIT),
            Map.entry("player_right_clicks", Triggers.ITEM_RIGHT_CLICK),
            Map.entry("player_right_clicks_block", Triggers.ITEM_RIGHT_CLICK),
            Map.entry("player_right_clicks_entity", Triggers.ITEM_RIGHT_CLICK),
            Map.entry("player_left_clicks", Triggers.ITEM_LEFT_CLICK),
            Map.entry("player_left_clicks_block", Triggers.ITEM_LEFT_CLICK),
            Map.entry("player_left_clicks_entity", Triggers.ITEM_LEFT_CLICK),
            Map.entry("player_swaps_hands", Triggers.PLAYER_SWAP_HAND),
            Map.entry("player_swaps_hand_items", Triggers.PLAYER_SWAP_HAND),
            Map.entry("player_sneak_swaps_hands", Triggers.PLAYER_SNEAK_SWAP_HAND),
            Map.entry("player_joins", Triggers.PLAYER_JOIN),
            Map.entry("player_quits", Triggers.PLAYER_QUIT),
            Map.entry("player_quits_server", Triggers.PLAYER_QUIT),
            Map.entry("player_joins_server", Triggers.PLAYER_JOIN),
            Map.entry("player_moves", Triggers.PLAYER_MOVE),
            Map.entry("player_chats", Triggers.PLAYER_CHAT),
            Map.entry("player_drops_item", Triggers.PLAYER_DROP_ITEM),
            Map.entry("player_pickups_item", Triggers.PLAYER_PICKUP_ITEM),
            Map.entry("player_picks_up_item", Triggers.PLAYER_PICKUP_ITEM),
            Map.entry("player_clicks_inventory", Triggers.INVENTORY_CLICK),
            Map.entry("player_opens_inventory", Triggers.INVENTORY_OPEN),
            Map.entry("inventory_clicked", Triggers.INVENTORY_CLICK),
            Map.entry("entity_damaged", Triggers.ENTITY_DAMAGED),
            Map.entry("entity_dies", Triggers.ENTITY_DEATH),
            Map.entry("entity_spawns", Triggers.ENTITY_SPAWN),
            Map.entry("weather_changes", Triggers.WEATHER_CHANGE),
            Map.entry("time_changes", Triggers.TIME_CHANGE),
            Map.entry("server_tick", Triggers.SERVER_TICK),
            Map.entry("player_breaks_item", Triggers.ITEM_BREAK),
            Map.entry("item_breaks", Triggers.ITEM_BREAK),
            Map.entry("player_damages_item", Triggers.ITEM_DAMAGE)
    );

    /**
     * Commands that are passed straight through to a DarkScript builtin with
     * the same name. Keep in sync with {@code Builtins.registerAll()}.
     */
    private static final Set<String> DIRECT_BUILTINS = Set.of(
            "say", "actionbar", "broadcast", "tell", "title", "log", "papi",
            "damage", "particle", "ring", "sound", "potion", "velocity", "launch", "push", "pull",
            "rotate", "face", "shoot", "teleport", "summon", "spawn", "lightning", "strike",
            "inventory_clear", "explosion", "kill",
            "loc", "offset", "distance", "entities_near", "nearest_entity", "entity_velocity",
            "entity_category", "soul_cap", "is_boss", "is_player", "is_monster", "is_animal",
            "ray_target", "ray_block", "line_of_sight",
            "model_spawn", "model_remove", "model_animate", "model_stop", "model_exists",
            "mythic_spawn", "mythic_skill", "mythic_is_mob", "mythic_mob_type", "mythic_level",
            "mythic_despawn",
            "state_get", "state_set", "state_add", "state_has", "state_remove",
            "entity_state_get", "entity_state_set", "entity_state_add", "entity_state_has",
            "entity_state_remove", "global_state_get", "global_state_set", "global_state_add",
            "global_state_has", "global_state_remove", "global_state_keys", "global_state_clear",
            "give_item", "take_item", "drop_item", "count_item", "item_in_hand", "item_id",
            "inventory_contains", "inventory_quantity", "equip_item", "unequip_item",
            "block_type", "set_block", "break_block", "toggle_block",
            "set_health", "set_fire", "clear_potions", "has_potion",
            "set_glowing", "set_invisible", "set_oxygen", "set_flying", "set_level",
            "give_exp", "set_experience", "set_exp_progress", "set_food_level",
            "set_walk_speed", "set_fly_speed", "adjust_entity", "teleport_relative",
            "set_world_time", "set_weather", "world_weather", "set_gamerule", "play_sound_to",
            "map_of", "map_keys", "map_values", "map_entries",
            "wave", "beam", "helix", "sphere",
            "random", "irandom", "chance", "sin", "cos", "sqrt", "floor", "ceil", "round",
            "abs", "min", "max", "len", "upper", "lower", "str", "int", "clamp", "lerp",
            "sign", "atan2", "hypot", "pi",
            "join", "split", "replace", "substring", "contains", "starts_with", "ends_with",
            "list_add", "list_get", "list_contains", "list_remove",
            "world_time", "is_daytime", "has_permission", "run_script", "dn_tag", "var_remove"
    );

    private static final Set<String> EXTRA_COMMANDS = Set.of(
            "waituntil", "choose", "definemap", "adjust", "give", "take", "drop", "equip",
            "unequip", "health", "heal", "feed", "oxygen", "experience", "fly", "burn", "glow",
            "invisible", "time", "weather", "gamerule", "playsound", "playeffect", "switch",
            "proc", "narrate", "chat", "define", "assign", "flag", "wait", "run", "debug", "log",
            "inventory",
            "actionbar", "broadcast", "determine", "return", "tell", "title", "play", "sleep",
            "inject", "yield", "queue", "note", "stop", "break", "continue",
            "random"
    );

    private static final Set<String> EXPRESSION_IDENTIFIERS = Set.of(
            "player", "target", "item", "event", "ability", "args", "true", "false", "null"
    );

    /** Bare Denizen context names that resolve to the event map on their own. */
    private static final Set<String> EVENT_ROOTS = Set.of(
            "entity", "damager", "victim", "damage", "cause", "block_type", "location"
    );

    /** Tag roots resolved by {@code dn_tag(path, args...)} at runtime. */
    private static final Set<String> KNOWN_TAG_ROOTS = Set.of(
            "player", "target", "entity", "context", "event", "server", "global",
            "world", "util", "location", "item"
    );

    private static final Set<String> MECHANISM_KEYS = Set.of(
            "health", "max_health", "absorption", "food", "food_level", "saturation",
            "oxygen", "air", "remaining_air", "fire", "fire_ticks", "burning", "glowing",
            "glow", "invisible", "gravity", "walk_speed", "movement_speed", "fly_speed",
            "flying_speed", "level", "exp", "experience", "attack_damage", "armor",
            "armor_toughness", "knockback_resistance", "scale"
    );

    private static final Set<String> EQUIP_SLOTS = Set.of(
            "hand", "main_hand", "mainhand", "offhand", "off_hand", "shield", "head",
            "helmet", "chest", "chestplate", "legs", "leggings", "leg", "feet", "boots"
    );

    private DenizenScriptLoader() {}

    /** Loads all top-level scripts from one YAML file. */
    public static Map<String, ParsedScript> loadAll(String baseName, String yamlSource, Logger logger) {
        Map<String, ParsedScript> result = new LinkedHashMap<>();
        Object rootObject = new Yaml().load(yamlSource);
        if (!(rootObject instanceof Map<?, ?> root)) {
            throw new ScriptParseException("Denizen YAML script must be a mapping [" + baseName + "]");
        }
        if (isScriptBody(root)) {
            result.put(baseName, new Compiler(baseName, root, logger).compile());
            return result;
        }
        int count = 0;
        for (Map.Entry<?, ?> entry : root.entrySet()) {
            if (entry.getKey() == null) continue;
            Object value = entry.getValue();
            if (!(value instanceof Map<?, ?> body) || !isScriptBody(body)) continue;
            String key = String.valueOf(entry.getKey()).trim();
            String name = count == 0 ? baseName : baseName + "/" + key;
            result.put(name, new Compiler(name, body, logger).compile());
            count++;
        }
        if (result.isEmpty()) {
            throw new ScriptParseException("No Denizen script definitions found in " + baseName);
        }
        return result;
    }

    private static boolean isScriptBody(Map<?, ?> map) {
        return map.containsKey("script") || map.containsKey("events") || map.containsKey("type")
                || map.containsKey("procedures") || map.containsKey("procedure");
    }

    private static String mapEvent(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        // Drop Denizen event switches such as "priority:high" or "chance:50".
        StringBuilder name = new StringBuilder();
        for (String part : value.split("\\s+")) {
            if (part.contains(":")) continue;
            if (name.length() > 0) name.append(' ');
            name.append(part);
        }
        String canonical = Triggers.canonical(name.toString().replace(' ', '_'));
        if (Triggers.isKnown(canonical)) return canonical;
        return EVENT_ALIASES.get(canonical);
    }

    private static final class Compiler {
        private final String name;
        private final Map<?, ?> root;
        private final Logger logger;
        private final Map<String, Ast.FunctionDef> functions = new LinkedHashMap<>();
        private final Map<String, Ast.Block> events = new LinkedHashMap<>();
        private final Set<String> definitions = new LinkedHashSet<>();
        private int uniqueCounter;

        Compiler(String name, Map<?, ?> root, Logger logger) {
            this.name = name;
            this.root = root;
            this.logger = logger;
        }

        ParsedScript compile() {
            Object proceduresNode = root.get("procedures");
            if (!(proceduresNode instanceof Map<?, ?>)) {
                proceduresNode = root.get("procedure");
            }
            if (proceduresNode instanceof Map<?, ?> procedures) {
                for (Map.Entry<?, ?> entry : procedures.entrySet()) {
                    if (entry.getKey() == null) continue;
                    String procName = String.valueOf(entry.getKey()).trim().toLowerCase(Locale.ROOT);
                    Object bodyNode = entry.getValue();
                    if (bodyNode instanceof Map<?, ?> wrapper && wrapper.containsKey("script")) {
                        bodyNode = wrapper.get("script");
                    }
                    Ast.Block body = new Ast.Block(parseCommands(asList(bodyNode)));
                    if (!body.statements().isEmpty()) {
                        functions.put(procName, new Ast.FunctionDef(procName, List.of(), body));
                    }
                }
            }
            Object eventsNode = root.get("events");
            if (eventsNode instanceof Map<?, ?> eventsMap) {
                for (Map.Entry<?, ?> entry : eventsMap.entrySet()) {
                    if (entry.getKey() == null) continue;
                    String eventName = String.valueOf(entry.getKey());
                    String trigger = mapEvent(eventName);
                    if (trigger == null) {
                        warn("Unknown event '" + eventName + "' skipped");
                        continue;
                    }
                    Object bodyNode = entry.getValue();
                    if (bodyNode instanceof Map<?, ?> wrapper && wrapper.containsKey("script")) {
                        bodyNode = wrapper.get("script");
                    }
                    Ast.Block body = new Ast.Block(parseCommands(asList(bodyNode)));
                    if (!body.statements().isEmpty()) {
                        events.put(trigger, body);
                    }
                }
            }
            Object scriptNode = root.get("script");
            Ast.Block main = new Ast.Block(parseCommands(asList(scriptNode)));
            return new ParsedScript(Map.copyOf(functions), Map.copyOf(events), main);
        }

        private List<?> asList(Object node) {
            if (node == null) return List.of();
            if (node instanceof List<?> list) return list;
            return List.of(node);
        }

        private List<Ast.Stmt> parseCommands(List<?> items) {
            List<Ast.Stmt> result = new ArrayList<>();
            int index = 0;
            while (index < items.size()) {
                Object item = items.get(index);
                if (item == null) {
                    index++;
                    continue;
                }
                if (item instanceof String text) {
                    Ast.Stmt statement = compileCommand(text);
                    if (statement != null) result.add(statement);
                    index++;
                    continue;
                }
                if (item instanceof Map<?, ?> map) {
                    String firstKey = map.isEmpty() ? "" : String.valueOf(map.keySet().iterator().next());
                    if (isIfHeader(firstKey)) {
                        int[] cursor = {index};
                        Ast.Stmt statement = compileIfChain(items, cursor);
                        if (statement != null) result.add(statement);
                        index = cursor[0];
                        continue;
                    }
                    if (isElseHeader(firstKey)) {
                        warn("Unexpected '" + firstKey + "' without if");
                        index++;
                        continue;
                    }
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        String key = entry.getKey() == null ? "" : String.valueOf(entry.getKey()).trim();
                        result.addAll(compileBlockCommand(key, entry.getValue()));
                    }
                    index++;
                    continue;
                }
                index++;
            }
            return result;
        }

        private boolean isIfHeader(String key) {
            String lower = key.toLowerCase(Locale.ROOT).trim();
            return lower.startsWith("if ") || lower.equals("if");
        }

        private boolean isElseHeader(String key) {
            String lower = key.toLowerCase(Locale.ROOT).trim();
            return lower.equals("else") || lower.startsWith("else if ") || lower.startsWith("else_if ")
                    || lower.startsWith("elif ");
        }

        private Ast.Stmt compileIfChain(List<?> items, int[] cursor) {
            List<Ast.Branch> branches = new ArrayList<>();
            Ast.Block elseBody = null;
            boolean first = true;
            while (cursor[0] < items.size()) {
                Object item = items.get(cursor[0]);
                if (!(item instanceof Map<?, ?> map) || map.isEmpty()) break;
                String key = String.valueOf(map.keySet().iterator().next()).trim();
                String lower = key.toLowerCase(Locale.ROOT);
                Object value = map.values().iterator().next();
                if (first) {
                    if (!isIfHeader(key)) break;
                    String conditionText = key.length() > 2 ? key.substring(2).trim() : "";
                    Ast.Expr condition = compileCondition(conditionText);
                    branches.add(new Ast.Branch(condition,
                            new Ast.Block(parseCommands(asList(value)))));
                    first = false;
                    cursor[0]++;
                    continue;
                }
                if (lower.equals("else")) {
                    elseBody = new Ast.Block(parseCommands(asList(value)));
                    cursor[0]++;
                    break;
                }
                if (lower.startsWith("else if ") || lower.startsWith("else_if ") || lower.startsWith("elif ")) {
                    int cut;
                    if (lower.startsWith("else if ")) cut = 8;
                    else if (lower.startsWith("else_if ")) cut = 8;
                    else cut = 5;
                    String conditionText = key.substring(cut).trim();
                    branches.add(new Ast.Branch(compileCondition(conditionText),
                            new Ast.Block(parseCommands(asList(value)))));
                    cursor[0]++;
                    continue;
                }
                break;
            }
            return new Ast.If(branches, elseBody);
        }

        private List<Ast.Stmt> compileBlockCommand(String key, Object value) {
            String lower = key.toLowerCase(Locale.ROOT).trim();
            // YAML splits an unquoted plain scalar at the first ": " — for example
            // `- narrate "Time: now"` arrives as {`narrate "Time`: `now"`}. Rejoin it
            // when the key looks like a known command.
            if (!key.endsWith(":") && value != null && !(value instanceof List<?>) && !(value instanceof Map<?, ?>)
                    && isKnownCommandStart(lower)) {
                Ast.Stmt reconstructed = compileCommand(key + ": " + value);
                if (reconstructed != null) return List.of(reconstructed);
            }
            if (lower.startsWith("foreach ") || lower.equals("foreach")) {
                return compileForeachBlock(key, value);
            }
            if (lower.startsWith("while ")) {
                Ast.Expr condition = compileCondition(key.substring(6).trim());
                return List.of(new Ast.While(condition, new Ast.Block(parseCommands(asList(value)))));
            }
            if (lower.startsWith("chance ")) {
                String raw = key.substring(7).trim();
                if (raw.endsWith("%")) raw = raw.substring(0, raw.length() - 1).trim();
                Ast.Expr percent = compileExpression(raw);
                Ast.Block body = new Ast.Block(parseCommands(asList(value)));
                return List.of(new Ast.If(List.of(new Ast.Branch(
                        new Ast.Call("chance", List.of(percent)), body)), null));
            }
            if (lower.startsWith("repeat ") || lower.equals("repeat")) {
                return compileRepeatBlock(key, value);
            }
            if (lower.startsWith("random") || lower.equals("random")) {
                return compileRandomBlock(key, value);
            }
            if (lower.startsWith("choose ") || lower.equals("choose")) {
                return compileChooseBlock(key, value);
            }
            if (lower.startsWith("definemap ") || lower.equals("definemap")) {
                if (value instanceof Map<?, ?> map) {
                    return compileDefineMapBlock(key, map);
                }
                Ast.Stmt command = compileCommand(key);
                return command == null ? List.of() : List.of(command);
            }
            // A nested block without a block header: flatten it.
            List<Ast.Stmt> nested = parseCommands(asList(value));
            if (nested.isEmpty()) return List.of();
            // Attempt to treat the key as a command with a trailing colon (e.g. "run script:").
            if (!key.endsWith(":")) {
                return nested;
            }
            Ast.Stmt command = compileCommand(key.substring(0, key.length() - 1));
            return command == null ? List.of() : List.of(command);
        }

        private List<Ast.Stmt> compileForeachBlock(String key, Object value) {
            String rest = key.length() > "foreach".length() ? key.substring("foreach".length()).trim() : "";
            List<String> tokens = splitTokens(rest);
            String valueVar = "value";
            String keyVar = null;
            String indexVar = "loop_index";
            List<String> iterableParts = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("as:")) {
                    String var = token.substring(3).trim();
                    if (NAME.matcher(var).matches()) valueVar = var;
                    else warn("Invalid foreach 'as:' variable '" + var + "'");
                } else if (lower.startsWith("key:")) {
                    String var = token.substring(4).trim();
                    if (NAME.matcher(var).matches()) keyVar = var;
                    else warn("Invalid foreach 'key:' variable '" + var + "'");
                } else if (lower.startsWith("index:")) {
                    String var = token.substring(6).trim();
                    if (NAME.matcher(var).matches()) indexVar = var;
                    else warn("Invalid foreach 'index:' variable '" + var + "'");
                } else if (lower.equals("stop") || lower.equals("next")) {
                    // Denizen loop control inside foreach is represented by the block structure.
                } else {
                    iterableParts.add(token);
                }
            }
            if (iterableParts.isEmpty()) {
                warn("Invalid foreach header '" + key + "': missing iterable");
                return List.of();
            }
            Ast.Expr iterable = compileDynamicExpr(joinTokens(iterableParts));
            definitions.add(valueVar);
            definitions.add(indexVar);
            if (keyVar != null) definitions.add(keyVar);
            Ast.Block body = new Ast.Block(parseCommands(asList(value)));
            return List.of(new Ast.ForEach(valueVar, keyVar, indexVar, iterable, body));
        }

        private List<Ast.Stmt> compileRepeatBlock(String key, Object value) {
            String rest = key.length() > "repeat".length() ? key.substring("repeat".length()).trim() : "";
            List<String> tokens = splitTokens(rest);
            String valueVar = "value";
            String countRaw = null;
            String fromRaw = null;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("from:")) {
                    fromRaw = token.substring(5).trim();
                } else if (lower.startsWith("as:")) {
                    String var = token.substring(3).trim();
                    if (NAME.matcher(var).matches()) valueVar = var;
                    else warn("Invalid repeat 'as:' variable '" + var + "'");
                } else if (lower.equals("stop") || lower.equals("next")) {
                    // handled by break/continue in the body
                } else if (countRaw == null) {
                    countRaw = token;
                } else {
                    countRaw = countRaw + " " + token;
                }
            }
            if (countRaw == null || countRaw.isBlank()) {
                warn("Invalid repeat header '" + key + "': missing count");
                return List.of();
            }
            Ast.Expr count = compileDynamicExpr(countRaw);
            Ast.Expr from = fromRaw == null ? null : compileDynamicExpr(fromRaw);
            definitions.add(valueVar);
            Ast.Block body = new Ast.Block(parseCommands(asList(value)));
            return List.of(new Ast.Repeat(valueVar, count, from, body));
        }

        private List<Ast.Stmt> compileRandomBlock(String key, Object value) {
            List<?> items = asList(value);
            if (items.isEmpty()) {
                warn("Invalid random block '" + key + "': no branches");
                return List.of();
            }
            List<Ast.Block> branches = new ArrayList<>();
            for (Object item : items) {
                if (item == null) continue;
                if (item instanceof List<?> list) branches.add(new Ast.Block(parseCommands(list)));
                else branches.add(new Ast.Block(parseCommands(List.of(item))));
            }
            if (branches.isEmpty()) {
                warn("Invalid random block '" + key + "': no executable branches");
                return List.of();
            }
            return List.of(new Ast.Random(branches));
        }

        private List<Ast.Stmt> compileChooseBlock(String key, Object value) {
            String rest = key.length() > "choose".length() ? key.substring("choose".length()).trim() : "";
            if (rest.isEmpty()) {
                warn("Invalid choose header '" + key + "': missing value");
                return List.of();
            }
            Ast.Expr subject = compileDynamicExpr(rest);
            String temp = freshVariable("__choose_");
            definitions.add(temp);
            List<Ast.Branch> branches = new ArrayList<>();
            Ast.Block elseBody = null;
            if (value instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    String label = entry.getKey() == null ? "" : String.valueOf(entry.getKey()).trim();
                    Ast.Block body = new Ast.Block(parseCommands(asList(entry.getValue())));
                    if (isDefaultLabel(label)) {
                        elseBody = body;
                    } else {
                        branches.add(new Ast.Branch(matchLabel(temp, label), body));
                    }
                }
            } else if (value instanceof List<?> list) {
                for (Object item : list) {
                    if (!(item instanceof Map<?, ?> map)) continue;
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        String rawLabel = entry.getKey() == null ? "" : String.valueOf(entry.getKey()).trim();
                        String lowerLabel = rawLabel.toLowerCase(Locale.ROOT);
                        if (lowerLabel.startsWith("case ")) rawLabel = rawLabel.substring(5).trim();
                        else if (lowerLabel.equals("case")) rawLabel = "default";
                        Ast.Block body = new Ast.Block(parseCommands(asList(entry.getValue())));
                        if (isDefaultLabel(rawLabel)) {
                            elseBody = body;
                        } else {
                            branches.add(new Ast.Branch(matchLabel(temp, rawLabel), body));
                        }
                    }
                }
            } else {
                warn("Invalid choose block '" + key + "': expected a mapping of cases");
                return List.of();
            }
            List<Ast.Stmt> statements = new ArrayList<>();
            statements.add(new Ast.Assign(temp, subject));
            statements.add(new Ast.If(branches, elseBody));
            return statements;
        }

        private boolean isDefaultLabel(String label) {
            String lower = label.trim().toLowerCase(Locale.ROOT);
            return lower.isEmpty() || lower.equals("default") || lower.equals("else") || lower.equals("_");
        }

        private Ast.Expr matchLabel(String variable, String label) {
            List<Ast.Expr> comparisons = new ArrayList<>();
            for (String part : label.split("\\|")) {
                String value = part.trim();
                if (value.isEmpty()) continue;
                Ast.Expr rhs = compileDynamicExpr(value);
                comparisons.add(new Ast.Binary("==", new Ast.Variable(variable), rhs));
            }
            if (comparisons.isEmpty()) {
                return new Ast.Binary("==", new Ast.Variable(variable), new Ast.Literal(label));
            }
            Ast.Expr combined = comparisons.get(0);
            for (int i = 1; i < comparisons.size(); i++) {
                combined = new Ast.Binary("or", combined, comparisons.get(i));
            }
            return combined;
        }

        private List<Ast.Stmt> compileDefineMapBlock(String key, Map<?, ?> map) {
            String rest = key.length() > "definemap".length() ? key.substring("definemap".length()).trim() : "";
            List<String> tokens = splitTokens(rest);
            if (tokens.isEmpty()) {
                warn("Invalid definemap header '" + key + "': missing name");
                return List.of();
            }
            String variable = stripQuotes(tokens.get(0)).trim();
            if (!NAME.matcher(variable).matches()) {
                warn("Invalid definemap variable name '" + variable + "'");
                return List.of();
            }
            List<Ast.Expr> args = new ArrayList<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() == null) continue;
                args.add(new Ast.Literal(String.valueOf(entry.getKey())));
                args.add(yamlValueExpr(entry.getValue()));
            }
            definitions.add(variable);
            return List.of(new Ast.Assign(variable, new Ast.Call("map_of", args)));
        }

        private Ast.Expr yamlValueExpr(Object value) {
            if (value == null) return new Ast.Literal(null);
            if (value instanceof List<?> list) {
                List<Ast.Expr> elements = new ArrayList<>();
                for (Object element : list) elements.add(yamlValueExpr(element));
                return new Ast.ListExpr(elements);
            }
            if (value instanceof Number number) return new Ast.Literal(number.doubleValue());
            if (value instanceof Boolean bool) return new Ast.Literal(bool);
            if (value instanceof Map<?, ?> map) {
                List<Ast.Expr> pairs = new ArrayList<>();
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    pairs.add(new Ast.Literal(String.valueOf(entry.getKey())));
                    pairs.add(yamlValueExpr(entry.getValue()));
                }
                return new Ast.Call("map_of", pairs);
            }
            return compileDynamicExpr(String.valueOf(value));
        }

        private boolean isKnownCommandStart(String lowerKey) {
            if (lowerKey.startsWith("narrate ") || lowerKey.startsWith("chat ") || lowerKey.startsWith("define ")
                    || lowerKey.startsWith("flag ") || lowerKey.equals("wait") || lowerKey.startsWith("wait ")
                    || lowerKey.startsWith("wait(")
                    || lowerKey.startsWith("play ") || lowerKey.startsWith("playsound ")
                    || lowerKey.startsWith("playeffect ")
                    || lowerKey.startsWith("run ") || lowerKey.startsWith("determine ")
                    || lowerKey.startsWith("return ") || lowerKey.startsWith("proc ")
                    || lowerKey.startsWith("choose ") || lowerKey.startsWith("repeat ")
                    || lowerKey.startsWith("foreach ") || lowerKey.startsWith("definemap ")
                    || lowerKey.startsWith("as:")) {
                return true;
            }
            String first = firstWord(lowerKey);
            return DIRECT_BUILTINS.contains(first) || EXTRA_COMMANDS.contains(first);
        }

        private Ast.Stmt compileCommand(String raw) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) return null;
            if (line.startsWith("- ")) line = line.substring(2).trim();
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.equals("stop") || lower.equals("return")) {
                return new Ast.Return(null);
            }
            if (lower.startsWith("return ")) {
                return new Ast.Return(compileDynamicExpr(line.substring(7).trim()));
            }
            if (lower.equals("determine")) {
                return new Ast.Return(null);
            }
            if (lower.startsWith("determine ")) {
                return new Ast.Return(compileDynamicExpr(line.substring(10).trim()));
            }
            if (lower.equals("break")) {
                return new Ast.Break();
            }
            if (lower.equals("continue")) {
                return new Ast.Continue();
            }
            if (lower.equals("wait")) {
                return new Ast.Wait(new Ast.Literal(1.0));
            }
            if (lower.startsWith("wait(") || lower.startsWith("wait (")) {
                int open = line.indexOf('(');
                int close = line.lastIndexOf(')');
                if (open < 0 || close <= open) {
                    warn("Invalid wait command '" + line + "'");
                    return null;
                }
                return new Ast.Wait(durationTicks(line.substring(open + 1, close).trim()));
            }
            if (lower.startsWith("wait ")) {
                return new Ast.Wait(durationTicks(line.substring(5).trim()));
            }
            if (lower.startsWith("waituntil ")) {
                return compileWaitUntil(line.substring(10).trim());
            }
            if (lower.startsWith("narrate ") || lower.equals("narrate")
                    || lower.startsWith("chat ") || lower.equals("chat")) {
                String rest = line.length() > firstWord(lower).length()
                        ? line.substring(firstWord(lower).length()).trim() : "";
                return compileNarrate(rest);
            }
            if (lower.startsWith("define ")) {
                return compileDefine(line.substring(7).trim());
            }
            if (lower.startsWith("assign ")) {
                return compileDefine(line.substring(7).trim());
            }
            if (lower.startsWith("teleport ") || lower.equals("teleport")) {
                return compileTeleport(line.length() > 8 ? line.substring(9).trim() : "");
            }
            if (lower.startsWith("inventory ") || lower.equals("inventory")) {
                return compileInventory(line.length() > 9 ? line.substring(10).trim() : "");
            }
            if (lower.startsWith("flag ")) {
                return compileFlag(line);
            }
            if (lower.startsWith("flag")) {
                // handled above; guard keeps generic unsupported path below
            }
            if (lower.startsWith("definemap ") || lower.equals("definemap")) {
                String rest = line.length() > "definemap".length() ? line.substring("definemap".length()).trim() : "";
                return compileDefineMapLine(rest);
            }
            if (lower.startsWith("foreach ") || lower.startsWith("if ") || lower.startsWith("while ")
                    || lower.startsWith("choose ") || lower.startsWith("repeat ")) {
                warn("Block command must be a YAML mapping entry: '" + line + "'");
                return null;
            }
            if (lower.equals("choose") || lower.equals("repeat") || lower.equals("definemap")) {
                warn("Block command must be a YAML mapping entry: '" + line + "'");
                return null;
            }
            if (lower.startsWith("switch ") || lower.equals("switch")) {
                return compileSwitch(line.substring(6).trim());
            }
            if (lower.startsWith("proc ")) {
                return compileProc(line.substring(5).trim());
            }
            if (lower.startsWith("adjust ")) {
                return compileAdjust(line.substring(7).trim());
            }
            if (lower.startsWith("playsound ") || lower.equals("playsound")) {
                return compilePlaySound(line.length() > 9 ? line.substring(10).trim() : "", true);
            }
            if (lower.startsWith("play sound ") || lower.equals("play sound")) {
                String rest = line.length() > 11 ? line.substring(11).trim() : "";
                return compilePlaySound(rest, false);
            }
            if (lower.startsWith("playeffect ") || lower.equals("playeffect")) {
                return compilePlayEffect(line.length() > 10 ? line.substring(11).trim() : "", true);
            }
            if (lower.startsWith("play effect ") || lower.startsWith("play particle ")) {
                String rest = line.substring(lower.indexOf(' ', 5) + 1).trim();
                return compilePlayEffect(rest, false);
            }
            if (lower.startsWith("play ")) {
                // Unknown play sub-command: drop safely with a warning.
                warn("Unsupported command skipped: '" + line + "'");
                return null;
            }
            if (lower.startsWith("run ")) {
                return compileRun(line.substring(4).trim());
            }
            if (lower.startsWith("give ") || lower.equals("give")) {
                return compileGive(line.length() > 4 ? line.substring(5).trim() : "");
            }
            if (lower.startsWith("take ") || lower.equals("take")) {
                return compileTake(line.length() > 4 ? line.substring(5).trim() : "");
            }
            if (lower.startsWith("drop ") || lower.equals("drop")) {
                return compileDrop(line.length() > 4 ? line.substring(5).trim() : "");
            }
            if (lower.startsWith("equip ") || lower.equals("equip")) {
                return compileEquip(line.length() > 5 ? line.substring(6).trim() : "");
            }
            if (lower.startsWith("unequip ") || lower.equals("unequip")) {
                return compileUnequip(line.length() > 7 ? line.substring(8).trim() : "");
            }
            if (lower.startsWith("health ") || lower.equals("health")) {
                return compileHealth(line.length() > 6 ? line.substring(7).trim() : "");
            }
            if (lower.startsWith("heal ") || lower.equals("heal")) {
                return compileHeal(line.length() > 4 ? line.substring(5).trim() : "");
            }
            if (lower.startsWith("feed ") || lower.equals("feed")) {
                return compileFeed(line.length() > 4 ? line.substring(5).trim() : "");
            }
            if (lower.startsWith("oxygen ") || lower.equals("oxygen")) {
                return compileOxygen(line.length() > 6 ? line.substring(7).trim() : "");
            }
            if (lower.startsWith("experience ") || lower.equals("experience")) {
                return compileExperience(line.length() > 10 ? line.substring(11).trim() : "");
            }
            if (lower.startsWith("fly ") || lower.equals("fly")) {
                return compileFly(line.length() > 3 ? line.substring(4).trim() : "");
            }
            if (lower.startsWith("burn ") || lower.equals("burn")) {
                return compileBurn(line.length() > 4 ? line.substring(5).trim() : "");
            }
            if (lower.startsWith("glow ") || lower.equals("glow")) {
                return compileGlow(line.length() > 4 ? line.substring(5).trim() : "", true);
            }
            if (lower.startsWith("invisible ") || lower.equals("invisible")) {
                return compileGlow(line.length() > 9 ? line.substring(10).trim() : "", false);
            }
            if (lower.startsWith("time ") || lower.equals("time")) {
                return compileTime(line.length() > 4 ? line.substring(5).trim() : "");
            }
            if (lower.startsWith("weather ") || lower.equals("weather")) {
                return compileWeather(line.length() > 7 ? line.substring(8).trim() : "");
            }
            if (lower.startsWith("gamerule ") || lower.equals("gamerule")) {
                return compileGameRule(line.length() > 8 ? line.substring(9).trim() : "");
            }
            String first = firstWord(lower);
            if (first.equals("debug") || first.equals("log")) {
                String rest = line.length() > first.length() ? line.substring(first.length()).trim() : "\"\"";
                return new Ast.ExprStmt(new Ast.Call("log", List.of(compileText(rest))));
            }
            if (first.equals("actionbar") || first.equals("broadcast")) {
                String rest = line.length() > first.length() ? line.substring(first.length()).trim() : "\"\"";
                return new Ast.ExprStmt(new Ast.Call(first, List.of(compileText(rest))));
            }
            if (DIRECT_BUILTINS.contains(first)) {
                String rest = line.length() > first.length() ? line.substring(first.length()).trim() : "";
                return callBuiltin(first, rest);
            }
            if (first.equals("inject") || first.equals("yield") || first.equals("queue")
                    || first.equals("note")) {
                return null;
            }
            warn("Unsupported command skipped: '" + line + "'");
            return null;
        }

        private Ast.Stmt compileDefine(String rest) {
            String trimmed = rest.trim();
            String lower = trimmed.toLowerCase(Locale.ROOT);
            if (lower.startsWith("remove ")) {
                String variable = trimmed.substring(7).trim();
                if (!NAME.matcher(variable).matches()) {
                    warn("Invalid define remove variable '" + variable + "'");
                    return null;
                }
                return new Ast.ExprStmt(new Ast.Call("var_remove", List.of(new Ast.Literal(variable))));
            }
            Matcher matcher = DEFINE.matcher("define " + trimmed);
            if (!matcher.matches()) {
                // Support `define name:remove`
                int colon = trimmed.indexOf(':');
                if (colon > 0) {
                    String variable = trimmed.substring(0, colon).trim();
                    String action = trimmed.substring(colon + 1).trim();
                    if (NAME.matcher(variable).matches() && action.equalsIgnoreCase("remove")) {
                        return new Ast.ExprStmt(new Ast.Call("var_remove", List.of(new Ast.Literal(variable))));
                    }
                }
                warn("Invalid define command 'define " + trimmed + "'");
                return null;
            }
            String variable = matcher.group(1);
            String valueText = matcher.group(2).trim();
            if (valueText.toLowerCase(Locale.ROOT).equals("remove")
                    || valueText.toLowerCase(Locale.ROOT).startsWith("remove:")) {
                return new Ast.ExprStmt(new Ast.Call("var_remove", List.of(new Ast.Literal(variable))));
            }
            if (valueText.toLowerCase(Locale.ROOT).startsWith("set:")) {
                valueText = valueText.substring(4).trim();
            }
            definitions.add(variable);
            return new Ast.Assign(variable, compileDynamicExpr(valueText));
        }

        private Ast.Stmt compileDefineMapLine(String rest) {
            List<String> tokens = splitTokens(rest);
            if (tokens.isEmpty()) {
                warn("definemap command requires a name");
                return null;
            }
            String variable = stripQuotes(tokens.get(0)).trim();
            if (!NAME.matcher(variable).matches()) {
                warn("Invalid definemap variable name '" + variable + "'");
                return null;
            }
            List<Ast.Expr> args = new ArrayList<>();
            for (int i = 1; i < tokens.size(); i++) {
                String token = tokens.get(i);
                int split = findTopLevelColon(token);
                if (split <= 0) {
                    int equals = token.indexOf('=');
                    if (equals > 0) split = equals;
                }
                if (split <= 0) {
                    warn("Invalid definemap entry '" + token + "'");
                    continue;
                }
                String key = stripQuotes(token.substring(0, split).trim());
                String valueRaw = token.substring(split + 1).trim();
                args.add(new Ast.Literal(key));
                args.add(compileDynamicExpr(valueRaw));
            }
            definitions.add(variable);
            return new Ast.Assign(variable, new Ast.Call("map_of", args));
        }

        private Ast.Stmt compileWaitUntil(String rest) {
            List<String> tokens = splitTokens(rest);
            Ast.Expr rate = new Ast.Literal(1.0);
            Ast.Expr max = null;
            List<String> conditionParts = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("rate:")) {
                    rate = durationTicks(token.substring(5).trim());
                } else if (lower.startsWith("max:")) {
                    max = durationTicks(token.substring(4).trim());
                } else {
                    conditionParts.add(token);
                }
            }
            if (conditionParts.isEmpty()) {
                warn("waituntil requires a condition");
                return null;
            }
            Ast.Expr condition = compileCondition(joinTokens(conditionParts));
            if (max == null) {
                return new Ast.While(new Ast.Unary("not", condition),
                        new Ast.Block(List.of(new Ast.Wait(rate))));
            }
            String counter = freshVariable("__waituntil_");
            definitions.add(counter);
            List<Ast.Stmt> body = List.of(
                    new Ast.Wait(rate),
                    new Ast.Assign(counter, new Ast.Binary("-", new Ast.Variable(counter), rate))
            );
            Ast.Expr loopCondition = new Ast.Binary("and",
                    new Ast.Unary("not", condition),
                    new Ast.Binary(">", new Ast.Variable(counter), new Ast.Literal(0.0)));
            return new Ast.Group(new Ast.Block(List.of(
                    new Ast.Assign(counter, max),
                    new Ast.While(loopCondition, new Ast.Block(body))
            )));
        }

        private Ast.Stmt compileRun(String rest) {
            List<String> tokens = splitTokens(rest);
            if (tokens.isEmpty()) {
                warn("Invalid run command: missing script name");
                return null;
            }
            String target = stripQuotes(tokens.get(0));
            Map<String, Ast.Expr> runDefinitions = new LinkedHashMap<>();
            List<Ast.Expr> args = new ArrayList<>();
            String determine = null;
            Ast.Expr asPlayer = null;
            for (int i = 1; i < tokens.size(); i++) {
                String token = tokens.get(i);
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("determine:")) {
                    String variable = token.substring("determine:".length()).trim();
                    if (NAME.matcher(variable).matches()) {
                        determine = variable;
                        this.definitions.add(variable);
                    } else {
                        warn("Invalid determine variable '" + variable + "'");
                    }
                } else if (lower.startsWith("as:")) {
                    String raw = token.substring(3).trim();
                    if (!raw.isEmpty()) {
                        asPlayer = compileTargetExpression(raw);
                    }
                } else if (lower.startsWith("path:")) {
                    // Path targeting is not applicable to DarkSnow task scripts.
                } else if (lower.startsWith("def:")) {
                    String def = token.substring(4);
                    int split = def.indexOf('=');
                    if (split < 0) {
                        split = def.indexOf(':');
                    }
                    if (split <= 0 || split == def.length() - 1) {
                        warn("Invalid def switch '" + token + "'");
                        continue;
                    }
                    String defName = def.substring(0, split).trim();
                    if (!NAME.matcher(defName).matches()) {
                        warn("Invalid def name '" + defName + "'");
                        continue;
                    }
                    runDefinitions.put(defName, compileDynamicExpr(def.substring(split + 1)));
                } else {
                    args.add(compileValue(token));
                }
            }
            return new Ast.RunScript(target, runDefinitions, args, determine, asPlayer);
        }

        private Ast.Stmt compileNarrate(String rest) {
            List<String> tokens = splitTokens(rest);
            if (tokens.isEmpty()) {
                return new Ast.Say(new Ast.Literal(""));
            }
            Ast.Expr targets = null;
            List<String> messageTokens = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("targets:") || lower.startsWith("target:")) {
                    String raw = token.substring(token.indexOf(':') + 1).trim();
                    int comma = raw.indexOf(',');
                    if (comma >= 0) raw = raw.substring(0, comma).trim();
                    if (!raw.isEmpty()) targets = compileTargetExpression(raw);
                } else if (lower.startsWith("type:") || lower.startsWith("format:")
                        || lower.startsWith("from:") || lower.equals("per_player")) {
                    // Formatting/target switches are accepted; DarkSnow renders chat text only.
                } else {
                    messageTokens.add(token);
                }
            }
            if (messageTokens.isEmpty()) {
                return new Ast.Say(new Ast.Literal(""));
            }
            String first = messageTokens.get(0);
            if (messageTokens.size() > 1 && !isQuoted(first) && isTargetToken(first)) {
                Ast.Expr target = compileTargetExpression(first);
                Ast.Expr message = compileTextInner(joinMessageTokens(messageTokens.subList(1, messageTokens.size())));
                return new Ast.ExprStmt(new Ast.Call("tell", List.of(target, message)));
            }
            Ast.Expr message = compileTextInner(joinMessageTokens(messageTokens));
            if (targets != null) {
                return new Ast.ExprStmt(new Ast.Call("tell", List.of(targets, message)));
            }
            return new Ast.Say(message);
        }

        private static String joinMessageTokens(List<String> tokens) {
            StringBuilder out = new StringBuilder();
            for (String token : tokens) {
                if (out.length() > 0) out.append(' ');
                out.append(isQuoted(token) ? stripQuotes(token) : token);
            }
            return out.toString();
        }

        private Ast.Stmt compileFlag(String line) {
            List<String> tokens = splitTokens(line.substring(5).trim());
            if (tokens.size() < 2) {
                warn("Invalid flag command '" + line + "'");
                return null;
            }
            String targetToken = tokens.get(0);
            String targetLower = targetToken.toLowerCase(Locale.ROOT);
            boolean entity = targetLower.contains("target") || targetLower.contains("entity");
            boolean server = targetLower.equals("server") || targetLower.startsWith("server.")
                    || targetLower.equals("global");
            String key = null;
            String valueRaw = null;
            boolean signedValue = false;
            Ast.Expr expirySeconds = null;
            for (int i = 1; i < tokens.size(); i++) {
                String token = tokens.get(i);
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("expire:") || lower.startsWith("expiry:")) {
                    String raw = token.substring(token.indexOf(':') + 1).trim();
                    expirySeconds = durationSeconds(raw);
                } else if (key == null) {
                    int colon = findTopLevelColon(token);
                    if (colon >= 0) {
                        key = stripQuotes(token.substring(0, colon).trim());
                        valueRaw = token.substring(colon + 1).trim();
                        signedValue = valueRaw.startsWith("+") || valueRaw.startsWith("-");
                    } else {
                        key = stripQuotes(token.trim());
                    }
                }
            }
            if (key == null || key.isEmpty()) {
                warn("Invalid flag command '" + line + "'");
                return null;
            }
            if (valueRaw != null && !valueRaw.isBlank()) {
                String rawValue = valueRaw.trim();
                if (rawValue.equalsIgnoreCase("remove")) {
                    if (server) {
                        return new Ast.ExprStmt(new Ast.Call("global_state_remove",
                                List.of(new Ast.Literal(key))));
                    }
                    if (entity) {
                        return new Ast.ExprStmt(new Ast.Call("entity_state_remove",
                                List.of(new Ast.Variable("target"), new Ast.Literal(key))));
                    }
                    return new Ast.ExprStmt(new Ast.Call("state_remove",
                            List.of(new Ast.Literal(key))));
                }
                if (rawValue.equals("++") || rawValue.equals("--")) {
                    double delta = rawValue.equals("++") ? 1.0 : -1.0;
                    if (server) {
                        List<Ast.Expr> addArgs = new ArrayList<>();
                        addArgs.add(new Ast.Literal(key));
                        addArgs.add(new Ast.Literal(delta));
                        if (expirySeconds != null) addArgs.add(expirySeconds);
                        return new Ast.ExprStmt(new Ast.Call("global_state_add", addArgs));
                    }
                    if (entity) {
                        List<Ast.Expr> addArgs = new ArrayList<>();
                        addArgs.add(new Ast.Variable("target"));
                        addArgs.add(new Ast.Literal(key));
                        addArgs.add(new Ast.Literal(delta));
                        if (expirySeconds != null) addArgs.add(expirySeconds);
                        return new Ast.ExprStmt(new Ast.Call("entity_state_add", addArgs));
                    }
                    List<Ast.Expr> addArgs = new ArrayList<>();
                    addArgs.add(new Ast.Literal(key));
                    addArgs.add(new Ast.Literal(delta));
                    if (expirySeconds != null) addArgs.add(expirySeconds);
                    return new Ast.ExprStmt(new Ast.Call("state_add", addArgs));
                }
                if (signedValue && rawValue.length() > 1 && isNumericToken(rawValue.substring(1))) {
                    double delta = rawValue.charAt(0) == '-' ? -Double.parseDouble(rawValue.substring(1))
                            : Double.parseDouble(rawValue.substring(1));
                    if (server) {
                        List<Ast.Expr> addArgs = new ArrayList<>();
                        addArgs.add(new Ast.Literal(key));
                        addArgs.add(new Ast.Literal(delta));
                        if (expirySeconds != null) addArgs.add(expirySeconds);
                        return new Ast.ExprStmt(new Ast.Call("global_state_add", addArgs));
                    }
                    if (entity) {
                        List<Ast.Expr> addArgs = new ArrayList<>();
                        addArgs.add(new Ast.Variable("target"));
                        addArgs.add(new Ast.Literal(key));
                        addArgs.add(new Ast.Literal(delta));
                        if (expirySeconds != null) addArgs.add(expirySeconds);
                        return new Ast.ExprStmt(new Ast.Call("entity_state_add", addArgs));
                    }
                    List<Ast.Expr> addArgs = new ArrayList<>();
                    addArgs.add(new Ast.Literal(key));
                    addArgs.add(new Ast.Literal(delta));
                    if (expirySeconds != null) addArgs.add(expirySeconds);
                    return new Ast.ExprStmt(new Ast.Call("state_add", addArgs));
                }
                Ast.Expr valueExpr = compileDynamicExpr(rawValue);
                if (server) {
                    List<Ast.Expr> setArgs = new ArrayList<>();
                    setArgs.add(new Ast.Literal(key));
                    setArgs.add(valueExpr);
                    if (expirySeconds != null) setArgs.add(expirySeconds);
                    return new Ast.ExprStmt(new Ast.Call("global_state_set", setArgs));
                }
                if (entity) {
                    List<Ast.Expr> setArgs = new ArrayList<>();
                    setArgs.add(new Ast.Variable("target"));
                    setArgs.add(new Ast.Literal(key));
                    setArgs.add(valueExpr);
                    if (expirySeconds != null) setArgs.add(expirySeconds);
                    return new Ast.ExprStmt(new Ast.Call("entity_state_set", setArgs));
                }
                List<Ast.Expr> setArgs = new ArrayList<>();
                setArgs.add(new Ast.Literal(key));
                setArgs.add(valueExpr);
                if (expirySeconds != null) setArgs.add(expirySeconds);
                return new Ast.ExprStmt(new Ast.Call("state_set", setArgs));
            }
            if (!NAME.matcher(key).matches()) {
                warn("Cannot read flag '" + key + "' into a variable: invalid variable name");
                return null;
            }
            definitions.add(key);
            if (entity) {
                return new Ast.Assign(key, new Ast.Call("entity_state_get",
                        List.of(new Ast.Variable("target"), new Ast.Literal(key), new Ast.Literal(0.0))));
            }
            if (server) {
                return new Ast.Assign(key, new Ast.Call("global_state_get",
                        List.of(new Ast.Literal(key), new Ast.Literal(0.0))));
            }
            return new Ast.Assign(key, new Ast.Call("state_get",
                    List.of(new Ast.Literal(key), new Ast.Literal(0.0))));
        }

        private Ast.Stmt compileSwitch(String rest) {
            List<String> tokens = splitTokens(rest);
            Ast.Expr location = new Ast.Member(new Ast.Variable("event"), "location");
            Ast.Expr state = new Ast.Literal("toggle");
            boolean locationSet = false;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("state:") || lower.startsWith("s:")) {
                    state = compileValue(token.substring(token.indexOf(':') + 1));
                } else if (lower.startsWith("at:") || lower.startsWith("location:")) {
                    location = compileDynamicExpr(token.substring(token.indexOf(':') + 1));
                    locationSet = true;
                } else if (!locationSet) {
                    location = compileDynamicExpr(token);
                    locationSet = true;
                }
            }
            return new Ast.ExprStmt(new Ast.Call("toggle_block", List.of(location, state)));
        }

        private Ast.Stmt compileProc(String rest) {
            List<String> tokens = splitTokens(rest);
            if (tokens.isEmpty()) {
                warn("proc requires a procedure name");
                return null;
            }
            String procName = stripQuotes(tokens.get(0)).trim().toLowerCase(Locale.ROOT);
            List<Ast.Expr> args = new ArrayList<>();
            String determine = null;
            for (int i = 1; i < tokens.size(); i++) {
                String token = tokens.get(i);
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("determine:")) {
                    String variable = token.substring("determine:".length()).trim();
                    if (NAME.matcher(variable).matches()) {
                        determine = variable;
                        definitions.add(variable);
                    } else {
                        warn("Invalid determine variable '" + variable + "'");
                    }
                } else {
                    args.add(compileValue(token));
                }
            }
            return new Ast.CallStmt(procName, args, determine);
        }

        private Ast.Stmt compileAdjust(String rest) {
            List<String> tokens = splitTokens(rest);
            if (tokens.isEmpty()) {
                warn("adjust requires a target");
                return null;
            }
            Ast.Expr target = null;
            List<Ast.Stmt> statements = new ArrayList<>();
            for (String token : tokens) {
                int colon = findTopLevelColon(token);
                String key = colon > 0 ? token.substring(0, colon).trim().toLowerCase(Locale.ROOT) : "";
                boolean mechanism = colon > 0 && (MECHANISM_KEYS.contains(key) || !key.isEmpty() && !token.startsWith("def:"));
                if (mechanism && target != null) {
                    String valueRaw = token.substring(colon + 1).trim();
                    Ast.Expr value = valueRaw.isEmpty() ? new Ast.Literal(null) : compileDynamicExpr(valueRaw);
                    statements.add(new Ast.ExprStmt(new Ast.Call("adjust_entity",
                            List.of(target, new Ast.Literal(key), value))));
                } else if (mechanism && target == null) {
                    // No explicit target: default to the context player.
                    target = new Ast.Variable("player");
                    String valueRaw = token.substring(colon + 1).trim();
                    Ast.Expr value = valueRaw.isEmpty() ? new Ast.Literal(null) : compileDynamicExpr(valueRaw);
                    statements.add(new Ast.ExprStmt(new Ast.Call("adjust_entity",
                            List.of(target, new Ast.Literal(key), value))));
                } else if (target == null) {
                    String lower = token.toLowerCase(Locale.ROOT);
                    if (lower.startsWith("def:")) {
                        String var = stripQuotes(token.substring(4).trim());
                        if (NAME.matcher(var).matches()) {
                            target = new Ast.Variable(var);
                            definitions.add(var);
                        } else {
                            warn("Invalid adjust def target '" + token + "'");
                        }
                    } else {
                        target = compileDynamicExpr(token);
                    }
                }
            }
            if (statements.isEmpty()) {
                warn("adjust requires at least one mechanism:value pair");
                return null;
            }
            if (statements.size() == 1) return statements.get(0);
            return new Ast.Group(new Ast.Block(statements));
        }

        private Ast.Stmt compilePlaySound(String rest, boolean denizenCommand) {
            List<String> tokens = splitTokens(rest);
            String soundRaw = null;
            String volumeRaw = null;
            String pitchRaw = null;
            String targetRaw = null;
            String locationRaw = null;
            List<String> positionals = new ArrayList<>();
            boolean named = false;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("sound:") || lower.startsWith("name:")) {
                    soundRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.startsWith("volume:") || lower.startsWith("vol:")) {
                    volumeRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.startsWith("pitch:")) {
                    pitchRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.startsWith("targets:") || lower.startsWith("target:")
                        || lower.startsWith("player:")) {
                    targetRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.startsWith("at:") || lower.startsWith("location:")) {
                    locationRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.equals("custom") || lower.startsWith("sound_category:")
                        || lower.startsWith("category:")) {
                    named = true;
                } else {
                    positionals.add(token);
                }
            }
            if (!denizenCommand && !named) {
                return callBuiltin("sound", rest);
            }
            if (soundRaw == null && !positionals.isEmpty()) {
                soundRaw = positionals.remove(0);
            }
            if (soundRaw == null) {
                warn("playsound requires a sound");
                return null;
            }
            Ast.Expr sound = compileValue(soundRaw);
            Ast.Expr volume = volumeRaw == null ? new Ast.Literal(1.0) : compileValue(volumeRaw);
            Ast.Expr pitch = pitchRaw == null ? new Ast.Literal(1.0) : compileValue(pitchRaw);
            for (String token : new ArrayList<>(positionals)) {
                if (isTargetToken(token)) {
                    if (targetRaw == null) targetRaw = token;
                    positionals.remove(token);
                }
            }
            if (locationRaw == null && !positionals.isEmpty()) {
                locationRaw = positionals.remove(0);
            }
            if (targetRaw != null) {
                Ast.Expr target = compileTargetExpression(targetRaw);
                return new Ast.ExprStmt(new Ast.Call("play_sound_to",
                        List.of(target, sound, volume, pitch)));
            }
            Ast.Expr location = locationRaw == null
                    ? new Ast.Member(new Ast.Variable("player"), "location")
                    : compileDynamicExpr(locationRaw);
            return new Ast.ExprStmt(new Ast.Call("sound",
                    List.of(sound, location, volume, pitch)));
        }

        private Ast.Stmt compilePlayEffect(String rest, boolean namedCommand) {
            List<String> tokens = splitTokens(rest);
            String effectRaw = null;
            String locationRaw = null;
            String quantityRaw = null;
            String spreadRaw = null;
            String speedRaw = null;
            List<String> positionals = new ArrayList<>();
            boolean named = false;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("effect:") || lower.startsWith("type:")
                        || lower.startsWith("particle:")) {
                    effectRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.startsWith("at:") || lower.startsWith("location:")
                        || lower.startsWith("loc:")) {
                    locationRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.startsWith("quantity:") || lower.startsWith("qty:")
                        || lower.startsWith("count:") || lower.startsWith("q:")
                        || lower.startsWith("n:")) {
                    quantityRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.startsWith("data:") || lower.startsWith("speed:")) {
                    speedRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.startsWith("offset:") || lower.startsWith("spread:")) {
                    spreadRaw = token.substring(token.indexOf(':') + 1).trim();
                    named = true;
                } else if (lower.startsWith("special_data:") || lower.startsWith("visibility:")
                        || lower.startsWith("radius:") || lower.startsWith("targets:")
                        || lower.startsWith("target:") || lower.startsWith("velocity:")) {
                    named = true;
                } else {
                    positionals.add(token);
                }
            }
            if (!namedCommand && !named) {
                return callBuiltin("particle", rest);
            }
            if (effectRaw == null && !positionals.isEmpty()) {
                effectRaw = positionals.remove(0);
            }
            if (locationRaw == null && !positionals.isEmpty()) {
                locationRaw = positionals.remove(0);
            }
            if (effectRaw == null) {
                warn("playeffect requires an effect");
                return null;
            }
            Ast.Expr effect = compileValue(effectRaw);
            Ast.Expr location = locationRaw == null
                    ? new Ast.Member(new Ast.Variable("player"), "location")
                    : compileDynamicExpr(locationRaw);
            Ast.Expr quantity = quantityRaw == null ? new Ast.Literal(1.0) : compileValue(quantityRaw);
            Ast.Expr spread = spreadRaw == null ? new Ast.Literal(0.0) : offsetSpread(spreadRaw);
            Ast.Expr speed = speedRaw == null ? new Ast.Literal(0.0) : compileValue(speedRaw);
            return new Ast.ExprStmt(new Ast.Call("particle",
                    List.of(effect, location, quantity, spread, speed)));
        }

        private Ast.Expr offsetSpread(String raw) {
            String[] parts = raw.split(",");
            if (parts.length > 1) {
                double max = 0.0;
                boolean numeric = true;
                for (String part : parts) {
                    try {
                        max = Math.max(max, Math.abs(Double.parseDouble(part.trim())));
                    } catch (NumberFormatException exception) {
                        numeric = false;
                        break;
                    }
                }
                if (numeric) return new Ast.Literal(max);
            }
            return compileValue(raw);
        }

        private Ast.Stmt compileTeleport(String rest) {
            List<String> tokens = splitTokens(rest);
            if (tokens.isEmpty()) {
                warn("teleport requires a location");
                return null;
            }
            String targetRaw = null;
            List<String> positional = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("as:")) {
                    targetRaw = token.substring(3).trim();
                } else {
                    positional.add(token);
                }
            }
            if (positional.isEmpty()) {
                warn("teleport requires a location");
                return null;
            }
            if (positional.size() == 1 && targetRaw == null) {
                return new Ast.ExprStmt(new Ast.Call("teleport_self",
                        List.of(compileDynamicExpr(positional.get(0)))));
            }
            String targetToken = targetRaw != null ? targetRaw : positional.remove(0);
            if (positional.isEmpty()) {
                warn("teleport requires a location");
                return null;
            }
            Ast.Expr target = compileTargetExpression(targetToken);
            Ast.Expr location = compileDynamicExpr(joinTokens(positional));
            return new Ast.ExprStmt(new Ast.Call("teleport", List.of(target, location)));
        }

        private Ast.Stmt compileInventory(String rest) {
            List<String> tokens = splitTokens(rest);
            if (tokens.isEmpty()) {
                warn("inventory requires an action (clear, add, remove)");
                return null;
            }
            String action = tokens.get(0).toLowerCase(Locale.ROOT);
            if (action.equals("clear")) {
                String targetRaw = null;
                for (int i = 1; i < tokens.size(); i++) {
                    String token = tokens.get(i);
                    String lower = token.toLowerCase(Locale.ROOT);
                    if (lower.startsWith("targets:") || lower.startsWith("target:")
                            || lower.startsWith("player:") || lower.startsWith("to:")) {
                        targetRaw = token.substring(token.indexOf(':') + 1).trim();
                    } else {
                        targetRaw = token;
                    }
                }
                Ast.Expr target = targetRaw == null
                        ? new Ast.Variable("player")
                        : compileTargetExpression(targetRaw);
                return new Ast.ExprStmt(new Ast.Call("inventory_clear", List.of(target)));
            }
            if (!action.equals("add") && !action.equals("give")
                    && !action.equals("remove") && !action.equals("take")) {
                warn("Unsupported inventory action '" + tokens.get(0) + "'");
                return null;
            }
            boolean give = action.equals("add") || action.equals("give");
            String itemRaw = null;
            String quantityRaw = null;
            String targetRaw = null;
            for (int i = 1; i < tokens.size(); i++) {
                String token = tokens.get(i);
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("quantity:") || lower.startsWith("qty:") || lower.startsWith("q:")) {
                    quantityRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("to:") || lower.startsWith("from:")
                        || lower.startsWith("targets:") || lower.startsWith("target:")
                        || lower.startsWith("player:")) {
                    targetRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("item:")) {
                    itemRaw = token.substring(5).trim();
                } else if (itemRaw == null) {
                    itemRaw = token;
                }
            }
            if (itemRaw == null) {
                warn("inventory " + action + " requires an item");
                return null;
            }
            Ast.Expr target = targetRaw == null
                    ? new Ast.Variable("player")
                    : compileTargetExpression(targetRaw);
            Ast.Expr item = compileValue(itemRaw);
            List<Ast.Expr> args = new ArrayList<>();
            args.add(target);
            args.add(item);
            if (quantityRaw != null) args.add(compileDynamicExpr(quantityRaw));
            return new Ast.ExprStmt(new Ast.Call(give ? "give_item" : "take_item", args));
        }

        private Ast.Stmt compileGive(String rest) {
            List<String> tokens = splitTokens(rest);
            String itemRaw = null;
            String quantityRaw = null;
            String targetRaw = null;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("quantity:") || lower.startsWith("qty:") || lower.startsWith("q:")) {
                    quantityRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("to:") || lower.startsWith("player:")
                        || lower.startsWith("targets:")) {
                    targetRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("slot:") || lower.startsWith("allowed_slots:")
                        || lower.equals("unlimit_stack_size") || lower.equals("ignore_leftovers")) {
                    // accepted and ignored
                } else if (itemRaw == null) {
                    itemRaw = token;
                }
            }
            if (itemRaw == null) {
                warn("give requires an item");
                return null;
            }
            Ast.Expr target = targetRaw == null
                    ? new Ast.Variable("player")
                    : compileTargetExpression(targetRaw);
            Ast.Expr item = compileValue(itemRaw);
            List<Ast.Expr> args = new ArrayList<>();
            args.add(target);
            args.add(item);
            if (quantityRaw != null) args.add(compileDynamicExpr(quantityRaw));
            return new Ast.ExprStmt(new Ast.Call("give_item", args));
        }

        private Ast.Stmt compileTake(String rest) {
            List<String> tokens = splitTokens(rest);
            String itemRaw = null;
            String quantityRaw = null;
            String targetRaw = null;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("quantity:") || lower.startsWith("qty:") || lower.startsWith("q:")) {
                    quantityRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("from:") || lower.startsWith("player:")
                        || lower.startsWith("f:")) {
                    targetRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("slot:") || lower.startsWith("bydisplay:")
                        || lower.startsWith("bycover:") || lower.startsWith("flagged:")
                        || lower.startsWith("item:") || lower.startsWith("material:")) {
                    if (itemRaw == null) itemRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (itemRaw == null) {
                    itemRaw = token;
                }
            }
            if (itemRaw == null) {
                warn("take requires an item");
                return null;
            }
            Ast.Expr target = targetRaw == null
                    ? new Ast.Variable("player")
                    : compileTargetExpression(targetRaw);
            Ast.Expr item = compileValue(itemRaw);
            List<Ast.Expr> args = new ArrayList<>();
            args.add(target);
            args.add(item);
            if (quantityRaw != null) args.add(compileDynamicExpr(quantityRaw));
            return new Ast.ExprStmt(new Ast.Call("take_item", args));
        }

        private Ast.Stmt compileDrop(String rest) {
            List<String> tokens = splitTokens(rest);
            String itemRaw = null;
            String quantityRaw = null;
            List<String> positionals = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("quantity:") || lower.startsWith("qty:")
                        || lower.startsWith("amount:") || lower.startsWith("q:") || lower.startsWith("a:")) {
                    quantityRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("speed:") || lower.startsWith("delay:")
                        || lower.startsWith("d:")) {
                    // accepted and ignored
                } else {
                    positionals.add(token);
                }
            }
            if (!positionals.isEmpty()) itemRaw = positionals.remove(0);
            if (itemRaw == null) {
                warn("drop requires an item");
                return null;
            }
            Ast.Expr item = compileValue(itemRaw);
            List<Ast.Expr> args = new ArrayList<>();
            args.add(new Ast.Variable("player"));
            args.add(item);
            if (quantityRaw != null) args.add(compileDynamicExpr(quantityRaw));
            return new Ast.ExprStmt(new Ast.Call("drop_item", args));
        }

        private Ast.Stmt compileEquip(String rest) {
            List<String> tokens = splitTokens(rest);
            Ast.Expr target = new Ast.Variable("player");
            List<Ast.Stmt> statements = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                int colon = findTopLevelColon(token);
                if (colon > 0) {
                    String key = token.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                    if (EQUIP_SLOTS.contains(key) || key.equals("saddle") || key.equals("body")) {
                        String raw = token.substring(colon + 1).trim();
                        Ast.Expr item = compileDynamicExpr(raw);
                        String slot = normalizeSlot(key);
                        statements.add(new Ast.ExprStmt(new Ast.Call("equip_item",
                                List.of(target, item, new Ast.Literal(slot)))));
                    }
                } else if (lower.equals("player") || lower.equals("target") || lower.startsWith("<")) {
                    target = compileTargetExpression(token);
                    // Statements created before a late target token are rare; rewrite them is complex,
                    // Denizen syntax places entity before slots, so target tokens arrive first.
                }
            }
            if (statements.isEmpty()) {
                warn("equip requires at least one slot:<item> argument");
                return null;
            }
            if (statements.size() == 1) return statements.get(0);
            return new Ast.Group(new Ast.Block(statements));
        }

        private Ast.Stmt compileUnequip(String rest) {
            List<String> tokens = splitTokens(rest);
            Ast.Expr target = new Ast.Variable("player");
            List<String> slots = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("slot:")) {
                    String slot = token.substring(5).trim().toLowerCase(Locale.ROOT);
                    if (slot.equals("all")) slots.addAll(List.of("hand", "offhand", "head", "chest", "legs", "feet"));
                    else slots.add(normalizeSlot(slot));
                } else if (lower.equals("all")) {
                    slots.addAll(List.of("hand", "offhand", "head", "chest", "legs", "feet"));
                } else if (EQUIP_SLOTS.contains(lower)) {
                    slots.add(normalizeSlot(lower));
                } else if (lower.equals("player") || lower.equals("target") || lower.startsWith("<")) {
                    target = compileTargetExpression(token);
                }
            }
            if (slots.isEmpty()) slots.add("hand");
            List<Ast.Stmt> statements = new ArrayList<>();
            for (String slot : slots) {
                statements.add(new Ast.ExprStmt(new Ast.Call("unequip_item",
                        List.of(target, new Ast.Literal(slot)))));
            }
            if (statements.size() == 1) return statements.get(0);
            return new Ast.Group(new Ast.Block(statements));
        }

        private static String normalizeSlot(String slot) {
            return switch (slot) {
                case "main_hand", "mainhand" -> "hand";
                case "off_hand", "shield" -> "offhand";
                case "helmet" -> "head";
                case "chestplate" -> "chest";
                case "leggings", "leg" -> "legs";
                case "boots" -> "feet";
                default -> slot;
            };
        }

        private Ast.Stmt compileHealth(String rest) {
            List<String> tokens = splitTokens(rest);
            String targetRaw = null;
            String amountRaw = null;
            String stateRaw = null;
            boolean healFlag = false;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.equals("heal")) {
                    healFlag = true;
                } else if (lower.startsWith("state:")) {
                    stateRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("targets:") || lower.startsWith("target:")
                        || lower.startsWith("for:")) {
                    if (targetRaw == null) targetRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.equals("player")) {
                    if (targetRaw == null) targetRaw = "player";
                } else if (isNumericToken(token)) {
                    if (amountRaw == null) amountRaw = token;
                } else if (targetRaw == null && isTargetToken(token)) {
                    targetRaw = token;
                } else if (amountRaw == null) {
                    amountRaw = token;
                }
            }
            Ast.Expr target = targetRaw == null
                    ? new Ast.Variable("player")
                    : compileTargetExpression(targetRaw);
            if (stateRaw != null) {
                String state = stateRaw.toLowerCase(Locale.ROOT);
                if (state.equals("false") || state.equals("kill") || state.equals("dead")) {
                    return new Ast.ExprStmt(new Ast.Call("kill", List.of(target)));
                }
                if (state.equals("true") || state.equals("full") || state.equals("heal")) {
                    return new Ast.ExprStmt(new Ast.Call("heal", List.of(target, new Ast.Literal(-1.0))));
                }
            }
            if (healFlag) {
                Ast.Expr amount = amountRaw == null ? new Ast.Literal(-1.0) : compileDynamicExpr(amountRaw);
                return new Ast.ExprStmt(new Ast.Call("heal", List.of(target, amount)));
            }
            if (amountRaw != null) {
                return new Ast.ExprStmt(new Ast.Call("set_health",
                        List.of(target, compileDynamicExpr(amountRaw))));
            }
            return new Ast.ExprStmt(new Ast.Call("heal", List.of(target, new Ast.Literal(-1.0))));
        }

        private Ast.Stmt compileHeal(String rest) {
            List<String> tokens = splitTokens(rest);
            String targetRaw = null;
            String amountRaw = null;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("amount:")) {
                    amountRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (isNumericToken(token)) {
                    if (amountRaw == null) amountRaw = token;
                } else if (targetRaw == null) {
                    targetRaw = token;
                } else if (amountRaw == null) {
                    amountRaw = token;
                }
            }
            Ast.Expr target = targetRaw == null
                    ? new Ast.Variable("player")
                    : compileTargetExpression(targetRaw);
            Ast.Expr amount = amountRaw == null ? new Ast.Literal(-1.0) : compileDynamicExpr(amountRaw);
            return new Ast.ExprStmt(new Ast.Call("heal", List.of(target, amount)));
        }

        private Ast.Stmt compileFeed(String rest) {
            List<String> tokens = splitTokens(rest);
            String targetRaw = null;
            String amountRaw = null;
            String saturationRaw = null;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("amount:") || lower.startsWith("amt:") || lower.startsWith("quantity:")
                        || lower.startsWith("qty:") || lower.startsWith("a:") || lower.startsWith("q:")) {
                    amountRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("saturation:") || lower.startsWith("sat:")
                        || lower.startsWith("s:")) {
                    saturationRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (targetRaw == null) {
                    targetRaw = token;
                }
            }
            Ast.Expr target = targetRaw == null
                    ? new Ast.Variable("player")
                    : compileTargetExpression(targetRaw);
            Ast.Expr amount = amountRaw == null ? new Ast.Literal(20.0) : compileDynamicExpr(amountRaw);
            Ast.Expr saturation = saturationRaw == null
                    ? (amountRaw == null ? new Ast.Literal(20.0) : amount)
                    : compileDynamicExpr(saturationRaw);
            return new Ast.ExprStmt(new Ast.Call("feed", List.of(target, amount, saturation)));
        }

        private Ast.Stmt compileOxygen(String rest) {
            List<String> tokens = splitTokens(rest);
            String amountRaw = null;
            String type = "remaining";
            String mode = "set";
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("type:") || lower.startsWith("t:")) {
                    type = token.substring(token.indexOf(':') + 1).trim().toLowerCase(Locale.ROOT);
                    if (type.equals("max") || type.equals("maximum")) type = "maximum";
                    else type = "remaining";
                } else if (lower.startsWith("mode:") || lower.startsWith("m:")) {
                    mode = token.substring(token.indexOf(':') + 1).trim().toLowerCase(Locale.ROOT);
                    if (!mode.equals("add") && !mode.equals("remove")) mode = "set";
                } else if (amountRaw == null) {
                    amountRaw = token;
                }
            }
            if (amountRaw == null) {
                warn("oxygen requires an amount");
                return null;
            }
            return new Ast.ExprStmt(new Ast.Call("set_oxygen", List.of(
                    new Ast.Variable("player"),
                    compileDynamicExpr(amountRaw),
                    new Ast.Literal(type),
                    new Ast.Literal(mode)
            )));
        }

        private Ast.Stmt compileExperience(String rest) {
            List<String> tokens = splitTokens(rest);
            String action = "give";
            boolean level = false;
            String amountRaw = null;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.equals("set") || lower.equals("give") || lower.equals("take")) {
                    action = lower;
                } else if (lower.equals("level")) {
                    level = true;
                } else if (lower.startsWith("amount:") || lower.startsWith("quantity:")
                        || lower.startsWith("qty:")) {
                    amountRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (amountRaw == null) {
                    amountRaw = token;
                }
            }
            if (amountRaw == null) {
                warn("experience requires an amount");
                return null;
            }
            Ast.Expr amount = compileDynamicExpr(amountRaw);
            List<Ast.Expr> args = new ArrayList<>();
            args.add(new Ast.Variable("player"));
            if (level) {
                if (action.equals("set")) {
                    return new Ast.ExprStmt(new Ast.Call("set_level", List.of(args.get(0), amount)));
                }
                args.add(action.equals("take")
                        ? new Ast.Binary("*", amount, new Ast.Literal(-1.0)) : amount);
                args.add(new Ast.Literal(true));
                return new Ast.ExprStmt(new Ast.Call("give_exp", args));
            }
            if (action.equals("set")) {
                return new Ast.ExprStmt(new Ast.Call("set_experience", List.of(args.get(0), amount)));
            }
            args.add(action.equals("take")
                    ? new Ast.Binary("*", amount, new Ast.Literal(-1.0)) : amount);
            args.add(new Ast.Literal(false));
            return new Ast.ExprStmt(new Ast.Call("give_exp", args));
        }

        private Ast.Stmt compileFly(String rest) {
            List<String> tokens = splitTokens(rest);
            Ast.Expr target = new Ast.Variable("player");
            boolean flying = true;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.equals("cancel") || lower.equals("false") || lower.equals("off")) {
                    flying = false;
                } else if (lower.equals("true") || lower.equals("on")) {
                    flying = true;
                } else if (lower.equals("player") || lower.equals("target") || lower.startsWith("<")) {
                    target = compileTargetExpression(token);
                }
            }
            return new Ast.ExprStmt(new Ast.Call("set_flying",
                    List.of(target, new Ast.Literal(flying))));
        }

        private Ast.Stmt compileBurn(String rest) {
            List<String> tokens = splitTokens(rest);
            Ast.Expr target = new Ast.Variable("player");
            Ast.Expr duration = new Ast.Literal(100.0);
            boolean targetSet = false;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("duration:") || lower.startsWith("d:")) {
                    duration = durationTicks(token.substring(token.indexOf(':') + 1).trim());
                } else if (!targetSet) {
                    target = compileTargetExpression(token);
                    targetSet = true;
                }
            }
            return new Ast.ExprStmt(new Ast.Call("set_fire", List.of(target, duration)));
        }

        private Ast.Stmt compileGlow(String rest, boolean glowing) {
            List<String> tokens = splitTokens(rest);
            Ast.Expr target = new Ast.Variable("player");
            Ast.Expr state = new Ast.Literal(true);
            boolean targetSet = false;
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("for:")) {
                    // viewer filter is not applicable on the server API
                } else if (isStateWord(lower)) {
                    state = stateExpression(lower, target, glowing);
                } else if (lower.startsWith("state:")) {
                    state = stateExpression(token.substring(token.indexOf(':') + 1).trim().toLowerCase(Locale.ROOT),
                            target, glowing);
                } else if (!targetSet) {
                    target = compileTargetExpression(token);
                    targetSet = true;
                }
            }
            if (state instanceof Ast.Literal literal && "toggle".equals(literal.value())) {
                state = stateExpression("toggle", target, glowing);
            }
            return new Ast.ExprStmt(new Ast.Call(glowing ? "set_glowing" : "set_invisible",
                    List.of(target, state)));
        }

        private static boolean isStateWord(String lower) {
            return lower.equals("true") || lower.equals("false") || lower.equals("toggle")
                    || lower.equals("reset") || lower.equals("on") || lower.equals("off");
        }

        private Ast.Expr stateExpression(String word, Ast.Expr target, boolean glowing) {
            return switch (word) {
                case "true", "on" -> new Ast.Literal(true);
                case "false", "off", "reset" -> new Ast.Literal(false);
                case "toggle" -> new Ast.Unary("not", new Ast.Member(target, glowing ? "glowing" : "invisible"));
                default -> new Ast.Literal(true);
            };
        }

        private Ast.Stmt compileTime(String rest) {
            List<String> tokens = splitTokens(rest);
            String timeRaw = null;
            String worldRaw = null;
            List<String> positionals = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.equals("global") || lower.equals("player") || lower.equals("freeze")) {
                    continue;
                }
                if (lower.startsWith("reset:")) continue;
                if (lower.startsWith("world:")) {
                    worldRaw = token.substring(token.indexOf(':') + 1).trim();
                } else {
                    positionals.add(token);
                }
            }
            if (!positionals.isEmpty() && positionals.get(0).equalsIgnoreCase("set")) {
                positionals.remove(0);
            }
            if (!positionals.isEmpty()) {
                timeRaw = positionals.get(0);
                if (timeRaw.equalsIgnoreCase("reset")) timeRaw = "1000";
            }
            if (positionals.size() > 1 && worldRaw == null) {
                worldRaw = positionals.get(1);
            }
            if (timeRaw == null) {
                warn("time requires a value or reset");
                return null;
            }
            List<Ast.Expr> args = new ArrayList<>();
            args.add(compileValue(timeRaw));
            if (worldRaw != null) args.add(compileValue(worldRaw));
            return new Ast.ExprStmt(new Ast.Call("set_world_time", args));
        }

        private Ast.Stmt compileWeather(String rest) {
            List<String> tokens = splitTokens(rest);
            String weatherRaw = null;
            String worldRaw = null;
            List<String> positionals = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.equals("global") || lower.equals("player")) continue;
                if (lower.startsWith("reset:")) continue;
                if (lower.startsWith("world:")) {
                    worldRaw = token.substring(token.indexOf(':') + 1).trim();
                } else {
                    positionals.add(token);
                }
            }
            if (!positionals.isEmpty()) weatherRaw = positionals.get(0);
            if (positionals.size() > 1 && worldRaw == null) worldRaw = positionals.get(1);
            if (weatherRaw == null) {
                warn("weather requires a value");
                return null;
            }
            if (weatherRaw.equalsIgnoreCase("reset")) weatherRaw = "clear";
            List<Ast.Expr> args = new ArrayList<>();
            args.add(compileValue(weatherRaw));
            if (worldRaw != null) args.add(compileValue(worldRaw));
            return new Ast.ExprStmt(new Ast.Call("set_weather", args));
        }

        private Ast.Stmt compileGameRule(String rest) {
            List<String> tokens = splitTokens(rest);
            String worldRaw = null;
            String ruleRaw = null;
            String valueRaw = null;
            List<String> positionals = new ArrayList<>();
            for (String token : tokens) {
                String lower = token.toLowerCase(Locale.ROOT);
                if (lower.startsWith("world:")) {
                    worldRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("rule:") || lower.startsWith("gamerule:")) {
                    ruleRaw = token.substring(token.indexOf(':') + 1).trim();
                } else if (lower.startsWith("value:") || lower.startsWith("val:")) {
                    valueRaw = token.substring(token.indexOf(':') + 1).trim();
                } else {
                    positionals.add(token);
                }
            }
            if (ruleRaw == null || valueRaw == null) {
                if (positionals.size() >= 3) {
                    if (worldRaw == null) worldRaw = positionals.get(0);
                    if (ruleRaw == null) ruleRaw = positionals.get(1);
                    if (valueRaw == null) valueRaw = positionals.get(2);
                } else if (positionals.size() == 2) {
                    if (ruleRaw == null) ruleRaw = positionals.get(0);
                    if (valueRaw == null) valueRaw = positionals.get(1);
                }
            }
            if (ruleRaw == null || valueRaw == null) {
                warn("gamerule requires a rule and a value");
                return null;
            }
            List<Ast.Expr> args = new ArrayList<>();
            args.add(compileValue(ruleRaw));
            args.add(compileValue(valueRaw));
            if (worldRaw != null) args.add(compileValue(worldRaw));
            return new Ast.ExprStmt(new Ast.Call("set_gamerule", args));
        }

        private Ast.Stmt callBuiltin(String builtin, String rawArgs) {
            List<String> tokens = splitTokens(rawArgs);
            List<Ast.Expr> args = new ArrayList<>();
            for (String token : tokens) {
                // Ignore Denizen-style named modifiers we do not map (e.g. targets:<player>).
                if (token.toLowerCase(Locale.ROOT).startsWith("targets:")) {
                    continue;
                }
                if (builtin.equals("particle") && token.toLowerCase(Locale.ROOT).startsWith("qty:")) {
                    continue;
                }
                args.add(compileValue(token));
            }
            return new Ast.ExprStmt(new Ast.Call(builtin, args));
        }

        private Ast.Expr durationTicks(String raw) {
            String value = raw.trim().toLowerCase(Locale.ROOT);
            double multiplier = 1.0;
            if (value.endsWith("ms")) {
                value = value.substring(0, value.length() - 2).trim();
                multiplier = 0.02;
            } else if (value.endsWith("s")) {
                value = value.substring(0, value.length() - 1).trim();
                multiplier = 20.0;
            } else if (value.endsWith("m")) {
                value = value.substring(0, value.length() - 1).trim();
                multiplier = 1200.0;
            } else if (value.endsWith("h")) {
                value = value.substring(0, value.length() - 1).trim();
                multiplier = 72000.0;
            } else if (value.endsWith("t")) {
                value = value.substring(0, value.length() - 1).trim();
                multiplier = 1.0;
            }
            try {
                return new Ast.Literal(Double.parseDouble(value) * multiplier);
            } catch (NumberFormatException exception) {
                return compileExpression(raw);
            }
        }

        private Ast.Expr durationSeconds(String raw) {
            return new Ast.Binary("/", durationTicks(raw), new Ast.Literal(20.0));
        }

        private Ast.Expr compileCondition(String raw) {
            String source = translateTags(raw);
            try {
                return Parser.parseExpression(source, name);
            } catch (ScriptParseException exception) {
                throw new ScriptParseException("Invalid condition '" + raw + "': " + exception.getMessage());
            }
        }

        private Ast.Expr compileExpression(String raw) {
            return compileCondition(raw);
        }

        private Ast.Expr compileValue(String raw) {
            String token = raw.trim();
            if (token.isEmpty()) return new Ast.Literal("");
            if (isQuoted(token)) return compileText(token);
            String lower = token.toLowerCase(Locale.ROOT);
            if (lower.equals("true")) return new Ast.Literal(true);
            if (lower.equals("false")) return new Ast.Literal(false);
            if (lower.equals("null")) return new Ast.Literal(null);
            if (NUMBER_LITERAL.matcher(token).matches()) {
                try {
                    return new Ast.Literal(Double.parseDouble(token));
                } catch (NumberFormatException ignored) {
                    return new Ast.Literal(token);
                }
            }
            if (token.startsWith("<") && token.endsWith(">")) {
                String translated = translateTags(token);
                try {
                    return Parser.parseExpression(translated, name);
                } catch (RuntimeException ignored) {
                    return compileText(token);
                }
            }
            String rootName = token.contains(".") ? token.substring(0, token.indexOf('.')) : token;
            String lowerRoot = rootName.toLowerCase(Locale.ROOT);
            if (EXPRESSION_IDENTIFIERS.contains(lowerRoot) || definitions.contains(rootName)) {
                try {
                    return Parser.parseExpression(translateTags(token), name);
                } catch (RuntimeException ignored) {
                    return new Ast.Literal(token);
                }
            }
            if (CALL_TOKEN.matcher(token).matches()) {
                try {
                    return Parser.parseExpression(translateTags(token), name);
                } catch (RuntimeException ignored) {
                    // Plain text that happens to contain parentheses.
                }
            }
            return new Ast.Literal(token);
        }

        /**
         * Compiles a command tail that may be a quoted string, a tag, a single
         * token, or a multi-token DarkScript expression. Falls back to literal
         * text when the input is not a valid expression.
         */
        private Ast.Expr compileDynamicExpr(String raw) {
            String token = raw.trim();
            if (token.isEmpty()) return new Ast.Literal(null);
            if (isQuoted(token)) return compileText(token);
            if (!token.contains(" ") && !token.contains("\t")) {
                return compileValue(token);
            }
            String translated = translateTags(token);
            try {
                return Parser.parseExpression(translated, name);
            } catch (RuntimeException ignored) {
                return compileText(token);
            }
        }

        private Ast.Expr compileText(String raw) {
            String token = raw.trim();
            String inner = isQuoted(token) ? stripQuotes(token) : token;
            return compileTextInner(inner);
        }

        private Ast.Expr compileTextInner(String inner) {
            String source = textExpressionSource(inner);
            try {
                return Parser.parseExpression(source, name);
            } catch (RuntimeException exception) {
                return new Ast.Literal(inner);
            }
        }

        private Ast.Expr compileTargetExpression(String token) {
            String translated = translateTags(token.trim());
            try {
                return Parser.parseExpression(translated, name);
            } catch (RuntimeException exception) {
                return new Ast.Variable("player");
            }
        }

        /** Builds a quoted DarkScript source string with ${...} interpolation for tags. */
        private String textExpressionSource(String raw) {
            StringBuilder body = new StringBuilder(raw.length() + 16);
            int i = 0;
            while (i < raw.length()) {
                char c = raw.charAt(i);
                if (c == '<') {
                    int end = scanTag(raw, i);
                    if (end > i) {
                        String inner = raw.substring(i + 1, end - 1);
                        String expression = tagExpression(inner);
                        if (expression != null) {
                            body.append("${");
                            appendEmbeddedExpression(body, expression);
                            body.append('}');
                        } else {
                            appendEscaped(body, raw.substring(i, end));
                        }
                        i = end;
                        continue;
                    }
                }
                appendEscapedChar(body, c);
                i++;
            }
            return "\"" + body + "\"";
        }

        /** Translates tags in an expression context (conditions, define values). */
        private String translateTags(String source) {
            if (source == null || source.indexOf('<') < 0) return source == null ? "" : source;
            StringBuilder out = new StringBuilder(source.length() + 16);
            int i = 0;
            while (i < source.length()) {
                char c = source.charAt(i);
                if (c == '<') {
                    int end = scanTag(source, i);
                    if (end > i) {
                        String inner = source.substring(i + 1, end - 1);
                        String expression = tagExpression(inner);
                        if (expression == null) {
                            out.append(source, i, end);
                        } else {
                            out.append(expression);
                        }
                        i = end;
                        continue;
                    }
                }
                out.append(c);
                i++;
            }
            return out.toString();
        }

        private String tagExpression(String rawTag) {
            ParsedTag parsed = parseTag(rawTag);
            if (parsed == null || parsed.path.isEmpty()) return null;
            String path = parsed.path;
            List<String> args = parsed.args;
            boolean hasArgs = !args.isEmpty();
            boolean plain = path.indexOf('.') < 0 && !hasArgs;
            String root = rootOf(path);
            String lowerRoot = root.toLowerCase(Locale.ROOT);
            String lowerPath = path.toLowerCase(Locale.ROOT);
            if (plain) {
                if (lowerPath.equals("args")) return "args";
                if (isArgTag(path)) return lowerPath;
                if (lowerPath.equals("context")) return "event";
                if (EVENT_ROOTS.contains(lowerRoot)) return "event." + lowerRoot;
                if (EXPRESSION_IDENTIFIERS.contains(lowerRoot)) return lowerRoot;
                if (definitions.contains(root)) return root;
            }
            if (definitions.contains(root)) {
                if (!hasArgs) {
                    if (path.indexOf('.') < 0) return root;
                    String[] segs = path.split("\\.");
                    StringBuilder expr = new StringBuilder(root);
                    boolean chained = false;
                    int argIndex = 0;
                    for (int i = 1; i < segs.length; i++) {
                        String seg = segs[i];
                        if (DenizenTags.isModifier(seg)) {
                            StringBuilder call = new StringBuilder("dn_modify(");
                            call.append(expr).append(", ").append(stringLiteral(seg));
                            if (DenizenTags.modifierTakesArg(seg) && argIndex < args.size()) {
                                call.append(", ").append(args.get(argIndex++));
                            }
                            call.append(')');
                            expr = call;
                            chained = true;
                        } else {
                            expr.append('.').append(seg);
                        }
                    }
                    return chained ? expr.toString() : path;
                }
                if (path.equals(root) && args.size() == 1) {
                    return root + "[" + args.get(0) + "]";
                }
                return path;
            }
            if (EXPRESSION_IDENTIFIERS.contains(lowerRoot) && !KNOWN_TAG_ROOTS.contains(lowerRoot)) {
                return path;
            }
            if (KNOWN_TAG_ROOTS.contains(lowerRoot)) {
                StringBuilder call = new StringBuilder("dn_tag(");
                call.append(stringLiteral(path));
                for (String arg : args) {
                    call.append(", ").append(arg);
                }
                call.append(')');
                return call.toString();
            }
            return null;
        }

        private ParsedTag parseTag(String content) {
            if (content == null || content.isEmpty()) return null;
            StringBuilder path = new StringBuilder(content.length());
            List<String> args = new ArrayList<>();
            int i = 0;
            boolean sawDot = false;
            boolean rootBracket = false;
            while (i < content.length()) {
                char c = content.charAt(i);
                if (c == '.') {
                    sawDot = true;
                    path.append('.');
                    i++;
                    continue;
                }
                if (c == '[') {
                    int end = findClosingBracket(content, i);
                    if (end < 0) return null;
                    String rawArg = content.substring(i + 1, end).trim();
                    if (!sawDot && path.length() > 0 && !rootBracket && isRootSelector(rawArg)) {
                        String selector = rawArg.startsWith("#") ? rawArg : "#" + rawArg;
                        path.append('.').append(selector);
                        rootBracket = true;
                        sawDot = true;
                    } else {
                        args.add(compileTagArg(rawArg));
                    }
                    i = end + 1;
                    continue;
                }
                if (Character.isWhitespace(c)) {
                    return null;
                }
                path.append(c);
                i++;
            }
            return new ParsedTag(path.toString(), args);
        }

        private boolean isRootSelector(String raw) {
            String value = raw.trim();
            if (value.isEmpty()) return false;
            if (value.startsWith("#") && value.length() > 1) {
                value = value.substring(1);
            }
            for (int i = 0; i < value.length(); i++) {
                if (!Character.isDigit(value.charAt(i))) return false;
            }
            return true;
        }

        private String compileTagArg(String rawArg) {
            String value = rawArg.trim();
            if (value.isEmpty()) return "\"\"";
            if (value.charAt(0) == '<') {
                int end = scanTag(value, 0);
                if (end == value.length()) {
                    String expression = tagExpression(value.substring(1, end - 1));
                    return expression != null ? expression : stringLiteral(value);
                }
            }
            if (value.indexOf('<') >= 0) {
                return textExpressionSource(value);
            }
            if (isQuoted(value)) {
                return stringLiteral(stripQuotes(value));
            }
            return stringLiteral(value);
        }

        private static String rootOf(String path) {
            int dot = path.indexOf('.');
            return dot < 0 ? path : path.substring(0, dot);
        }

        private String freshVariable(String prefix) {
            return prefix + (uniqueCounter++);
        }

        private static String stringLiteral(String raw) {
            StringBuilder body = new StringBuilder(raw.length() + 8);
            appendEscaped(body, raw);
            return "\"" + body + "\"";
        }

        /**
         * Escapes a generated DarkScript expression so it can live inside the
         * surrounding double-quoted literal source consumed by the Lexer. Escapes
         * are undone by the Lexer before {@code Parser.parseString} parses the
         * {@code ${...}} placeholder, so the inner expression keeps its quotes.
         */
        private static void appendEmbeddedExpression(StringBuilder out, String expression) {
            for (int i = 0; i < expression.length(); i++) {
                char c = expression.charAt(i);
                switch (c) {
                    case '\\' -> out.append("\\\\");
                    case '"' -> out.append("\\\"");
                    case '\n' -> out.append("\\n");
                    case '\r' -> out.append("\\r");
                    case '\t' -> out.append("\\t");
                    default -> out.append(c);
                }
            }
        }

        private static void appendEscaped(StringBuilder out, String text) {
            for (int i = 0; i < text.length(); i++) {
                appendEscapedChar(out, text.charAt(i));
            }
        }

        private static void appendEscapedChar(StringBuilder out, char c) {
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '$' -> out.append("\\$");
                default -> out.append(c);
            }
        }

        private void warn(String message) {
            if (logger != null) {
                logger.warning("Denizen script '" + name + "': " + message);
            }
        }
    }

    private record ParsedTag(String path, List<String> args) {
    }

    private static boolean isArgTag(String tag) {
        if (tag.length() <= 3 || !tag.regionMatches(true, 0, "arg", 0, 3)) {
            return false;
        }
        for (int i = 3; i < tag.length(); i++) {
            if (!Character.isDigit(tag.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isNumericToken(String token) {
        String value = token.trim();
        if (NUMBER_LITERAL.matcher(value).matches()) return true;
        if (value.startsWith("<") && value.endsWith(">")) return false;
        if (value.startsWith("+") || value.startsWith("-")) {
            value = value.substring(1);
        }
        try {
            Double.parseDouble(value);
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static String firstWord(String lower) {
        int space = lower.indexOf(' ');
        return space < 0 ? lower : lower.substring(0, space);
    }

    private static boolean isTargetToken(String token) {
        String value = token.trim().toLowerCase(Locale.ROOT);
        if (value.equals("player") || value.equals("target")) return true;
        String inner = value.startsWith("<") && value.endsWith(">")
                ? value.substring(1, value.length() - 1) : value;
        return inner.equals("player") || inner.equals("target") || inner.equals("context.entity")
                || inner.equals("context.player") || inner.equals("context.damager");
    }

    private static boolean isQuoted(String token) {
        return token.length() >= 2
                && ((token.startsWith("\"") && token.endsWith("\""))
                || (token.startsWith("'") && token.endsWith("'")));
    }

    private static String stripQuotes(String token) {
        if (!isQuoted(token)) return token;
        String inner = token.substring(1, token.length() - 1);
        if (token.startsWith("\"")) {
            StringBuilder out = new StringBuilder(inner.length());
            for (int i = 0; i < inner.length(); i++) {
                char c = inner.charAt(i);
                if (c == '\\' && i + 1 < inner.length()) {
                    char next = inner.charAt(++i);
                    switch (next) {
                        case 'n' -> out.append('\n');
                        case 't' -> out.append('\t');
                        case 'r' -> out.append('\r');
                        default -> out.append(next);
                    }
                } else {
                    out.append(c);
                }
            }
            return out.toString();
        }
        return inner;
    }

    private static String joinTokens(List<String> tokens) {
        StringBuilder out = new StringBuilder();
        for (String token : tokens) {
            if (out.length() > 0) out.append(' ');
            out.append(token);
        }
        return out.toString();
    }

    /**
     * Finds the index just past a complete {@code <...>} tag starting at
     * {@code start}, or -1 when the text at {@code start} is not a tag. Nested
     * tags are allowed inside bracket/quoted arguments.
     */
    private static int scanTag(String source, int start) {
        int length = source.length();
        if (start < 0 || start >= length || source.charAt(start) != '<') return -1;
        int i = start + 1;
        int bracket = 0;
        char quote = 0;
        if (i >= length) return -1;
        if (Character.isWhitespace(source.charAt(i)) || source.charAt(i) == '<') return -1;
        while (i < length) {
            char c = source.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < length) {
                    i += 2;
                    continue;
                }
                if (c == quote) quote = 0;
                i++;
                continue;
            }
            if (c == '"' || c == '\'') {
                if (bracket > 0) {
                    quote = c;
                    i++;
                    continue;
                }
                return -1;
            }
            if (c == '<') {
                if (bracket > 0) {
                    int nested = scanTag(source, i);
                    if (nested < 0) return -1;
                    i = nested;
                    continue;
                }
                return -1;
            }
            if (c == '[') {
                bracket++;
                i++;
                continue;
            }
            if (c == ']') {
                if (bracket <= 0) return -1;
                bracket--;
                i++;
                continue;
            }
            if (c == '>') {
                if (bracket != 0) return -1;
                if (i == start + 1) return -1;
                return i + 1;
            }
            if (bracket == 0 && Character.isWhitespace(c)) {
                return -1;
            }
            i++;
        }
        return -1;
    }

    private static int findClosingBracket(String source, int start) {
        int depth = 0;
        int i = start;
        char quote = 0;
        while (i < source.length()) {
            char c = source.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < source.length()) {
                    i += 2;
                    continue;
                }
                if (c == quote) quote = 0;
                i++;
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
                i++;
                continue;
            }
            if (c == '<') {
                int nested = scanTag(source, i);
                if (nested > i) {
                    i = nested;
                    continue;
                }
            }
            if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
                if (depth == 0) return i;
            }
            i++;
        }
        return -1;
    }

    private static int findTopLevelColon(String token) {
        int bracket = 0;
        char quote = 0;
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < token.length()) {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if ((c == '"' || c == '\'') && bracket == 0) {
                quote = c;
                continue;
            }
            if (c == '<') {
                int end = scanTag(token, i);
                if (end > i) {
                    i = end - 1;
                    continue;
                }
            }
            if (c == '[') bracket++;
            else if (c == ']' && bracket > 0) bracket--;
            else if (c == ':' && bracket == 0) return i;
        }
        return -1;
    }

    /**
     * Splits a command tail into tokens while keeping quoted strings, bracketed
     * expressions/lists and tags (including nested tags with spaces) intact.
     */
    private static List<String> splitTokens(String raw) {
        List<String> tokens = new ArrayList<>();
        if (raw == null) return tokens;
        int i = 0;
        int length = raw.length();
        while (i < length) {
            while (i < length && Character.isWhitespace(raw.charAt(i))) i++;
            if (i >= length) break;
            int start = i;
            char first = raw.charAt(i);
            if (first == '"' || first == '\'') {
                char quote = first;
                i++;
                while (i < length) {
                    char current = raw.charAt(i);
                    if (current == '\\' && quote == '"' && i + 1 < length) {
                        i += 2;
                        continue;
                    }
                    if (current == quote) {
                        i++;
                        break;
                    }
                    i++;
                }
                tokens.add(raw.substring(start, i));
                continue;
            }
            int depth = 0;
            while (i < length) {
                char c = raw.charAt(i);
                if (c == '"' || c == '\'') {
                    char quote = c;
                    i++;
                    while (i < length) {
                        char inner = raw.charAt(i);
                        if (inner == '\\' && quote == '"' && i + 1 < length) {
                            i += 2;
                            continue;
                        }
                        if (inner == quote) {
                            i++;
                            break;
                        }
                        i++;
                    }
                    continue;
                }
                if (c == '<') {
                    int end = scanTag(raw, i);
                    if (end > i) {
                        i = end;
                        continue;
                    }
                }
                if (c == '(' || c == '[' || c == '{') {
                    depth++;
                    i++;
                    continue;
                }
                if (c == ')' || c == ']' || c == '}') {
                    if (depth > 0) depth--;
                    i++;
                    continue;
                }
                if (Character.isWhitespace(c) && depth == 0) {
                    break;
                }
                i++;
            }
            tokens.add(raw.substring(start, i));
        }
        return tokens;
    }
}
