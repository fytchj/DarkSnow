package io.fytchj.darksnow.core.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Typed view over {@code config.yml} with safe defaults.
 */
public final class DarkConfig {

    private static final String DEFAULT_OUTPUT = "resourcepack.zip";

    private final FileConfiguration config;

    public DarkConfig(Plugin plugin) {
        this.config = plugin.getConfig();
    }

    public boolean debug() {
        return config.getBoolean("debug", false);
    }

    public String language() {
        String language = config.getString("language", "ru");
        return language == null || language.isBlank() ? "ru" : language.trim().toLowerCase();
    }

    public boolean packEnabled() {
        return config.getBoolean("resource-pack.enabled", true);
    }

    public boolean packGenerationEnabled() {
        return config.getBoolean("resource-pack.generation.enabled", true);
    }

    public String packOutput() {
        String path = config.getString("resource-pack.generation.output", DEFAULT_OUTPUT);
        if (path == null || path.isBlank()) {
            return DEFAULT_OUTPUT;
        }
        path = path.trim();
        if (!path.toLowerCase().endsWith(".zip")) {
            path = path + (path.endsWith("/") ? "" : "/") + "DarkSnow.zip";
        }
        return path;
    }

    public String packDescription() {
        return config.getString("resource-pack.generation.description", "DarkSnow");
    }

    /**
     * Minecraft resource pack format. 97 is the format of 26.3.
     */
    public int packFormat() {
        int format = config.getInt("resource-pack.generation.format", 97);
        return format > 0 ? format : 97;
    }

    /**
     * @return {@code none}, {@code self-host} or {@code external}
     */
    public String hostingMode() {
        String mode = config.getString("resource-pack.hosting.mode", "none");
        if (mode == null) {
            return "none";
        }
        mode = mode.trim().toLowerCase();
        return switch (mode) {
            case "self-host", "external" -> mode;
            default -> "none";
        };
    }

    public String host() {
        return config.getString("resource-pack.hosting.host", "0.0.0.0");
    }

    public int port() {
        int port = config.getInt("resource-pack.hosting.port", 8080);
        return port > 0 && port <= 65535 ? port : 8080;
    }

    public String publicUrl() {
        return stripTrailingSlash(config.getString("resource-pack.hosting.public-url", ""));
    }

    public String externalUrl() {
        return stripTrailingSlash(config.getString("resource-pack.hosting.external-url", ""));
    }

    public boolean sendingEnabled() {
        return config.getBoolean("resource-pack.sending.enabled", true);
    }

    public int sendingDelayTicks() {
        int delay = config.getInt("resource-pack.sending.delay-ticks", 20);
        return Math.clamp(delay, 0, 1200);
    }

    public String packPrompt() {
        return config.getString("resource-pack.sending.prompt",
                "<gold>Install the DarkSnow resource pack to see custom items.</gold>");
    }

    public boolean forcePack() {
        return config.getBoolean("resource-pack.sending.force", false);
    }

    public int scriptTimeoutMs() {
        return config.getInt("performance.script-timeout-ms", 50);
    }

    public int astCacheSize() {
        return config.getInt("performance.ast-cache-size", 256);
    }

    // ---- World shaders (embedded into the resource pack) ----

    public boolean shadersEnabled() {
        return config.getBoolean("shaders.enabled", true);
    }

    public boolean shaderShadows() {
        return config.getBoolean("shaders.shadows", true);
    }

    public boolean shaderClouds() {
        return config.getBoolean("shaders.clouds", true);
    }

    public int shaderShadowDistanceChunks() {
        return Math.clamp(config.getInt("shaders.shadow-distance-chunks", 12), 2, 32);
    }

    public int shaderShadowMapResolution() {
        int resolution = config.getInt("shaders.shadow-map-resolution", 1024);
        return switch (resolution) {
            case 128, 256, 512, 1024, 2048, 4096, 8192 -> resolution;
            default -> 1024;
        };
    }

    public int shaderShadowSamples() {
        int samples = config.getInt("shaders.shadow-samples", 4);
        return switch (samples) {
            case 1, 2, 8, 16, 32 -> samples;
            default -> 4;
        };
    }

    public float shaderSaturation() {
        return clamp(config.getDouble("shaders.saturation", 0.7), 0.0, 1.5);
    }

    public float shaderContrast() {
        return clamp(config.getDouble("shaders.contrast", 1.05), 0.5, 1.6);
    }

    public int shaderExposure() {
        return Math.clamp(config.getInt("shaders.exposure", 35), 10, 60);
    }

    public int shaderGodrays() {
        return Math.clamp(config.getInt("shaders.godrays", 1), 0, 2);
    }

    public String shaderTint() {
        return config.getString("shaders.tint", "#d1e6ff");
    }

    public float shaderTintAmount() {
        return clamp(config.getDouble("shaders.tint-amount", 0.35), 0.0, 0.8);
    }

    public String shaderTintLift() {
        return config.getString("shaders.tint-lift", "#02040a");
    }

    // ---- License / network probe ----

    public boolean licenseCheckEnabled() {
        return config.getBoolean("license-check.enabled", true);
    }

    public String licensePrimaryUrl() {
        String value = config.getString("license-check.primary-url", "https://altteam.ru/");
        return value == null || value.isBlank() ? "https://altteam.ru/" : value.trim();
    }

    public String licenseFallbackUrl() {
        String value = config.getString("license-check.fallback-url", "https://www.google.com/");
        return value == null || value.isBlank() ? "https://www.google.com/" : value.trim();
    }

    public int licenseCheckTimeoutMs() {
        int timeout = config.getInt("license-check.timeout-ms", 3000);
        return Math.clamp(timeout, 250, 30_000);
    }

    private static String stripTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        value = value.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static float clamp(double value, double min, double max) {
        return (float) Math.max(min, Math.min(max, value));
    }
}
