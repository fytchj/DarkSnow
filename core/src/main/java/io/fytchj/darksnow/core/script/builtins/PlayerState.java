package io.fytchj.darksnow.core.script.builtins;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Per-player persistent script state stored in player persistent data.
 * Supports optional expiry timestamps.
 */
public final class PlayerState {

    private PlayerState() {
    }

    public static Object get(Player player, String scriptName, String key, Object defaultValue) {
        PersistentDataContainer container = container(player);
        NamespacedKey namespacedKey = StateCodec.key(scriptName, key);
        String stored = container.get(namespacedKey, PersistentDataType.STRING);
        if (stored == null) {
            return defaultValue;
        }
        if (expired(container, scriptName, key)) {
            remove(player, scriptName, key);
            return defaultValue;
        }
        return StateCodec.decode(stored);
    }

    public static boolean has(Player player, String scriptName, String key) {
        PersistentDataContainer container = container(player);
        NamespacedKey namespacedKey = StateCodec.key(scriptName, key);
        if (!container.has(namespacedKey, PersistentDataType.STRING)) {
            return false;
        }
        if (expired(container, scriptName, key)) {
            remove(player, scriptName, key);
            return false;
        }
        return true;
    }

    public static void set(Player player, String scriptName, String key, Object value) {
        set(player, scriptName, key, value, 0L);
    }

    /**
     * @param expiresAtMillis absolute epoch milliseconds, or {@code <= 0} for no expiry.
     */
    public static void set(Player player, String scriptName, String key, Object value, long expiresAtMillis) {
        PersistentDataContainer container = container(player);
        NamespacedKey namespacedKey = StateCodec.key(scriptName, key);
        NamespacedKey expiry = StateCodec.expiryKey(scriptName, key);
        if (value == null) {
            container.remove(namespacedKey);
            container.remove(expiry);
            return;
        }
        container.set(namespacedKey, PersistentDataType.STRING, StateCodec.encode(value));
        if (expiresAtMillis > 0L) {
            container.set(expiry, PersistentDataType.LONG, expiresAtMillis);
        } else {
            container.remove(expiry);
        }
    }

    public static void remove(Player player, String scriptName, String key) {
        PersistentDataContainer container = container(player);
        container.remove(StateCodec.key(scriptName, key));
        container.remove(StateCodec.expiryKey(scriptName, key));
    }

    private static boolean expired(PersistentDataContainer container, String scriptName, String key) {
        Long expiresAt = container.get(StateCodec.expiryKey(scriptName, key), PersistentDataType.LONG);
        return expiresAt != null && System.currentTimeMillis() >= expiresAt;
    }

    private static PersistentDataContainer container(Player player) {
        return player.getPersistentDataContainer();
    }
}
