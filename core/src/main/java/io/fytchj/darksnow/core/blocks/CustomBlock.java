package io.fytchj.darksnow.core.blocks;

import java.util.List;
import org.bukkit.NamespacedKey;

/**
 * Immutable custom block definition loaded from {@code blocks/*.yml}.
 *
 * @param stateIndex note-block state index assigned to this block (0..399)
 * @param stateKey   vanilla note-block blockstate variant key
 */
public record CustomBlock(
        String id,
        String displayName,
        List<String> lore,
        double hardness,
        String drop,
        int dropAmount,
        NamespacedKey itemModel,
        NamespacedKey model,
        int stateIndex,
        String stateKey,
        List<String> actions
) {

    public CustomBlock {
        lore = List.copyOf(lore);
        actions = List.copyOf(actions);
    }
}
