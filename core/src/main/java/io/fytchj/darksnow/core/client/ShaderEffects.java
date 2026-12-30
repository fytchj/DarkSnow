// Экранные шейдерные эффекты были завязаны на клиентский мод DarkNautilus.
// Клиентский мост удалён из плагина (подготовка к глобальному релизу),
// поэтому логика экранных эффектов временно закрыта комментарием.
// Мировые шейдеры Iris теперь встраиваются прямо в ресурспак
// (см. ShaderPackService и секцию shaders: в config.yml).
// package io.fytchj.darksnow.core.client;
// 
// import io.fytchj.darksnow.api.ClientLink;
// import io.fytchj.darksnow.api.ScreenEffectsApi;
// import java.io.File;
// import java.util.LinkedHashMap;
// import java.util.Locale;
// import java.util.Map;
// import java.util.Set;
// import java.util.UUID;
// import java.util.concurrent.ConcurrentHashMap;
// import java.util.function.Supplier;
// import org.bukkit.Location;
// import org.bukkit.NamespacedKey;
// import org.bukkit.Particle;
// import org.bukkit.Registry;
// import org.bukkit.Sound;
// import org.bukkit.configuration.ConfigurationSection;
// import org.bukkit.configuration.file.YamlConfiguration;
// import org.bukkit.entity.Player;
// import org.bukkit.plugin.Plugin;
// 
// /**
//  * Per-player screen effects rendered by the DarkNautilus client.
//  *
//  * <p>Presets and particle/sound fallbacks live in {@code shaders.yml}. Packet
//  * delivery is delegated to the {@link ClientLink} registered through
//  * {@code DarkSnowApi} by the separate client bridge plugin; when no client is
//  * connected the fallback runs on the server.</p>
//  */
// public final class ShaderEffects implements ScreenEffectsApi {
// 
//     private final Plugin plugin;
//     private final Supplier<ClientLink> clientLink;
//     private final Map<UUID, Map<String, Long>> applied = new ConcurrentHashMap<>();
// 
//     private volatile boolean enabled;
//     private volatile int defaultDurationTicks = 60;
//     private volatile Map<String, Preset> presets = Map.of();
// 
//     public ShaderEffects(Plugin plugin, Supplier<ClientLink> clientLink) {
//         this.plugin = plugin;
//         this.clientLink = clientLink;
//     }
// 
//     /**
//      * Reloads {@code shaders.yml}. Missing file or invalid entries never
//      * disable the whole feature: valid presets stay available.
//      */
//     public void reload() {
//         File file = new File(plugin.getDataFolder(), "shaders.yml");
//         Map<String, Preset> loaded = new LinkedHashMap<>();
//         boolean newEnabled = true;
//         int newDefault = 60;
// 
//         if (file.isFile()) {
//             YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
//             newEnabled = yaml.getBoolean("enabled", true);
//             newDefault = Math.max(0, parseTicks(yaml.getString("default-duration", "3s"), 60));
// 
//             ConfigurationSection effects = yaml.getConfigurationSection("effects");
//             if (effects != null) {
//                 for (String id : effects.getKeys(false)) {
//                     ConfigurationSection section = effects.getConfigurationSection(id);
//                     if (section == null) {
//                         continue;
//                     }
//                     Map<String, String> params = new LinkedHashMap<>();
//                     ConfigurationSection rawParams = section.getConfigurationSection("params");
//                     if (rawParams != null) {
//                         for (String key : rawParams.getKeys(false)) {
//                             Object value = rawParams.get(key);
//                             if (value != null) {
//                                 params.put(key.toLowerCase(Locale.ROOT), String.valueOf(value));
//                             }
//                         }
//                     }
//                     ConfigurationSection fallback = section.getConfigurationSection("fallback");
//                     String particle = fallback == null ? null : fallback.getString("particle");
//                     String sound = fallback == null ? null : fallback.getString("sound");
//                     int count = fallback == null ? 24 : Math.max(1, Math.min(256, fallback.getInt("count", 24)));
//                     loaded.put(id.toLowerCase(Locale.ROOT), new Preset(
//                             id.toLowerCase(Locale.ROOT),
//                             Math.max(0, parseTicks(section.getString("duration", null), newDefault)),
//                             clamp01(section.getDouble("intensity", 1.0)),
//                             Map.copyOf(params),
//                             particle,
//                             sound,
//                             count
//                     ));
//                 }
//             }
//         } else {
//             plugin.getLogger().warning("shaders.yml not found; shader effects use built-in defaults");
//         }
// 
//         this.enabled = newEnabled;
//         this.defaultDurationTicks = newDefault;
//         this.presets = Map.copyOf(loaded);
// 
//         if (enabled) {
//             plugin.getLogger().info("Shader effects: " + presets.size() + " preset(s)");
//         }
//     }
// 
//     @Override
//     public boolean enabled() {
//         return enabled;
//     }
// 
//     @Override
//     public Set<String> presetIds() {
//         return presets.keySet();
//     }
// 
//     public Preset preset(String id) {
//         return id == null ? null : presets.get(id.toLowerCase(Locale.ROOT));
//     }
// 
//     /**
//      * @return true if the effect was delivered to the client or a fallback ran
//      */
//     @Override
//     public boolean apply(Player player,
//                          String effectId,
//                          Integer durationTicks,
//                          Double intensity,
//                          Map<String, String> overrides) {
//         if (player == null || effectId == null || effectId.isBlank()) {
//             return false;
//         }
//         Preset preset = preset(effectId);
//         String key = effectId.toLowerCase(Locale.ROOT);
// 
//         int duration = durationTicks != null && durationTicks >= 0
//                 ? durationTicks
//                 : preset != null ? preset.durationTicks() : defaultDurationTicks;
//         double strength = intensity != null ? clamp01(intensity)
//                 : preset != null ? preset.intensity() : 1.0;
// 
//         Map<String, String> params = new LinkedHashMap<>();
//         if (preset != null) {
//             params.putAll(preset.params());
//         }
//         if (overrides != null) {
//             overrides.forEach((name, value) -> {
//                 if (name != null && value != null) {
//                     params.put(name.toLowerCase(Locale.ROOT), value);
//                 }
//             });
//         }
//         String serialized = serializeParams(params);
// 
//         if (!enabled) {
//             return false;
//         }
// 
//         ClientLink link = link();
//         if (link.supports(player)
//                 && link.effect(player, key, duration, (int) Math.round(strength * 10_000.0), serialized)) {
//             applied.computeIfAbsent(player.getUniqueId(), ignored -> new ConcurrentHashMap<>())
//                     .put(key, duration > 0 ? currentTick() + duration : 0L);
//             return true;
//         }
// 
//         if (preset != null) {
//             fallback(player, preset);
//             return true;
//         }
//         return false;
//     }
// 
//     @Override
//     public boolean clear(Player player, String effectId) {
//         if (player == null) {
//             return false;
//         }
//         String key = effectId == null ? "" : effectId.toLowerCase(Locale.ROOT);
//         ClientLink link = link();
//         if (link.supports(player)) {
//             link.clearEffect(player, key);
//         }
//         Map<String, Long> active = applied.get(player.getUniqueId());
//         if (active != null) {
//             if (key.isEmpty()) {
//                 active.clear();
//             } else {
//                 active.remove(key);
//             }
//         }
//         return true;
//     }
// 
//     @Override
//     public void clearAll(Player player) {
//         clear(player, "");
//     }
// 
//     @Override
//     public boolean shake(Player player, double intensity, int durationTicks, int frequencyMilliHz) {
//         if (player == null || !enabled) {
//             return false;
//         }
//         ClientLink link = link();
//         if (!link.supports(player)) {
//             return false;
//         }
//         return link.shake(player, (int) Math.round(clamp01(intensity) * 10_000.0),
//                 Math.max(1, durationTicks), Math.max(100, frequencyMilliHz));
//     }
// 
//     @Override
//     public boolean supports(Player player) {
//         return player != null && link().supports(player);
//     }
// 
//     @Override
//     public void onQuit(Player player) {
//         if (player != null) {
//             applied.remove(player.getUniqueId());
//         }
//     }
// 
//     @Override
//     public void shutdown() {
//         if (!enabled) {
//             applied.clear();
//             return;
//         }
//         ClientLink link = link();
//         for (Player player : plugin.getServer().getOnlinePlayers()) {
//             if (link.supports(player)) {
//                 link.clearEffect(player, "");
//             }
//         }
//         applied.clear();
//     }
// 
//     private ClientLink link() {
//         ClientLink link = clientLink.get();
//         return link == null ? ClientLink.NOOP : link;
//     }
// 
//     private void fallback(Player player, Preset preset) {
//         Location location = player.getEyeLocation();
//         Particle particle = resolveParticle(preset.fallbackParticle());
//         if (particle != null) {
//             location.getWorld().spawnParticle(particle, location, preset.fallbackCount(),
//                     0.6, 0.8, 0.6, 0.02);
//         }
//         Sound sound = resolveSound(preset.fallbackSound());
//         if (sound != null) {
//             player.playSound(location, sound, 0.8f, 1.0f);
//         }
//     }
// 
//     private long currentTick() {
//         return plugin.getServer().getCurrentTick();
//     }
// 
//     private static String serializeParams(Map<String, String> params) {
//         if (params.isEmpty()) {
//             return "";
//         }
//         StringBuilder builder = new StringBuilder();
//         for (Map.Entry<String, String> entry : params.entrySet()) {
//             String value = entry.getValue() == null ? "" : entry.getValue().trim();
//             if (value.isEmpty()) {
//                 continue;
//             }
//             if (builder.length() > 0) {
//                 builder.append(';');
//             }
//             builder.append(entry.getKey()).append('=').append(value);
//             if (builder.length() > 1_800) {
//                 break;
//             }
//         }
//         return builder.toString();
//     }
// 
//     private static Particle resolveParticle(String raw) {
//         if (raw == null || raw.isBlank()) {
//             return null;
//         }
//         String name = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
//         if (name.startsWith("MINECRAFT:")) {
//             name = name.substring("MINECRAFT:".length());
//         }
//         try {
//             return Particle.valueOf(name);
//         } catch (IllegalArgumentException ignored) {
//             return null;
//         }
//     }
// 
//     private static Sound resolveSound(String raw) {
//         if (raw == null || raw.isBlank()) {
//             return null;
//         }
//         String name = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace('.', '_');
//         try {
//             return Sound.valueOf(name);
//         } catch (IllegalArgumentException ignored) {
//             NamespacedKey key = raw.contains(":")
//                     ? NamespacedKey.fromString(raw.trim().toLowerCase(Locale.ROOT))
//                     : NamespacedKey.minecraft(raw.trim().toLowerCase(Locale.ROOT));
//             return key == null ? null : Registry.SOUNDS.get(key);
//         }
//     }
// 
//     public static int parseTicks(String raw, int fallback) {
//         if (raw == null || raw.isBlank()) {
//             return fallback;
//         }
//         String value = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "");
//         try {
//             if (value.endsWith("ms")) {
//                 return Math.max(0, (int) Math.round(Double.parseDouble(value.substring(0, value.length() - 2)) / 50.0));
//             }
//             if (value.endsWith("s")) {
//                 return Math.max(0, (int) Math.round(Double.parseDouble(value.substring(0, value.length() - 1)) * 20.0));
//             }
//             if (value.endsWith("t")) {
//                 return Math.max(0, (int) Math.round(Double.parseDouble(value.substring(0, value.length() - 1))));
//             }
//             return Math.max(0, (int) Math.round(Double.parseDouble(value) * 20.0));
//         } catch (NumberFormatException exception) {
//             return fallback;
//         }
//     }
// 
//     private static double clamp01(double value) {
//         return Math.max(0.0, Math.min(1.0, value));
//     }
// 
//     public record Preset(
//             String id,
//             int durationTicks,
//             double intensity,
//             Map<String, String> params,
//             String fallbackParticle,
//             String fallbackSound,
//             int fallbackCount
//     ) {
//         public Preset {
//             params = params == null ? Map.of() : Map.copyOf(params);
//         }
//     }
// }
