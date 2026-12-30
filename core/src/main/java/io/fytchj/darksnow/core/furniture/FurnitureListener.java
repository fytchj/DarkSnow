package io.fytchj.darksnow.core.furniture;

import io.fytchj.darksnow.core.DarkSnowCore;
import io.fytchj.darksnow.core.items.ItemKeys;
import java.util.Locale;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * Places, opens, seats and removes display-based furniture.
 */
public final class FurnitureListener implements Listener {

    private static final NamespacedKey SEAT_KEY = new NamespacedKey(ItemKeys.NAMESPACE, "furniture_seat");

    private final DarkSnowCore core;

    public FurnitureListener(DarkSnowCore core) {
        this.core = core;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }
        if (event.isCancelled()) {
            return;
        }
        if (event.getHand() == EquipmentSlot.OFF_HAND
                && !event.getPlayer().getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }
        ItemStack item = event.getItem();
        String furnitureId = ItemKeys.furnitureIdOf(item);
        if (furnitureId == null) {
            return;
        }
        FurnitureDefinition definition = core.furniture().get(furnitureId).orElse(null);
        if (definition == null) {
            event.setCancelled(true);
            return;
        }
        org.bukkit.block.Block target = event.getClickedBlock().getRelative(event.getBlockFace());
        if (!target.getType().isAir()) {
            return;
        }
        event.setCancelled(true);

        Player player = event.getPlayer();
        Location location = target.getLocation().add(0.5, 0.0, 0.5);
        float yaw = Math.round(player.getLocation().getYaw() / 45.0f) * 45.0f;
        location.setYaw(yaw);
        location.setPitch(0.0f);

        Interaction interaction = null;
        ItemDisplay display = null;
        try {
            interaction = location.getWorld().spawn(location, Interaction.class);
            interaction.setInteractionWidth(definition.hitboxWidth());
            interaction.setInteractionHeight(definition.hitboxHeight());
            interaction.setResponsive(true);
            interaction.setPersistent(true);
            interaction.getPersistentDataContainer().set(
                    ItemKeys.FURNITURE_ID, PersistentDataType.STRING, definition.id());

            display = location.getWorld().spawn(location, ItemDisplay.class);
            display.setItemStack(core.furniture().create(definition.id(), player));
            display.setItemDisplayTransform(parseTransform(definition.transform()));
            display.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
            display.setRotation(yaw, 0.0f);
            display.setPersistent(true);
            display.getPersistentDataContainer().set(
                    ItemKeys.FURNITURE_ID, PersistentDataType.STRING, definition.id());
            interaction.addPassenger(display);

            if (player.getGameMode() != GameMode.CREATIVE) {
                consumeHandItem(event, player, item);
            }
        } catch (RuntimeException exception) {
            core.plugin().getLogger().warning("Could not place furniture '" + definition.id() + "': "
                    + exception.getMessage());
            if (display != null) {
                display.remove();
            }
            if (interaction != null) {
                interaction.remove();
            }
        }
    }

    private static void consumeHandItem(PlayerInteractEvent event, Player player, ItemStack item) {
        ItemStack remaining = item.clone();
        remaining.setAmount(item.getAmount() - 1);
        if (remaining.getAmount() <= 0) {
            remaining = null;
        }
        if (event.getHand() == EquipmentSlot.OFF_HAND) {
            player.getInventory().setItemInOffHand(remaining);
        } else {
            player.getInventory().setItemInMainHand(remaining);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Entity clicked = event.getRightClicked();
        if (!(clicked instanceof Interaction interaction)) {
            return;
        }
        String furnitureId = core.furniture().idOf(interaction);
        if (furnitureId == null) {
            return;
        }
        if (event.getHand() == EquipmentSlot.OFF_HAND
                && !event.getPlayer().getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        FurnitureDefinition definition = core.furniture().get(furnitureId).orElse(null);
        if (player.isSneaking()) {
            removeFurniture(interaction, player, true);
            return;
        }
        if (definition == null) {
            removeFurniture(interaction, player, false);
            return;
        }
        if (definition.gui() != null && core.guis().exists(definition.gui())) {
            core.guis().open(player, definition.gui());
        }
        if (!definition.actions().isEmpty()) {
            core.actions().run(player, definition.actions());
        }
        if (definition.sit() && !player.isInsideVehicle()) {
            seat(player, interaction, definition);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        Entity entity = event.getEntity();
        boolean furniture = core.furniture().idOf(entity) != null;
        boolean seat = entity.getPersistentDataContainer().has(SEAT_KEY, PersistentDataType.BYTE);
        if (!furniture && !seat) {
            return;
        }
        event.setCancelled(true);
        if (seat || !(event instanceof EntityDamageByEntityEvent byEntity)
                || !(byEntity.getDamager() instanceof Player player)) {
            return;
        }
        Interaction interaction = entity instanceof Interaction current
                ? current
                : entity.getVehicle() instanceof Interaction vehicle ? vehicle : null;
        if (interaction != null) {
            removeFurniture(interaction, player, true);
        }
    }

    @EventHandler
    public void onManipulate(PlayerArmorStandManipulateEvent event) {
        if (event.getRightClicked().getPersistentDataContainer()
                .has(SEAT_KEY, PersistentDataType.BYTE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDismount(EntityDismountEvent event) {
        Entity dismounted = event.getDismounted();
        if (!dismounted.getPersistentDataContainer().has(SEAT_KEY, PersistentDataType.BYTE)) {
            return;
        }
        core.plugin().getServer().getScheduler().runTask(core.plugin(), () -> {
            if (dismounted.isValid()) {
                dismounted.remove();
            }
        });
    }

    private void seat(Player player, Interaction interaction, FurnitureDefinition definition) {
        Location seatLocation = interaction.getLocation().clone().add(0.0, definition.seatHeight(), 0.0);
        ArmorStand seat = seatLocation.getWorld().spawn(seatLocation, ArmorStand.class, stand -> {
            stand.setMarker(true);
            stand.setInvisible(true);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.setBasePlate(false);
            stand.setPersistent(false);
            stand.getPersistentDataContainer().set(SEAT_KEY, PersistentDataType.BYTE, (byte) 1);
        });
        seat.addPassenger(player);
    }

    private void removeFurniture(Interaction interaction, Player player, boolean drop) {
        String furnitureId = core.furniture().idOf(interaction);
        Location location = interaction.getLocation().clone();
        for (Entity passenger : interaction.getPassengers()) {
            passenger.remove();
        }
        interaction.remove();
        if (!drop || furnitureId == null || player == null
                || player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        try {
            ItemStack item = core.furniture().create(furnitureId, player);
            location.getWorld().dropItemNaturally(location.add(0.0, 0.3, 0.0), item);
        } catch (RuntimeException exception) {
            core.plugin().getLogger().warning("Furniture '" + furnitureId
                    + "' dropped without item: " + exception.getMessage());
        }
    }

    private static ItemDisplay.ItemDisplayTransform parseTransform(String raw) {
        if (raw == null || raw.isBlank()) {
            return ItemDisplay.ItemDisplayTransform.FIXED;
        }
        try {
            return ItemDisplay.ItemDisplayTransform.valueOf(
                    raw.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException exception) {
            return ItemDisplay.ItemDisplayTransform.FIXED;
        }
    }
}
