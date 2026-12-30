package io.fytchj.darksnow.core.abilities;

import io.fytchj.darksnow.core.DarkSnowCore;
import io.fytchj.darksnow.core.items.DarkSnowItem;
import io.fytchj.darksnow.core.script.Triggers;
import io.fytchj.darksnow.core.script.ast.Ast;
import io.fytchj.darksnow.core.script.runtime.CompiledScript;
import io.fytchj.darksnow.core.script.runtime.Execution;
import io.fytchj.darksnow.core.script.runtime.ScriptContext;
import io.fytchj.darksnow.core.script.runtime.Values;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * Dispatches item triggers to DarkScript functions with cooldown tracking.
 */
public final class AbilityManager {

    private final Plugin plugin;
    private final DarkSnowCore core;
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();

    public AbilityManager(Plugin plugin, DarkSnowCore core) {
        this.plugin = plugin;
        this.core = core;
    }

    /**
     * @return true if at least one ability was started
     */
    public boolean trigger(Player player,
                           ItemStack item,
                           String rawTrigger,
                           Entity target,
                           Map<String, Object> event) {
        if (player == null || item == null) {
            return false;
        }
        String itemId = core.items().idOf(item);
        if (itemId == null) {
            return false;
        }
        Optional<DarkSnowItem> definition = core.items().get(itemId);
        if (definition.isEmpty() || definition.get().abilities().isEmpty()) {
            return false;
        }

        String trigger = Triggers.canonical(rawTrigger);
        long now = core.scheduler().currentTick();
        boolean handled = false;

        for (AbilityDefinition ability : definition.get().abilities()) {
            if (!ability.trigger().equals(trigger)) {
                continue;
            }
            handled = true;

            CompiledScript script = core.scripts().get(ability.script());
            if (script == null) {
                plugin.getLogger().warning("Ability '" + ability.id() + "' of item '" + itemId
                        + "': script '" + ability.script() + "' was not found");
                continue;
            }

            ScriptContext context = new ScriptContext(
                    plugin,
                    script.name(),
                    player,
                    target,
                    item,
                    event,
                    mergePlaceholders(definition.get(), ability, player),
                    List.of()
            );

            if (ability.condition() != null) {
                try {
                    if (!Values.truthy(core.engine().evaluate(script, context, ability.condition()))) {
                        continue;
                    }
                } catch (RuntimeException exception) {
                    plugin.getLogger().warning("Ability '" + ability.id() + "' of item '" + itemId
                            + "': condition failed: " + exception.getMessage());
                    continue;
                }
            }

            if (ability.requireTarget() && target == null) {
                sendActionBar(player, "ability.no-target", Map.of());
                continue;
            }

            String cooldownKey = ability.cooldownGroup() == null
                    ? itemId + ":" + ability.id()
                    : "group:" + ability.cooldownGroup();
            Long availableAt = cooldownNext(player.getUniqueId(), cooldownKey);
            if (availableAt != null && now < availableAt) {
                long remainingTicks = availableAt - now;
                long seconds = Math.max(1L, (remainingTicks + 19L) / 20L);
                sendActionBar(player, "ability.cooldown", Map.of(
                        "ability", ability.id(),
                        "time", Long.toString(seconds)
                ));
                continue;
            }

            Execution execution;
            if (ability.function() != null) {
                execution = core.engine().startFunction(script, ability.function(), context);
                if (execution == null) {
                    plugin.getLogger().warning("Ability '" + ability.id() + "' of item '" + itemId
                            + "': function '" + ability.function() + "' was not found in script '"
                            + script.name() + "'");
                    continue;
                }
            } else {
                execution = core.engine().startEvent(script, ability.trigger(), context);
                if (execution == null) {
                    plugin.getLogger().warning("Ability '" + ability.id() + "' of item '" + itemId
                            + "': no function and no 'on " + ability.trigger() + ":' handler in script '"
                            + script.name() + "'");
                    continue;
                }
            }

            if (ability.cooldownTicks() > 0) {
                setCooldown(player.getUniqueId(), cooldownKey, now + ability.cooldownTicks());
            }
        }
        return handled;
    }

    /**
     * Runs matching event handlers of native Denizen YAML scripts (global events).
     *
     * @return number of scripts started
     */
    public int dispatchScriptEvent(String rawTrigger, Player player, Entity target,
                                   Map<String, Object> event) {
        String trigger = Triggers.canonical(rawTrigger);
        int started = 0;
        ItemStack hand = player != null ? player.getInventory().getItemInMainHand() : null;
        for (CompiledScript script : core.scripts().eventScripts(trigger)) {
            Ast.Block body = script.event(trigger);
            if (body == null) {
                continue;
            }
            ScriptContext context = new ScriptContext(
                    plugin,
                    script.name(),
                    player,
                    target,
                    hand,
                    event,
                    Map.of(),
                    List.of()
            );
            core.engine().startEvent(script, trigger, context);
            started++;
        }
        return started;
    }

    /** Fast check used by periodic/global listeners to skip work when no YAML script listens. */
    public boolean hasScriptEvent(String rawTrigger) {
        return !core.scripts().eventScripts(Triggers.canonical(rawTrigger)).isEmpty();
    }

    public void clearCooldowns(UUID playerId) {
        cooldowns.remove(playerId);
    }

    public void clearAll() {
        cooldowns.clear();
    }

    private Map<String, Object> mergePlaceholders(DarkSnowItem item,
                                                  AbilityDefinition ability,
                                                  Player player) {
        Map<String, Object> merged = new LinkedHashMap<>(item.placeholders());
        merged.putAll(ability.placeholders());
        return core.papi().resolveMap(player, merged);
    }

    private Long cooldownNext(UUID playerId, String key) {
        Map<String, Long> playerCooldowns = cooldowns.get(playerId);
        return playerCooldowns == null ? null : playerCooldowns.get(key);
    }

    private void setCooldown(UUID playerId, String key, long availableAtTick) {
        cooldowns.computeIfAbsent(playerId, ignored -> new HashMap<>()).put(key, availableAtTick);
    }

    private void sendActionBar(Player player, String key, Map<String, String> placeholders) {
        try {
            player.sendActionBar(core.lang().component(key, placeholders));
        } catch (RuntimeException exception) {
            plugin.getLogger().fine("Cannot send ability action bar: " + exception.getMessage());
        }
    }
}