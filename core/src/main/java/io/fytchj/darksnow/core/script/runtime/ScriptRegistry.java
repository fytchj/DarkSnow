package io.fytchj.darksnow.core.script.runtime;

import io.fytchj.darksnow.core.script.denizen.DenizenScriptLoader;
import io.fytchj.darksnow.core.script.parser.ParsedScript;
import io.fytchj.darksnow.core.script.parser.Parser;
import io.fytchj.darksnow.core.script.parser.ScriptParseException;
import java.util.Collection;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.bukkit.plugin.Plugin;

/**
 * Loads and compiles {@code scripts/**}{@code /*.ds} into an immutable snapshot.
 */
public final class ScriptRegistry {

    private record Cached(long modified, long size, Map<String, CompiledScript> scripts) {
    }

    private final Plugin plugin;
    private volatile Map<String, CompiledScript> scripts = Map.of();
    private volatile Map<String, Cached> cache = Map.of();
    private volatile Map<String, List<CompiledScript>> eventScripts = Map.of();
    private volatile Set<String> eventTriggers = Set.of();

    public ScriptRegistry(Plugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        long started = System.nanoTime();
        Path scriptsDirectory = plugin.getDataFolder().toPath().resolve("scripts");
        Map<String, CompiledScript> loaded = new LinkedHashMap<>();
        Map<String, Cached> newCache = new LinkedHashMap<>();

        if (Files.isDirectory(scriptsDirectory)) {
            List<Path> files = new ArrayList<>();
            try (Stream<Path> stream = Files.walk(scriptsDirectory, 4)) {
                stream.filter(Files::isRegularFile)
                        .filter(path -> {
                            String fileName = path.getFileName().toString().toLowerCase(Locale.ROOT);
                            return fileName.endsWith(".ds") || fileName.endsWith(".yml") || fileName.endsWith(".yaml");
                        })
                        .sorted()
                        .forEach(files::add);
            } catch (IOException exception) {
                plugin.getLogger().severe("Cannot scan scripts folder: " + exception.getMessage());
            }

            for (Path file : files) {
                String fileName = file.getFileName().toString();
                int dot = fileName.lastIndexOf('.');
                String extension = dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
                String relative = scriptsDirectory.relativize(file).toString().replace('\\', '/');
                int extensionLength = fileName.length() - dot - 1;
                String baseName = relative.substring(0, relative.length() - extensionLength - 1)
                        .toLowerCase(Locale.ROOT);
                try {
                    long modified = Files.getLastModifiedTime(file).toMillis();
                    long size = Files.size(file);
                    Cached previous = cache.get(baseName);
                    if (previous != null && previous.modified == modified && previous.size == size) {
                        loaded.putAll(previous.scripts);
                        newCache.put(baseName, previous);
                        continue;
                    }

                    String source = Files.readString(file, StandardCharsets.UTF_8);
                    Map<String, CompiledScript> compiledScripts = new LinkedHashMap<>();
                    if (extension.equals("ds")) {
                        ParsedScript parsed = Parser.parse(source, baseName);
                        compiledScripts.put(baseName, CompiledScript.from(baseName, file, parsed, false));
                    } else {
                        Map<String, ParsedScript> parsedScripts =
                                DenizenScriptLoader.loadAll(baseName, source, plugin.getLogger());
                        for (Map.Entry<String, ParsedScript> entry : parsedScripts.entrySet()) {
                            String scriptName = entry.getKey().toLowerCase(Locale.ROOT);
                            compiledScripts.put(scriptName,
                                    CompiledScript.from(scriptName, file, entry.getValue(), true));
                        }
                    }
                    for (Map.Entry<String, CompiledScript> entry : compiledScripts.entrySet()) {
                        CompiledScript previousScript = loaded.put(entry.getKey(), entry.getValue());
                        if (previousScript != null && !previousScript.file().equals(file)) {
                            plugin.getLogger().warning("Script '" + entry.getKey() + "' in " + file.getFileName()
                                    + " overwrites '" + previousScript.file().getFileName() + "'");
                        }
                    }
                    newCache.put(baseName, new Cached(modified, size, compiledScripts));
                } catch (ScriptParseException exception) {
                    plugin.getLogger().warning("Script '" + baseName + "': " + exception.getMessage());
                } catch (IOException exception) {
                    plugin.getLogger().warning("Cannot read script '" + baseName + "': " + exception.getMessage());
                } catch (RuntimeException exception) {
                    plugin.getLogger().warning("Script '" + baseName + "': " + exception);
                }
            }
        }

        scripts = Collections.unmodifiableMap(new LinkedHashMap<>(loaded));
        cache = Collections.unmodifiableMap(new LinkedHashMap<>(newCache));
        rebuildEventIndex();
        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        plugin.getLogger().info("Loaded " + loaded.size() + " script(s) in " + elapsedMs + " ms");
    }

    public CompiledScript get(String name) {
        if (name == null) {
            return null;
        }
        String key = name.trim().toLowerCase(Locale.ROOT).replace('\\', '/');
        while (key.startsWith("./")) {
            key = key.substring(2);
        }
        if (key.startsWith("/")) {
            key = key.substring(1);
        }
        if (key.endsWith(".ds")) {
            key = key.substring(0, key.length() - 3);
        } else if (key.endsWith(".yml")) {
            key = key.substring(0, key.length() - 4);
        } else if (key.endsWith(".yaml")) {
            key = key.substring(0, key.length() - 5);
        }
        CompiledScript script = scripts.get(key);
        if (script == null && !key.contains("/")) {
            script = scripts.get("abilities/" + key);
            if (script == null) {
                script = scripts.get("lib/" + key);
            }
        }
        return script;
    }

    public List<String> names() {
        return List.copyOf(new TreeSet<>(scripts.keySet()));
    }

    public Collection<CompiledScript> all() {
        return scripts.values();
    }

    /** Global-event scripts registered for this trigger, in script order. */
    public List<CompiledScript> eventScripts(String canonicalTrigger) {
        return canonicalTrigger == null ? List.of()
                : eventScripts.getOrDefault(canonicalTrigger, List.of());
    }

    /** Set of canonical triggers used by at least one YAML global script. */
    public Set<String> usedEventTriggers() {
        return eventTriggers;
    }

    private void rebuildEventIndex() {
        Map<String, List<CompiledScript>> index = new LinkedHashMap<>();
        for (CompiledScript script : scripts.values()) {
            if (!script.globalEvents()) {
                continue;
            }
            for (String trigger : script.events().keySet()) {
                index.computeIfAbsent(trigger, key -> new ArrayList<>(2)).add(script);
            }
        }
        eventScripts = Collections.unmodifiableMap(index);
        eventTriggers = Set.copyOf(index.keySet());
    }

    public int size() {
        return scripts.size();
    }
}