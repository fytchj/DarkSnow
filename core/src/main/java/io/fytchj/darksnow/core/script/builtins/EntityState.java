package io.fytchj.darksnow.core.script.builtins;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Per-entity script state stored in entity persistent data. Disappears with the
 * entity, so it is suitable for per-target limits such as "souls taken".
 * Supports optional expiry timestamps.
 */
public final class EntityState {

    private EntityState() {
    }

    public static Object get(Entity entity, String scriptName, String key, Object defaultValue) {
        PersistentDataContainer container = container(entity);
        NamespacedKey namespacedKey = StateCodec.key(scriptName, key);
        String stored = container.get(namespacedKey, PersistentDataType.STRING);
        if (stored == null) {
            return defaultValue;
        }
        if (expired(container, scriptName, key)) {
            remove(entity, scriptName, key);
            return defaultValue;
        }
        return StateCodec.decode(stored);
    }

    public static boolean has(Entity entity, String scriptName, String key) {
        PersistentDataContainer container = container(entity);
        NamespacedKey namespacedKey = StateCodec.key(scriptName, key);
        if (!container.has(namespacedKey, PersistentDataType.STRING)) {
            return false;
        }
        if (expired(container, scriptName, key)) {
            remove(entity, scriptName, key);
            return false;
        }
        return true;
    }

    public static void set(Entity entity, String scriptName, String key, Object value) {
        set(entity, scriptName, key, value, 0L);
    }

    public static void set(Entity entity, String scriptName, String key, Object value, long expiresAtMillis) {
        PersistentDataContainer container = container(entity);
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

    public static void remove(Entity entity, String scriptName, String key) {
        PersistentDataContainer container = container(entity);
        container.remove(StateCodec.key(scriptName, key));
        container.remove(StateCodec.expiryKey(scriptName, key));
    }

    private static boolean expired(PersistentDataContainer container, String scriptName, String key) {
        Long expiresAt = container.get(StateCodec.expiryKey(scriptName, key), PersistentDataType.LONG);
        return expiresAt != null && System.currentTimeMillis() >= expiresAt;
    }

    private static PersistentDataContainer container(Entity entity) {
        return entity.getPersistentDataContainer();
    }
}
