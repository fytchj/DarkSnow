package io.fytchj.darksnow.core.lang;

import io.fytchj.darksnow.core.glyphs.GlyphRegistry;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Loads {@code lang/<code>.yml} and renders MiniMessage components.
 */
public final class Lang {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final YamlConfiguration primary;
    private final YamlConfiguration fallback;

    private Lang(YamlConfiguration primary, YamlConfiguration fallback) {
        this.primary = primary;
        this.fallback = fallback;
    }

    public static Lang load(Plugin plugin, String code) {
        YamlConfiguration primary = loadFile(plugin, code);
        YamlConfiguration fallback = "en".equals(code) ? primary : loadFile(plugin, "en");
        return new Lang(primary, fallback);
    }

    private static YamlConfiguration loadFile(Plugin plugin, String code) {
        File file = new File(plugin.getDataFolder(), "lang/" + code + ".yml");
        if (!file.isFile()) {
            file = new File(plugin.getDataFolder(), "lang/en.yml");
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        // Merge keys added by newer DarkSnow versions without overwriting server-owned text.
        try (InputStream in = plugin.getResource("lang/" + code + ".yml")) {
            if (in != null) {
                YamlConfiguration bundled = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(in, StandardCharsets.UTF_8));
                boolean changed = false;
                for (String key : bundled.getKeys(true)) {
                    if (bundled.isConfigurationSection(key) || config.contains(key)) {
                        continue;
                    }
                    config.set(key, bundled.get(key));
                    changed = true;
                }
                if (changed) {
                    try {
                        config.save(file);
                    } catch (Exception ignored) {
                        // Runtime defaults are still available in memory.
                    }
                }
            }
        } catch (Exception ignored) {
            // Fall back to the on-disk file only.
        }
        return config;
    }

    public String raw(String path) {
        String value = primary.getString(path);
        if (value == null && fallback != null) {
            value = fallback.getString(path);
        }
        return value == null ? path : value;
    }

    public Component component(String path) {
        return component(path, Map.of());
    }

    public Component component(String path, Map<String, String> placeholders) {
        String raw = raw(path);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            raw = raw.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return MINI_MESSAGE.deserialize(GlyphRegistry.apply(raw));
    }

    public Component prefixed(String path, Map<String, String> placeholders) {
        return Component.empty()
                .append(component("prefix"))
                .append(component(path, placeholders));
    }

    public void send(CommandSender sender, String path) {
        sender.sendMessage(prefixed(path, Map.of()));
    }

    public void send(CommandSender sender, String path, Map<String, String> placeholders) {
        sender.sendMessage(prefixed(path, placeholders));
    }
}