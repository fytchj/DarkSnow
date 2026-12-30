package io.fytchj.darksnow.core.hooks;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Soft PlaceholderAPI hook.
 *
 * <p>Uses reflection so DarkSnow has no compile-time or runtime hard dependency
 * on PlaceholderAPI. Placeholders are resolved per player.</p>
 */
public final class PapiHook {

    private Plugin plugin;
    private Method setPlaceholders;
    private boolean available;

    public void enable(Plugin plugin) {
        this.plugin = plugin;
        if (available) {
            return;
        }
        if (!plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return;
        }
        try {
            Class<?> api = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            setPlaceholders = api.getMethod("setPlaceholders", OfflinePlayer.class, String.class);
            available = true;
            plugin.getLogger().info("Hooked into PlaceholderAPI");
        } catch (ReflectiveOperationException exception) {
            plugin.getLogger().warning("PlaceholderAPI is present but its API is unavailable: "
                    + exception.getMessage());
        }
    }

    public boolean available() {
        return available;
    }

    /**
     * Resolves {@code %placeholder%} values for the player.
     */
    public String resolve(Player player, String text) {
        if (!available || player == null || text == null || text.indexOf('%') < 0) {
            return text;
        }
        try {
            return (String) setPlaceholders.invoke(null, player, text);
        } catch (ReflectiveOperationException exception) {
            if (plugin != null) {
                plugin.getLogger().fine("PlaceholderAPI resolution failed: " + exception.getMessage());
            }
            return text;
        }
    }

    /**
     * Resolves string values in a placeholder map, leaving other types intact.
     */
    public Map<String, Object> resolveMap(Player player, Map<String, Object> placeholders) {
        if (!available || player == null || placeholders.isEmpty()) {
            return placeholders;
        }
        Map<String, Object> resolved = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : placeholders.entrySet()) {
            Object value = entry.getValue();
            resolved.put(entry.getKey(), value instanceof String text ? resolve(player, text) : value);
        }
        return resolved;
    }
}