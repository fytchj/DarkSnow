package io.fytchj.darksnow.core.actions;

import io.fytchj.darksnow.core.DarkSnowCore;
import io.fytchj.darksnow.core.glyphs.GlyphRegistry;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Executes Oraxen-style action lists used by GUIs, furniture and blocks.
 *
 * <p>Supported tags: {@code [console]}, {@code [player]}, {@code [message]},
 * {@code [actionbar]}, {@code [title]}, {@code [open]}, {@code [close]},
 * {@code [give]}, {@code [sound]}.</p>
 */
public final class ActionExecutor {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final Plugin plugin;
    private final DarkSnowCore core;

    public ActionExecutor(Plugin plugin, DarkSnowCore core) {
        this.plugin = plugin;
        this.core = core;
    }

    public void run(Player player, List<String> actions) {
        if (player == null || actions == null || actions.isEmpty()) {
            return;
        }
        for (String line : actions) {
            if (line == null) {
                continue;
            }
            String raw = line.trim();
            if (raw.isEmpty()) {
                continue;
            }
            String tag = "";
            String body = raw;
            if (raw.startsWith("[") && raw.indexOf(']') > 1) {
                int end = raw.indexOf(']');
                tag = raw.substring(1, end).trim().toLowerCase(Locale.ROOT);
                body = raw.substring(end + 1).trim();
            }
            try {
                execute(player, tag, body);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Action failed '" + line + "': " + exception.getMessage());
            }
        }
    }

    private void execute(Player player, String tag, String body) {
        switch (tag) {
            case "console", "command" -> {
                String command = stripSlash(process(player, body));
                if (!command.isEmpty()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
                }
            }
            case "player" -> {
                String command = stripSlash(process(player, body));
                if (!command.isEmpty()) {
                    player.performCommand(command);
                }
            }
            case "message", "msg" -> player.sendMessage(MINI_MESSAGE.deserialize(process(player, body)));
            case "actionbar" -> player.sendActionBar(MINI_MESSAGE.deserialize(process(player, body)));
            case "title" -> {
                String[] parts = body.split("\\|", 2);
                Component title = MINI_MESSAGE.deserialize(process(player, parts[0].trim()));
                Component subtitle = parts.length > 1
                        ? MINI_MESSAGE.deserialize(process(player, parts[1].trim()))
                        : Component.empty();
                player.showTitle(Title.title(title, subtitle));
            }
            case "open" -> {
                String guiId = process(player, body).trim().toLowerCase(Locale.ROOT);
                plugin.getServer().getScheduler().runTask(plugin, () -> core.guis().open(player, guiId));
            }
            case "close" -> player.closeInventory();
            case "give" -> {
                String[] parts = process(player, body).trim().split("\\s+");
                if (parts.length == 0 || parts[0].isBlank()) {
                    return;
                }
                int amount = 1;
                if (parts.length > 1) {
                    try {
                        amount = Math.max(1, Integer.parseInt(parts[1]));
                    } catch (NumberFormatException ignored) {
                        // Keep amount 1.
                    }
                }
                core.giveItems(player, parts[0], amount);
            }
            case "sound" -> {
                String[] parts = process(player, body).trim().split("\\s+");
                if (parts.length == 0 || parts[0].isBlank()) {
                    return;
                }
                Sound sound = resolveSound(parts[0]);
                if (sound == null) {
                    plugin.getLogger().warning("Unknown sound '" + parts[0] + "'");
                    return;
                }
                float volume = parts.length > 1 ? parseFloat(parts[1], 1.0f) : 1.0f;
                float pitch = parts.length > 2 ? parseFloat(parts[2], 1.0f) : 1.0f;
                player.playSound(player.getLocation(), sound, volume, pitch);
            }
            default -> plugin.getLogger().warning("Unknown action tag '[" + tag + "]'");
        }
    }

    private String process(Player player, String text) {
        if (text == null) {
            return "";
        }
        String result = text.replace("%player%", player.getName());
        if (core.papi() != null) {
            result = core.papi().resolve(player, result);
        }
        return GlyphRegistry.apply(result);
    }

    private static String stripSlash(String command) {
        String result = command.trim();
        while (result.startsWith("/")) {
            result = result.substring(1);
        }
        return result;
    }

    private static float parseFloat(String raw, float fallback) {
        try {
            return Float.parseFloat(raw);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private static Sound resolveSound(String raw) {
        String id = raw.trim().toLowerCase(Locale.ROOT);
        if (!id.contains(":")) {
            id = "minecraft:" + id;
        }
        NamespacedKey key = NamespacedKey.fromString(id);
        if (key == null) {
            return null;
        }
        return Registry.SOUNDS.get(key);
    }
}
