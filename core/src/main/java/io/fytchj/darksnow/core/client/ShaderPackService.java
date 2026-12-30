package io.fytchj.darksnow.core.client;

import io.fytchj.darksnow.core.config.DarkConfig;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.bukkit.plugin.Plugin;

/**
 * Embeds the "DarkSnow Shaders" Iris pack into the resource pack.
 *
 * <p>The pack is based on the bundled MIT-licensed Glimmer template and is
 * patched from the {@code shaders:} section of {@code config.yml}. When
 * {@code shaders.enabled} is {@code false} nothing is written, so the
 * resource pack is built without shader files.</p>
 */
public final class ShaderPackService {

    private static final String TEMPLATE = "shaderpack/DarkSnow-Shaders-template.zip";

    private ShaderPackService() {
    }

    /**
     * Writes the patched shader pack entries into the resource pack build
     * directory (top-level {@code shaders/}, {@code LICENSE}, {@code NOTICE.txt}
     * and a generated readme).
     *
     * @return number of embedded files, or {@code 0} when shaders are disabled
     */
    public static int applyTo(Plugin plugin, DarkConfig config, Path root) throws IOException {
        if (!config.shadersEnabled()) {
            return 0;
        }
        Settings settings = Settings.from(config);
        InputStream template = plugin.getResource(TEMPLATE);
        if (template == null) {
            throw new IOException("Bundled shaderpack template is missing: " + TEMPLATE);
        }
        int entries = 0;
        try (ZipInputStream input = new ZipInputStream(template)) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.contains("..") || name.startsWith("/")) {
                    continue;
                }
                Path target = root.resolve(name).normalize();
                if (!target.startsWith(root)) {
                    continue;
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                byte[] data = readAll(input);
                if (isText(name)) {
                    data = patch(name, new String(data, StandardCharsets.UTF_8), settings)
                            .getBytes(StandardCharsets.UTF_8);
                }
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                // User files inside pack/ take precedence over the bundled template.
                if (!Files.exists(target)) {
                    Files.write(target, data);
                }
                entries++;
            }
        }
        Path readme = root.resolve("README-DarkSnow-Shaders.txt");
        Files.writeString(readme, settings.readme(), StandardCharsets.UTF_8);
        entries++;
        return entries;
    }

    private static byte[] readAll(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) > 0) {
            bytes.write(buffer, 0, read);
        }
        return bytes.toByteArray();
    }

    private static boolean isText(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".glsl") || lower.endsWith(".fsh") || lower.endsWith(".vsh")
                || lower.endsWith(".csh") || lower.endsWith(".properties")
                || lower.endsWith(".txt") || lower.endsWith(".md")
                || lower.endsWith(".lang") || lower.endsWith(".json");
    }

    private static String patch(String name, String text, Settings settings) {
        if (name.endsWith("shaders/lib/common/settings.glsl")) {
            text = replace(text, "const float shadowDistance = 64.0;",
                    "const float shadowDistance = " + settings.shadowDistance() + ";");
            text = replace(text, "const int shadowMapResolution = 512;",
                    "const int shadowMapResolution = " + settings.shadowMapResolution() + ";");
            text = replace(text, "#define SHADOW_SAMPLES 4",
                    "#define SHADOW_SAMPLES " + settings.shadowSamples());
            text = replace(text, "#define SATURATION 1.0",
                    "#define SATURATION " + settings.saturation());
            text = replace(text, "#define CONTRAST 1.0",
                    "#define CONTRAST " + settings.contrast());
            text = replace(text, "#define EXPOSURE 40",
                    "#define EXPOSURE " + settings.exposure());
            text = toggleDefine(text, "CLOUDS", settings.clouds());
            text = replace(text, "#define GODRAYS 1", "#define GODRAYS " + settings.godrays());
            text = text.replace("#endif // SETTINGS_GLSL",
                    "// DarkSnow world look\n"
                            + "#define DARKSNOW_TINT vec3(" + settings.tint().r() + ", "
                            + settings.tint().g() + ", " + settings.tint().b() + ")\n"
                            + "#define DARKSNOW_TINT_LIFT vec3(" + settings.tintLift().r() + ", "
                            + settings.tintLift().g() + ", " + settings.tintLift().b() + ")\n"
                            + "#define DARKSNOW_TINT_AMOUNT " + settings.tintAmount() + "\n\n"
                            + "#endif // SETTINGS_GLSL");
            return text;
        }
        if (name.endsWith("shaders/lib/post/processing.glsl")) {
            return replace(text, "vec4 postProcess(vec4 color) {\n"
                            + "  return contrastMatrix(CONTRAST) * saturationMatrix(SATURATION) * color;\n"
                            + "}",
                    "vec4 postProcess(vec4 color) {\n"
                            + "  vec3 tinted = color.rgb * DARKSNOW_TINT + DARKSNOW_TINT_LIFT;\n"
                            + "  color.rgb = mix(color.rgb, tinted, DARKSNOW_TINT_AMOUNT);\n"
                            + "  return contrastMatrix(CONTRAST) * saturationMatrix(SATURATION) * color;\n"
                            + "}");
        }
        return text;
    }

    private static String replace(String text, String from, String to) {
        return text.contains(from) ? text.replace(from, to) : text;
    }

    private static String toggleDefine(String text, String define, boolean enabled) {
        String active = "#define " + define;
        String disabled = "// #define " + define;
        if (enabled) {
            return text.replace(disabled, active);
        }
        return text.replace(active, disabled);
    }

    private record Settings(
            boolean shadows,
            boolean clouds,
            int shadowDistanceChunks,
            int shadowMapResolution,
            int shadowSamples,
            float saturation,
            float contrast,
            int exposure,
            int godrays,
            float tintAmount,
            Rgb tint,
            Rgb tintLift
    ) {
        static Settings from(DarkConfig config) {
            Rgb tint = Rgb.parse(config.shaderTint(), new Rgb(0.82f, 0.90f, 1.06f));
            Rgb lift = Rgb.parse(config.shaderTintLift(), new Rgb(0.008f, 0.016f, 0.039f));
            return new Settings(config.shaderShadows(), config.shaderClouds(),
                    config.shaderShadowDistanceChunks(), config.shaderShadowMapResolution(),
                    config.shaderShadowSamples(), config.shaderSaturation(), config.shaderContrast(),
                    config.shaderExposure(), config.shaderGodrays(), config.shaderTintAmount(),
                    tint, lift);
        }

        String shadowDistance() {
            return Float.toString(shadowDistanceChunks * 16.0f);
        }

        String readme() {
            return """
                    DarkSnow Shaders
                    ================

                    Embedded into the DarkSnow resource pack from config.yml (shaders:).

                      shadows:                %s
                      shadow distance:        %d chunks (%.0f blocks)
                      shadow map:             %d, %d samples
                      clouds:                 %s
                      saturation/contrast:    %.2f / %.2f
                      exposure:               %d
                      cold tint:              %s at %.2f

                    The shader files live inside the DarkSnow resource pack zip.
                    The pack is based on Glimmer (MIT); see LICENSE and NOTICE.txt.
                    """.formatted(shadows, shadowDistanceChunks, shadowDistanceChunks * 16.0f,
                    shadowMapResolution, shadowSamples, clouds, saturation, contrast, exposure,
                    tint.hex(), tintAmount);
        }
    }

    private record Rgb(float r, float g, float b) {
        static Rgb parse(String raw, Rgb fallback) {
            if (raw == null || raw.isBlank()) {
                return fallback;
            }
            String value = raw.trim().toLowerCase(Locale.ROOT);
            if (value.startsWith("#")) {
                value = value.substring(1);
            }
            if (value.length() == 3) {
                value = "" + value.charAt(0) + value.charAt(0)
                        + value.charAt(1) + value.charAt(1)
                        + value.charAt(2) + value.charAt(2);
            }
            if (value.length() != 6) {
                return fallback;
            }
            try {
                int rgb = Integer.parseInt(value, 16);
                return new Rgb(((rgb >> 16) & 0xFF) / 255.0f,
                        ((rgb >> 8) & 0xFF) / 255.0f,
                        (rgb & 0xFF) / 255.0f);
            } catch (NumberFormatException exception) {
                return fallback;
            }
        }

        String hex() {
            return String.format("#%02x%02x%02x",
                    Math.round(r * 255.0f), Math.round(g * 255.0f), Math.round(b * 255.0f));
        }
    }
}
