package io.fytchj.darksnow.core.script.denizen;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import io.fytchj.darksnow.core.DarkSnowCore;
import io.fytchj.darksnow.core.script.Triggers;
import io.fytchj.darksnow.core.script.builtins.ScriptDamage;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.event.world.TimeSkipEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Bukkit event bridge for native Denizen YAML scripts. Only YAML scripts
 * ({@code events:}) are dispatched here; DarkScript item abilities keep using
 * their declared {@code abilities:} triggers.
 */
public final class DenizenEventBridge implements Listener {

    private final DarkSnowCore core;
    private long tickCounter;

    public DenizenEventBridge(DarkSnowCore core) {
        this.core = core;
        // Single global tick task; it does nothing unless a YAML script listens to "server tick".
        Bukkit.getScheduler().runTaskTimer(core.plugin(), () -> {
            if (!core.isEnabled() || !core.abilities().hasScriptEvent(Triggers.SERVER_TICK)) {
                return;
            }
            Map<String, Object> variables = new LinkedHashMap<>();
            variables.put("cause", "server_tick");
            variables.put("tick", (double) (++tickCounter));
            if (!Bukkit.getWorlds().isEmpty()) {
                World world = Bukkit.getWorlds().get(0);
                variables.put("world", world.getName());
                variables.put("time", (double) world.getTime());
                variables.put("location", world.getSpawnLocation());
            }
            core.abilities().dispatchScriptEvent(Triggers.SERVER_TICK, null, null, variables);
        }, 1L, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        String trigger = resolveClick(player, event.getAction());
        if (trigger == null || !used(trigger)) return;
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("entity", null);
        variables.put("damage", 0.0);
        variables.put("cause", "interact");
        if (event.getClickedBlock() != null) {
            variables.put("location", event.getClickedBlock().getLocation().add(0.5, 0.5, 0.5));
            variables.put("block_type", event.getClickedBlock().getType().name());
        } else {
            variables.put("location", player.getLocation());
        }
        core.abilities().dispatchScriptEvent(trigger, player, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        String trigger = player.isSneaking() ? Triggers.ITEM_SNEAK_RIGHT_CLICK : Triggers.ITEM_RIGHT_CLICK;
        if (!used(trigger)) return;
        Entity target = event.getRightClicked();
        Map<String, Object> variables = basicVariables(target, 0.0, "interact", target.getLocation());
        core.abilities().dispatchScriptEvent(trigger, player, target, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        // Script-caused damage must not re-trigger global scripts (avoids
        // "player attacks -> damage -> player attacks" recursion).
        if (ScriptDamage.isActive()) return;
        if (!used(Triggers.ENTITY_DAMAGED, Triggers.PLAYER_ATTACK, Triggers.PLAYER_DAMAGED)) return;
        Entity victim = event.getEntity();
        Entity damager = event.getDamager();
        Player attacker = attackerOf(damager);
        Map<String, Object> base = new LinkedHashMap<>();
        base.put("victim", victim);
        base.put("damager", attacker != null ? attacker : damager);
        base.put("damage", event.getFinalDamage());
        base.put("cause", event.getCause().name());
        base.put("location", victim.getLocation());
        base.put("entity", victim);
        core.abilities().dispatchScriptEvent(Triggers.ENTITY_DAMAGED,
                victim instanceof Player p ? p : attacker, victim, base);

        if (attacker != null) {
            Map<String, Object> variables = new LinkedHashMap<>(base);
            variables.put("entity", victim);
            core.abilities().dispatchScriptEvent(Triggers.PLAYER_ATTACK, attacker, victim, variables);
        }
        if (victim instanceof Player defender) {
            Map<String, Object> variables = new LinkedHashMap<>(base);
            variables.put("entity", damager);
            variables.put("damager", attacker != null ? attacker : damager);
            core.abilities().dispatchScriptEvent(Triggers.PLAYER_DAMAGED, defender, damager, variables);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnyDamage(EntityDamageEvent event) {
        if (event instanceof EntityDamageByEntityEvent) return;
        if (ScriptDamage.isActive()) return;
        if (!used(Triggers.ENTITY_DAMAGED)) return;
        Entity victim = event.getEntity();
        Map<String, Object> base = new LinkedHashMap<>();
        base.put("victim", victim);
        base.put("entity", victim);
        base.put("damager", null);
        base.put("damage", event.getFinalDamage());
        base.put("cause", event.getCause().name());
        base.put("location", victim.getLocation());
        base.put("damage_type", event.getCause().name());
        core.abilities().dispatchScriptEvent(Triggers.ENTITY_DAMAGED,
                victim instanceof Player p ? p : null, victim, base);
    }

    private static Player attackerOf(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        // Deaths caused directly by script builtins must not re-enter scripts.
        if (ScriptDamage.isActive()) return;
        if (!used(Triggers.ENTITY_DEATH, Triggers.PLAYER_DEATH, Triggers.PLAYER_KILL)) return;
        LivingEntity victim = event.getEntity();
        Player killer = victim.getKiller();
        Map<String, Object> entityDeath = basicVariables(victim, 0.0, "death", victim.getLocation());
        entityDeath.put("damager", killer);
        entityDeath.put("victim", victim);
        entityDeath.put("killer", killer);
        core.abilities().dispatchScriptEvent(Triggers.ENTITY_DEATH,
                killer != null ? killer : (victim instanceof Player p ? p : null), victim, entityDeath);
        if (victim instanceof Player player) {
            Map<String, Object> variables = new LinkedHashMap<>();
            variables.put("entity", killer);
            variables.put("damage", 0.0);
            variables.put("cause", "death");
            variables.put("location", player.getLocation());
            core.abilities().dispatchScriptEvent(Triggers.PLAYER_DEATH, player, null, variables);
        }
        if (killer != null) {
            Map<String, Object> variables = basicVariables(victim, 0.0, "kill", victim.getLocation());
            core.abilities().dispatchScriptEvent(Triggers.PLAYER_KILL, killer, victim, variables);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (ScriptDamage.isActive()) return;
        if (!used(Triggers.BLOCK_BREAK)) return;
        Map<String, Object> variables = blockVariables(event.getPlayer(), event.getBlock().getType().name(),
                event.getBlock().getLocation().add(0.5, 0.5, 0.5), "block_break");
        core.abilities().dispatchScriptEvent(Triggers.BLOCK_BREAK, event.getPlayer(), null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (ScriptDamage.isActive()) return;
        if (!used(Triggers.BLOCK_PLACE)) return;
        Map<String, Object> variables = blockVariables(event.getPlayer(), event.getBlock().getType().name(),
                event.getBlock().getLocation().add(0.5, 0.5, 0.5), "block_place");
        core.abilities().dispatchScriptEvent(Triggers.BLOCK_PLACE, event.getPlayer(), null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        String trigger = player.isSneaking()
                ? Triggers.PLAYER_SNEAK_SWAP_HAND
                : Triggers.PLAYER_SWAP_HAND;
        if (!used(trigger)) return;
        core.abilities().dispatchScriptEvent(trigger, player, null,
                basicVariables(null, 0.0, "swap", player.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        if (!used(Triggers.PLAYER_RESPAWN)) return;
        core.abilities().dispatchScriptEvent(Triggers.PLAYER_RESPAWN, event.getPlayer(), null,
                basicVariables(null, 0.0, "player_respawn", event.getRespawnLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (!used(Triggers.PLAYER_CONSUME)) return;
        core.abilities().dispatchScriptEvent(Triggers.PLAYER_CONSUME, event.getPlayer(), null,
                basicVariables(null, 0.0, "player_consume", event.getPlayer().getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return;
        if (!used(Triggers.PLAYER_SNEAK)) return;
        core.abilities().dispatchScriptEvent(Triggers.PLAYER_SNEAK, event.getPlayer(), null,
                basicVariables(null, 0.0, "player_sneak", event.getPlayer().getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJump(PlayerJumpEvent event) {
        if (!used(Triggers.PLAYER_JUMP)) return;
        core.abilities().dispatchScriptEvent(Triggers.PLAYER_JUMP, event.getPlayer(), null,
                basicVariables(null, 0.0, "player_jump", event.getPlayer().getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!used(Triggers.PROJECTILE_HIT)) return;
        Projectile projectile = event.getEntity();
        if (!(projectile.getShooter() instanceof Player player)) return;
        Entity target = event.getHitEntity();
        Map<String, Object> variables = basicVariables(target, 0.0, "projectile", projectile.getLocation());
        if (target != null) {
            variables.put("location", target.getLocation());
        } else if (event.getHitBlock() != null) {
            variables.put("location", event.getHitBlock().getLocation().add(0.5, 0.5, 0.5));
            variables.put("block_type", event.getHitBlock().getType().name());
        }
        core.abilities().dispatchScriptEvent(Triggers.PROJECTILE_HIT, player, target, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!used(Triggers.PLAYER_JOIN)) return;
        Player player = event.getPlayer();
        Map<String, Object> variables = basicVariables(null, 0.0, "player_join", player.getLocation());
        variables.put("message", event.joinMessage() == null ? ""
                : PlainTextComponentSerializer.plainText().serialize(event.joinMessage()));
        core.abilities().dispatchScriptEvent(Triggers.PLAYER_JOIN, player, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        if (!used(Triggers.PLAYER_QUIT)) return;
        Player player = event.getPlayer();
        Map<String, Object> variables = basicVariables(null, 0.0, "player_quit", player.getLocation());
        variables.put("message", event.quitMessage() == null ? ""
                : PlainTextComponentSerializer.plainText().serialize(event.quitMessage()));
        core.abilities().dispatchScriptEvent(Triggers.PLAYER_QUIT, player, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!used(Triggers.PLAYER_MOVE)) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ() && from.getWorld() == to.getWorld()) {
            return;
        }
        Player player = event.getPlayer();
        Map<String, Object> variables = basicVariables(null, 0.0, "player_move", to);
        variables.put("from", from);
        variables.put("to", to);
        variables.put("world", to.getWorld() == null ? "" : to.getWorld().getName());
        core.abilities().dispatchScriptEvent(Triggers.PLAYER_MOVE, player, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (!used(Triggers.PLAYER_CHAT)) return;
        Player player = event.getPlayer();
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        // Async chat event: hop to the main thread before executing scripts.
        Bukkit.getScheduler().runTask(core.plugin(), () -> {
            if (!player.isOnline()) return;
            Map<String, Object> variables = basicVariables(null, 0.0, "player_chat", player.getLocation());
            variables.put("message", message);
            variables.put("chat_message", message);
            core.abilities().dispatchScriptEvent(Triggers.PLAYER_CHAT, player, null, variables);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        if (!used(Triggers.PLAYER_DROP_ITEM)) return;
        Player player = event.getPlayer();
        Map<String, Object> variables = basicVariables(event.getItemDrop(), 0.0, "player_drop_item",
                event.getItemDrop().getLocation());
        core.abilities().dispatchScriptEvent(Triggers.PLAYER_DROP_ITEM, player, event.getItemDrop(), variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!used(Triggers.PLAYER_PICKUP_ITEM)) return;
        Map<String, Object> variables = basicVariables(event.getItem(), 0.0, "player_pickup_item",
                player.getLocation());
        variables.put("item", event.getItem().getItemStack());
        core.abilities().dispatchScriptEvent(Triggers.PLAYER_PICKUP_ITEM, player, event.getItem(), variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!used(Triggers.INVENTORY_CLICK)) return;
        Map<String, Object> variables = basicVariables(null, 0.0, "inventory_click", player.getLocation());
        variables.put("slot", (double) event.getRawSlot());
        variables.put("click_type", event.getClick().name());
        variables.put("inventory_type", event.getView().getTopInventory().getType().name());
        variables.put("current_item", event.getCurrentItem());
        variables.put("cursor_item", event.getCursor());
        core.abilities().dispatchScriptEvent(Triggers.INVENTORY_CLICK, player, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!used(Triggers.INVENTORY_OPEN)) return;
        Map<String, Object> variables = basicVariables(null, 0.0, "inventory_open", player.getLocation());
        variables.put("inventory_type", event.getInventory().getType().name());
        core.abilities().dispatchScriptEvent(Triggers.INVENTORY_OPEN, player, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitySpawn(EntitySpawnEvent event) {
        if (!used(Triggers.ENTITY_SPAWN)) return;
        Entity entity = event.getEntity();
        Map<String, Object> variables = basicVariables(entity, 0.0, "entity_spawn", entity.getLocation());
        variables.put("entity_type", entity.getType().name());
        core.abilities().dispatchScriptEvent(Triggers.ENTITY_SPAWN,
                entity instanceof Player p ? p : null, entity, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWeatherChange(WeatherChangeEvent event) {
        if (!used(Triggers.WEATHER_CHANGE)) return;
        World world = event.getWorld();
        Map<String, Object> variables = basicVariables(null, 0.0, "weather_change", world.getSpawnLocation());
        variables.put("world", world.getName());
        variables.put("weather", event.toWeatherState() ? (world.isThundering() ? "thunder" : "rain") : "clear");
        variables.put("state", event.toWeatherState() ? "rain" : "clear");
        core.abilities().dispatchScriptEvent(Triggers.WEATHER_CHANGE, null, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTimeSkip(TimeSkipEvent event) {
        if (!used(Triggers.TIME_CHANGE)) return;
        World world = event.getWorld();
        Map<String, Object> variables = basicVariables(null, 0.0, "time_change", world.getSpawnLocation());
        variables.put("world", world.getName());
        variables.put("time", (double) (world.getTime() + event.getSkipAmount()));
        variables.put("skip", (double) event.getSkipAmount());
        variables.put("reason", event.getSkipReason().name());
        core.abilities().dispatchScriptEvent(Triggers.TIME_CHANGE, null, null, variables);
    }

    /** Cheap "is any YAML script listening?" check before building event payloads. */
    private boolean used(String... triggers) {
        for (String trigger : triggers) {
            if (core.abilities().hasScriptEvent(trigger)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Object> basicVariables(Entity entity, double damage, String cause, Location location) {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("entity", entity);
        variables.put("damage", damage);
        variables.put("cause", cause);
        variables.put("location", location);
        return variables;
    }

    private static Map<String, Object> blockVariables(Player player, String blockType,
                                                      Location location, String cause) {
        Map<String, Object> variables = basicVariables(null, 0.0, cause, location);
        variables.put("block_type", blockType);
        return variables;
    }

    private static String resolveClick(Player player, Action action) {
        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            return player.isSneaking() ? Triggers.ITEM_SNEAK_RIGHT_CLICK : Triggers.ITEM_RIGHT_CLICK;
        }
        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            return player.isSneaking() ? Triggers.ITEM_SNEAK_LEFT_CLICK : Triggers.ITEM_LEFT_CLICK;
        }
        return null;
    }
}
