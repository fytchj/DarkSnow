package io.fytchj.darksnow.core.abilities;

import io.fytchj.darksnow.core.DarkSnowCore;
import io.fytchj.darksnow.core.script.Triggers;
import io.fytchj.darksnow.core.script.builtins.ScriptDamage;
import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.entity.ArmorStand;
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
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;

/**
 * Translates Bukkit events into DarkScript ability triggers.
 */
public final class AbilityListener implements Listener {

    private final DarkSnowCore core;

    public AbilityListener(DarkSnowCore core) {
        this.core = core;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || core.items().idOf(item) == null) {
            return;
        }
        Player player = event.getPlayer();
        String trigger = resolveClickTrigger(player, event.getAction());
        if (trigger == null) {
            return;
        }
        Entity target = rayTarget(player, 8.0);
        Map<String, Object> variables = baseVariables(target, "interact");
        if (event.getClickedBlock() != null) {
            variables.put("location", event.getClickedBlock().getLocation().add(0.5, 0.5, 0.5));
        }
        core.abilities().trigger(player, item, trigger, target, variables);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (core.items().idOf(item) == null) {
            return;
        }
        Entity target = event.getRightClicked();
        String trigger = player.isSneaking()
                ? Triggers.ITEM_SNEAK_RIGHT_CLICK
                : Triggers.ITEM_RIGHT_CLICK;
        Map<String, Object> variables = baseVariables(target, "interact");
        variables.put("location", target.getLocation());
        core.abilities().trigger(player, item, trigger, target, variables);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (ScriptDamage.isActive()) {
            return;
        }
        Entity victim = event.getEntity();
        Entity damager = event.getDamager();

        if (damager instanceof Player attacker) {
            ItemStack item = attacker.getInventory().getItemInMainHand();
            if (core.items().idOf(item) != null) {
                Map<String, Object> variables = new LinkedHashMap<>();
                variables.put("entity", victim);
                variables.put("damager", attacker);
                variables.put("damage", event.getFinalDamage());
                variables.put("cause", event.getCause().name());
                variables.put("location", victim.getLocation());
                core.abilities().trigger(attacker, item, Triggers.ITEM_HIT_ENTITY, victim, variables);
                core.abilities().trigger(attacker, item, Triggers.PLAYER_ATTACK, victim, variables);
            }
        }

        if (victim instanceof Player defender) {
            ItemStack item = defender.getInventory().getItemInMainHand();
            if (core.items().idOf(item) != null) {
                Map<String, Object> variables = new LinkedHashMap<>();
                variables.put("entity", damager);
                variables.put("damager", damager);
                variables.put("damage", event.getFinalDamage());
                variables.put("cause", event.getCause().name());
                variables.put("location", defender.getLocation());
                core.abilities().trigger(defender, item, Triggers.PLAYER_DAMAGED, damager, variables);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) {
            return;
        }
        ItemStack item = killer.getInventory().getItemInMainHand();
        if (core.items().idOf(item) == null) {
            return;
        }
        Entity victim = event.getEntity();
        Map<String, Object> variables = baseVariables(victim, "kill");
        variables.put("location", victim.getLocation());
        core.abilities().trigger(killer, item, Triggers.PLAYER_KILL, victim, variables);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getMainHandItem();
        if (item == null || core.items().idOf(item) == null) {
            return;
        }
        String trigger = player.isSneaking()
                ? Triggers.PLAYER_SNEAK_SWAP_HAND
                : Triggers.PLAYER_SWAP_HAND;
        Entity target = rayTarget(player, 8.0);
        Map<String, Object> variables = baseVariables(target, "swap");
        variables.put("location", player.getLocation());
        if (core.abilities().trigger(player, item, trigger, target, variables)) {
            // The item has a swap-hand ability: keep the sword in the main hand.
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        core.abilities().clearCooldowns(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (core.items().idOf(item) == null) {
            return;
        }
        Entity target = rayTarget(player, 8.0);
        Map<String, Object> variables = baseVariables(target, "sneak");
        variables.put("location", player.getLocation());
        core.abilities().trigger(player, item, Triggers.PLAYER_SNEAK, target, variables);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onJump(PlayerJumpEvent event) {
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (core.items().idOf(item) == null) {
            return;
        }
        Entity target = rayTarget(player, 8.0);
        Map<String, Object> variables = baseVariables(target, "jump");
        variables.put("location", player.getLocation());
        core.abilities().trigger(player, item, Triggers.PLAYER_JUMP, target, variables);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        if (core.items().idOf(item) == null) {
            return;
        }
        Player player = event.getPlayer();
        Map<String, Object> variables = baseVariables(null, "consume");
        variables.put("location", player.getLocation());
        core.abilities().trigger(player, item, Triggers.PLAYER_CONSUME, null, variables);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        ItemStack item = event.getItem();
        if (core.items().idOf(item) == null) {
            return;
        }
        Player player = event.getPlayer();
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("entity", null);
        variables.put("damage", (double) event.getDamage());
        variables.put("cause", "item_damage");
        variables.put("location", player.getLocation());
        core.abilities().trigger(player, item, Triggers.ITEM_DAMAGE, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemBreak(PlayerItemBreakEvent event) {
        ItemStack item = event.getBrokenItem();
        if (core.items().idOf(item) == null) {
            return;
        }
        Player player = event.getPlayer();
        Map<String, Object> variables = baseVariables(null, "item_break");
        variables.put("location", player.getLocation());
        core.abilities().trigger(player, item, Triggers.ITEM_BREAK, null, variables);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (ScriptDamage.isActive()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (core.items().idOf(item) == null) {
            return;
        }
        Map<String, Object> variables = baseVariables(null, "block_break");
        variables.put("location", event.getBlock().getLocation().add(0.5, 0.5, 0.5));
        variables.put("block_type", event.getBlock().getType().name());
        core.abilities().trigger(player, item, Triggers.BLOCK_BREAK, null, variables);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (ScriptDamage.isActive()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (core.items().idOf(item) == null) {
            return;
        }
        Map<String, Object> variables = baseVariables(null, "block_place");
        variables.put("location", event.getBlock().getLocation().add(0.5, 0.5, 0.5));
        variables.put("block_type", event.getBlock().getType().name());
        core.abilities().trigger(player, item, Triggers.BLOCK_PLACE, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (core.items().idOf(item) == null) {
            return;
        }
        Map<String, Object> variables = baseVariables(null, "player_death");
        variables.put("location", player.getLocation());
        core.abilities().trigger(player, item, Triggers.PLAYER_DEATH, null, variables);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (core.items().idOf(item) == null) {
            return;
        }
        Map<String, Object> variables = baseVariables(null, "player_respawn");
        variables.put("location", event.getRespawnLocation());
        core.abilities().trigger(player, item, Triggers.PLAYER_RESPAWN, null, variables);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        if (!(projectile.getShooter() instanceof Player player)) {
            return;
        }
        ItemStack item = player.getInventory().getItemInMainHand();
        if (core.items().idOf(item) == null) {
            return;
        }
        Entity target = event.getHitEntity();
        Map<String, Object> variables = baseVariables(target, "projectile");
        if (target != null) {
            variables.put("location", target.getLocation());
        } else if (event.getHitBlock() != null) {
            variables.put("location", event.getHitBlock().getLocation().add(0.5, 0.5, 0.5));
            variables.put("block_type", event.getHitBlock().getType().name());
        } else {
            variables.put("location", projectile.getLocation());
        }
        core.abilities().trigger(player, item, Triggers.PROJECTILE_HIT, target, variables);
    }

    private static String resolveClickTrigger(Player player, Action action) {
        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            return player.isSneaking() ? Triggers.ITEM_SNEAK_RIGHT_CLICK : Triggers.ITEM_RIGHT_CLICK;
        }
        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            return player.isSneaking() ? Triggers.ITEM_SNEAK_LEFT_CLICK : Triggers.ITEM_LEFT_CLICK;
        }
        return null;
    }

    private Entity rayTarget(Player player, double range) {
        RayTraceResult entityHit = player.getWorld().rayTraceEntities(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                range,
                0.35,
                entity -> entity != player
                        && entity instanceof LivingEntity
                        && !(entity instanceof ArmorStand)
        );
        if (entityHit == null || entityHit.getHitEntity() == null) {
            return null;
        }
        RayTraceResult blockHit = player.getWorld().rayTraceBlocks(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                range
        );
        if (blockHit != null && blockHit.getHitPosition().distanceSquared(player.getEyeLocation().toVector())
                < entityHit.getHitPosition().distanceSquared(player.getEyeLocation().toVector())) {
            return null;
        }
        return entityHit.getHitEntity();
    }

    private static Map<String, Object> baseVariables(Entity target, String cause) {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("entity", target);
        variables.put("damage", 0.0);
        variables.put("cause", cause);
        return variables;
    }
}