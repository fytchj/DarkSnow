package io.fytchj.darksnow.core.script.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * Execution context of a running DarkScript.
 */
public final class ScriptContext {

    /**
     * Sentinel returned by {@link #resolve(String)} for an unknown name.
     */
    public static final Object MISSING = new Object();

    private final Plugin plugin;
    private final Entity target;
    private final ItemStack item;
    private final Map<String, Object> event;
    private final Map<String, Object> ability;
    private final List<String> args;
    private final Deque<Map<String, Object>> scopes = new ArrayDeque<>();
    private final Deque<String> scriptNames = new ArrayDeque<>();
    private final List<Player> playerStack = new ArrayList<>();
    private final Deque<List<?>> argStack = new ArrayDeque<>();

    public ScriptContext(Plugin plugin,
                         String scriptName,
                         Player player,
                         Entity target,
                         ItemStack item,
                         Map<String, Object> event,
                         Map<String, Object> ability,
                         List<String> args) {
        this.plugin = plugin;
        this.target = target;
        this.item = item;
        this.event = event == null ? new LinkedHashMap<>() : new LinkedHashMap<>(event);
        this.ability = ability == null ? new LinkedHashMap<>() : new LinkedHashMap<>(ability);
        this.args = args == null ? List.of() : List.copyOf(args);
        this.scopes.push(new HashMap<>());
        this.scriptNames.push(scriptName == null ? "" : scriptName);
        this.playerStack.add(player);
        this.argStack.push(this.args);
    }

    public void pushScope() {
        scopes.push(new HashMap<>());
    }

    public void popScope() {
        if (scopes.size() > 1) {
            scopes.pop();
        }
    }

    public void pushScriptName(String name) {
        scriptNames.push(name == null ? "" : name);
    }

    public void popScriptName() {
        if (scriptNames.size() > 1) {
            scriptNames.pop();
        }
    }

    public void pushPlayer(Player player) {
        playerStack.add(player);
    }

    public void popPlayer() {
        if (playerStack.size() > 1) {
            playerStack.remove(playerStack.size() - 1);
        }
    }

    public void pushArgs(List<?> values) {
        argStack.push(List.copyOf(values));
    }

    public void popArgs() {
        if (argStack.size() > 1) {
            argStack.pop();
        }
    }

    public void set(String name, Object value) {
        scopes.peek().put(name, value);
    }

    /** Removes a variable from every active scope (Denizen {@code define x:remove}). */
    public void removeVariable(String name) {
        for (Map<String, Object> scope : scopes) {
            scope.remove(name);
        }
    }

    public boolean contains(String name) {
        return resolve(name) != MISSING;
    }

    public Object get(String name) {
        Object value = resolve(name);
        return value == MISSING ? null : value;
    }

    /**
     * Resolves a name once, avoiding a double scope scan in the interpreter.
     */
    public Object resolve(String name) {
        for (Map<String, Object> scope : scopes) {
            Object value = scope.get(name);
            if (value != null || scope.containsKey(name)) {
                return value;
            }
        }
        switch (name) {
            case "player" -> {
                return player();
            }
            case "target" -> {
                return target;
            }
            case "item" -> {
                return item;
            }
            case "event" -> {
                return event;
            }
            case "ability" -> {
                return ability;
            }
            case "args" -> {
                return argStack.peek();
            }
            default -> {
                if (name.startsWith("arg") && name.length() > 3) {
                    try {
                        int position = Integer.parseInt(name.substring(3));
                        List<?> current = argStack.peek();
                        return position >= 1 && position <= current.size() ? current.get(position - 1) : null;
                    } catch (NumberFormatException ignored) {
                        // fall through to ability placeholders
                    }
                }
                if (ability.containsKey(name)) {
                    return ability.get(name);
                }
                return MISSING;
            }
        }
    }

    public World world() {
        Player player = player();
        if (player != null) {
            return player.getWorld();
        }
        if (target != null) {
            return target.getWorld();
        }
        if (!plugin.getServer().getWorlds().isEmpty()) {
            return plugin.getServer().getWorlds().get(0);
        }
        throw new ScriptRuntimeException("No world is loaded");
    }

    public Plugin plugin() {
        return plugin;
    }

    public String scriptName() {
        return scriptNames.peek();
    }

    public Player player() {
        return playerStack.get(playerStack.size() - 1);
    }

    public Entity target() {
        return target;
    }

    public ItemStack item() {
        return item;
    }

    public Map<String, Object> event() {
        return event;
    }

    public Map<String, Object> ability() {
        return ability;
    }

    public List<String> args() {
        List<?> current = argStack.peek();
        return current == null ? args : current.stream().map(Values::toDisplayString).toList();
    }
}