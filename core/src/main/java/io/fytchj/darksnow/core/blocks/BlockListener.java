package io.fytchj.darksnow.core.blocks;

import io.fytchj.darksnow.core.DarkSnowCore;
import io.fytchj.darksnow.core.items.ItemKeys;
import java.util.List;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Handles placement, breaking, interaction and protection of custom blocks.
 */
public final class BlockListener implements Listener {

    private final DarkSnowCore core;

    public BlockListener(DarkSnowCore core) {
        this.core = core;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlace(BlockPlaceEvent event) {
        if (event.isCancelled()) {
            return;
        }
        String blockId = ItemKeys.blockIdOf(event.getItemInHand());
        if (blockId == null) {
            return;
        }
        CustomBlock definition = core.blocks().get(blockId).orElse(null);
        if (definition == null) {
            event.setCancelled(true);
            return;
        }
        core.blocks().place(event.getBlockPlaced(), definition);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        String blockId = core.blocks().idAt(block);
        if (blockId == null) {
            return;
        }
        CustomBlock definition = core.blocks().get(blockId).orElse(null);
        event.setDropItems(false);
        core.blocks().removeAt(block);
        if (definition == null) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        ItemStack drop = dropFor(definition, player);
        if (drop != null) {
            block.getWorld().dropItemNaturally(
                    block.getLocation().add(0.5, 0.5, 0.5), drop);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.getHand() == EquipmentSlot.OFF_HAND
                && !event.getPlayer().getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }
        Block block = event.getClickedBlock();
        String blockId = core.blocks().idAt(block);
        if (blockId == null) {
            return;
        }
        // Let players place custom block/furniture items against a custom block.
        ItemStack held = event.getItem();
        if (held != null && (ItemKeys.blockIdOf(held) != null || ItemKeys.furnitureIdOf(held) != null)) {
            return;
        }
        event.setCancelled(true);
        CustomBlock definition = core.blocks().get(blockId).orElse(null);
        if (definition != null && !definition.actions().isEmpty()) {
            core.actions().run(event.getPlayer(), definition.actions());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPhysics(BlockPhysicsEvent event) {
        if (core.blocks().definitionAt(event.getBlock()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (touchesCustomBlock(event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (touchesCustomBlock(event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    private boolean touchesCustomBlock(List<Block> blocks) {
        for (Block block : blocks) {
            if (core.blocks().definitionAt(block) != null) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (core.blocks().definitionAt(event.getBlock()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> core.blocks().definitionAt(block) != null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> core.blocks().definitionAt(block) != null);
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        core.blocks().resync(event.getChunk());
    }

    private ItemStack dropFor(CustomBlock definition, Player player) {
        String drop = definition.drop();
        if ("none".equalsIgnoreCase(drop)) {
            return null;
        }
        String dropId = "self".equalsIgnoreCase(drop) ? definition.id() : drop;
        try {
            ItemStack stack = core.createAnyItem(dropId, player);
            stack.setAmount(Math.max(1, Math.min(64, definition.dropAmount())));
            return stack;
        } catch (RuntimeException exception) {
            core.plugin().getLogger().warning("Block '" + definition.id()
                    + "': unknown drop '" + drop + "', dropping the block itself");
            ItemStack fallback = core.blocks().create(definition.id(), player);
            fallback.setAmount(Math.max(1, Math.min(64, definition.dropAmount())));
            return fallback;
        }
    }
}
