package io.fytchj.darksnow.core.script.builtins;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * In-memory server-wide script state ({@code flag server} /
 * {@code global_state_*}) with optional expiry and persistence to
 * {@code plugins/DarkSnow/cache/global_state.yml}.
 */
public final class GlobalState {

    private record Entry(Object value, long expiresAtMillis) {
        boolean expired(long now) {
            return expiresAtMillis > 0L && now >= expiresAtMillis;
        }
    }

    private final Plugin plugin;
    private final Path file;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private boolean dirty;

    public GlobalState(Plugin plugin) {
        this.plugin = plugin;
        Path cacheFile = plugin.getDataFolder().toPath().resolve("cache").resolve("global_state.yml");
        Path legacyFile = plugin.getDataFolder().toPath().resolve("data").resolve("global_state.yml");
        if (!Files.isRegularFile(cacheFile) && Files.isRegularFile(legacyFile)) {
            try {
                Files.createDirectories(cacheFile.getParent());
                Files.move(legacyFile, cacheFile);
            } catch (IOException exception) {
                plugin.getLogger().warning("Cannot migrate global_state.yml to cache/: " + exception.getMessage());
            }
        }
        this.file = cacheFile;
        load();
    }

    public synchronized Object get(String key, Object defaultValue) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return defaultValue;
        }
        if (entry.expired(System.currentTimeMillis())) {
            entries.remove(key);
            dirty = true;
            saveQuietly();
            return defaultValue;
        }
        return entry.value();
    }

    public synchronized boolean has(String key) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return false;
        }
        if (entry.expired(System.currentTimeMillis())) {
            entries.remove(key);
            dirty = true;
            saveQuietly();
            return false;
        }
        return true;
    }

    /**
     * @param ttlSeconds seconds until expiry; {@code <= 0} means no expiry
     */
    public synchronized void set(String key, Object value, double ttlSeconds) {
        if (value == null) {
            remove(key);
            return;
        }
        long expiresAt = ttlSeconds > 0.0
                ? System.currentTimeMillis() + (long) Math.ceil(ttlSeconds * 1000.0)
                : 0L;
        entries.put(key, new Entry(value, expiresAt));
        dirty = true;
        saveQuietly();
    }

    public synchronized void set(String key, Object value) {
        set(key, value, 0.0);
    }

    public synchronized double add(String key, double delta, double ttlSeconds) {
        Object current = get(key, 0.0);
        double value = io.fytchj.darksnow.core.script.runtime.Values.asDouble(current) + delta;
        set(key, value, ttlSeconds);
        return value;
    }

    public synchronized boolean remove(String key) {
        Entry removed = entries.remove(key);
        if (removed != null) {
            dirty = true;
            saveQuietly();
            return true;
        }
        return false;
    }

    public synchronized List<String> keys() {
        purgeExpired();
        return new ArrayList<>(entries.keySet());
    }

    public synchronized void clear() {
        entries.clear();
        dirty = true;
        saveQuietly();
    }

    public synchronized void save() {
        if (!dirty) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            YamlConfiguration yaml = new YamlConfiguration();
            for (Map.Entry<String, Entry> mapEntry : entries.entrySet()) {
                Entry entry = mapEntry.getValue();
                String base = "state." + escapePath(mapEntry.getKey());
                yaml.set(base + ".value", StateCodec.encode(entry.value()));
                if (entry.expiresAtMillis() > 0L) {
                    yaml.set(base + ".expires", entry.expiresAtMillis());
                }
            }
            Files.writeString(file, yaml.saveToString(), StandardCharsets.UTF_8);
            dirty = false;
        } catch (IOException exception) {
            plugin.getLogger().log(Level.WARNING, "Cannot save global script state: " + exception.getMessage(), exception);
        }
    }

    private void saveQuietly() {
        save();
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(reader);
            org.bukkit.configuration.ConfigurationSection state = yaml.getConfigurationSection("state");
            if (state == null) {
                return;
            }
            for (String key : state.getKeys(false)) {
                String base = "state." + key;
                String encoded = yaml.getString(base + ".value");
                if (encoded == null) {
                    continue;
                }
                long expires = yaml.getLong(base + ".expires", 0L);
                entries.put(unescapePath(key), new Entry(StateCodec.decode(encoded), expires));
            }
            purgeExpired();
        } catch (Exception exception) {
            plugin.getLogger().log(Level.WARNING, "Cannot load global script state: " + exception.getMessage(), exception);
        }
    }

    private void purgeExpired() {
        long now = System.currentTimeMillis();
        entries.entrySet().removeIf(entry -> entry.getValue().expired(now));
    }

    // YAMLConfiguration treats dots in paths as separators, so keys are escaped.
    private static String escapePath(String key) {
        return StateCodec.sanitize(key).replace("%", "%25").replace(".", "%2E");
    }

    private static String unescapePath(String key) {
        return key.replace("%2E", ".").replace("%25", "%");
    }
}
