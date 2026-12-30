package io.fytchj.darksnow.core.pack;

import io.fytchj.darksnow.core.blocks.BlockRegistry;
import io.fytchj.darksnow.core.blocks.CustomBlock;
import io.fytchj.darksnow.core.config.DarkConfig;
import io.fytchj.darksnow.core.furniture.FurnitureDefinition;
import io.fytchj.darksnow.core.furniture.FurnitureRegistry;
import io.fytchj.darksnow.core.glyphs.GlyphDefinition;
import io.fytchj.darksnow.core.glyphs.GlyphRegistry;
import io.fytchj.darksnow.core.items.DarkSnowItem;
import io.fytchj.darksnow.core.items.EquipmentSpec;
import io.fytchj.darksnow.core.items.ItemRegistry;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.stream.Stream;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Owns resource pack generation, hosting and delivery.
 *
 * <p>Startup builds synchronously so the pack is ready before players join.
 * Reloads and {@code /ds pack} build asynchronously on a single worker thread,
 * coalescing concurrent requests. Files are only touched by the worker; HTTP
 * hosting, player delivery and callbacks run on the main thread.</p>
 */
public final class ResourcePackService implements AutoCloseable {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final byte[] EMPTY_SHA1 = new byte[0];

    private enum Status {
        READY,
        DISABLED,
        FAILED
    }

    private record BuildOutcome(
            Status status,
            boolean built,
            byte[] sha1,
            String sha1Hex,
            String fingerprint,
            Path output
    ) {
        static BuildOutcome disabled() {
            return new BuildOutcome(Status.DISABLED, false, EMPTY_SHA1, "", null, null);
        }

        static BuildOutcome failed() {
            return new BuildOutcome(Status.FAILED, false, EMPTY_SHA1, "", null, null);
        }
    }

    /**
     * Result delivered to {@link #reloadAsync(boolean, Consumer)} callbacks.
     */
    public record PackResult(boolean success, boolean built, String url, String sha1Hex) {
    }

    private final Plugin plugin;
    private final ItemRegistry items;
    private final BlockRegistry blocks;
    private final FurnitureRegistry furniture;
    private final GlyphRegistry glyphs;
    private final PackHost host;
    private final File dataFolder;
    private final ExecutorService buildExecutor;

    private final Object buildLock = new Object();
    private boolean building;
    private boolean rebuildRequested;
    private boolean resendRequested;
    private final List<Consumer<PackResult>> waitingCallbacks = new ArrayList<>();
    private volatile boolean closed;

    private volatile DarkConfig config;
    private volatile String fingerprint;
    private byte[] sha1 = EMPTY_SHA1;
    private String sha1Hex = "";
    private String url;

    private boolean hostingActive;
    private String hostingMode;
    private String hostingHost;
    private int hostingPort;
    private String hostingFile;

    public ResourcePackService(Plugin plugin, DarkConfig config, ItemRegistry items,
                               BlockRegistry blocks, FurnitureRegistry furniture, GlyphRegistry glyphs) {
        this.plugin = plugin;
        this.config = config;
        this.items = items;
        this.blocks = blocks;
        this.furniture = furniture;
        this.glyphs = glyphs;
        this.dataFolder = plugin.getDataFolder();
        this.host = new PackHost(plugin.getLogger());
        this.buildExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "DarkSnow-PackBuilder");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void updateConfig(DarkConfig config) {
        this.config = config;
    }

    /**
     * Synchronous build, used at startup so the pack is ready before players join.
     */
    public boolean reload(boolean resend) {
        if (closed) {
            return false;
        }
        return apply(prepare(), resend);
    }

    /**
     * Background rebuild. The callback is invoked on the main thread.
     *
     * <p>Concurrent requests are coalesced: a request arriving during a build
     * triggers one follow-up build, and all callbacks receive the result.</p>
     */
    public void reloadAsync(boolean resend, Consumer<PackResult> callback) {
        if (closed) {
            if (callback != null) {
                callback.accept(new PackResult(false, false, url, sha1Hex));
            }
            return;
        }

        synchronized (buildLock) {
            if (resend) {
                resendRequested = true;
            }
            if (callback != null) {
                waitingCallbacks.add(callback);
            }
            if (building) {
                rebuildRequested = true;
                return;
            }
            building = true;
        }

        try {
            buildExecutor.submit(this::runBuild);
        } catch (RejectedExecutionException exception) {
            synchronized (buildLock) {
                building = false;
                rebuildRequested = false;
                resendRequested = false;
                waitingCallbacks.clear();
            }
        }
    }

    private void runBuild() {
        boolean resend;
        List<Consumer<PackResult>> callbacks;
        synchronized (buildLock) {
            rebuildRequested = false;
            resend = resendRequested;
            resendRequested = false;
            callbacks = List.copyOf(waitingCallbacks);
            waitingCallbacks.clear();
        }

        BuildOutcome outcome;
        try {
            outcome = prepare();
        } catch (Throwable throwable) {
            plugin.getLogger().log(Level.SEVERE, "Resource pack build failed", throwable);
            outcome = BuildOutcome.failed();
        }

        if (closed || !plugin.isEnabled()) {
            synchronized (buildLock) {
                building = false;
                waitingCallbacks.clear();
            }
            return;
        }

        final BuildOutcome finalOutcome = outcome;
        final boolean finalResend = resend;
        try {
            plugin.getServer().getScheduler().runTask(plugin,
                    () -> finish(finalOutcome, finalResend, callbacks));
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Cannot schedule resource pack completion: " + exception.getMessage());
            synchronized (buildLock) {
                building = false;
                waitingCallbacks.clear();
            }
        }
    }

    private void finish(BuildOutcome outcome, boolean resend, List<Consumer<PackResult>> callbacks) {
        if (closed) {
            synchronized (buildLock) {
                building = false;
                waitingCallbacks.clear();
            }
            return;
        }

        boolean built = apply(outcome, resend);
        PackResult result = new PackResult(outcome.status == Status.READY, built, url, sha1Hex);
        for (Consumer<PackResult> callback : callbacks) {
            try {
                callback.accept(result);
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Resource pack callback failed: " + exception.getMessage());
            }
        }

        boolean again;
        synchronized (buildLock) {
            again = rebuildRequested && !closed;
            if (!again) {
                building = false;
            }
        }
        if (again) {
            try {
                buildExecutor.submit(this::runBuild);
            } catch (RejectedExecutionException exception) {
                synchronized (buildLock) {
                    building = false;
                }
            }
        }
    }

    /**
     * Worker-thread part: fingerprint, zip build, atomic replacement, hashing.
     * Does not touch plugin state or HTTP hosting.
     */
    private BuildOutcome prepare() {
        DarkConfig cfg = this.config;
        if (!cfg.packEnabled()) {
            plugin.getLogger().info("Resource pack is disabled");
            return BuildOutcome.disabled();
        }

        Path output = dataFolder.toPath().resolve(cfg.packOutput()).toAbsolutePath().normalize();
        List<DarkSnowItem> itemSnapshot = List.copyOf(items.all());
        List<CustomBlock> blockSnapshot = List.copyOf(blocks.all());
        List<FurnitureDefinition> furnitureSnapshot = List.copyOf(furniture.all());
        List<GlyphDefinition> glyphSnapshot = List.copyOf(glyphs.all());
        String currentFingerprint = fingerprint(cfg, output, itemSnapshot, blockSnapshot,
                furnitureSnapshot, glyphSnapshot);
        boolean exists = Files.isRegularFile(output);
        boolean needsBuild = cfg.packGenerationEnabled()
                && (!exists || !currentFingerprint.equals(fingerprint));

        boolean built = false;
        byte[] hash = null;
        String hex = null;

        if (needsBuild) {
            long started = System.nanoTime();
            Path temporary = output.resolveSibling(output.getFileName() + ".tmp");
            try {
                PackBuilder.Result result = PackBuilder.build(
                        plugin,
                        itemSnapshot,
                        blockSnapshot,
                        furnitureSnapshot,
                        glyphSnapshot,
                        dataFolder.toPath(),
                        temporary,
                        cfg
                );
                replace(temporary, output);
                hash = result.sha1Bytes();
                hex = result.sha1();
                long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
                plugin.getLogger().info("Resource pack built: " + result.itemModels() + " item model(s), "
                        + result.equipmentModels() + " equipment model(s), "
                        + result.blockModels() + " block model(s), "
                        + result.furnitureModels() + " furniture model(s), "
                        + result.glyphs() + " glyph(s), "
                        + (result.size() / 1024) + " KB, " + elapsedMs + " ms, SHA-1 " + result.sha1());
                built = true;
            } catch (IOException | RuntimeException exception) {
                plugin.getLogger().severe("Could not build resource pack: " + exception.getMessage());
                deleteQuietly(temporary);
            }
        }

        if (!built) {
            if (!exists) {
                plugin.getLogger().warning("Resource pack is not built and generation is disabled");
                return BuildOutcome.failed();
            }
            try {
                hash = PackBuilder.sha1(output);
                hex = HexFormat.of().formatHex(hash);
            } catch (IOException exception) {
                plugin.getLogger().severe("Could not read resource pack: " + exception.getMessage());
                return BuildOutcome.failed();
            }
            if (!needsBuild) {
                plugin.getLogger().info("Resource pack unchanged, reusing " + output.getFileName());
            } else {
                plugin.getLogger().warning("Using previous resource pack");
            }
        }

        String nextFingerprint = built || !needsBuild ? currentFingerprint : null;
        return new BuildOutcome(Status.READY, built, hash, hex, nextFingerprint, output);
    }

    /**
     * Main-thread part: publish fields, manage the HTTP host, resend to players.
     */
    private boolean apply(BuildOutcome outcome, boolean resend) {
        if (closed) {
            return false;
        }

        if (outcome.status == Status.DISABLED || outcome.status == Status.FAILED) {
            clearPack();
            stopHosting();
            return false;
        }

        sha1 = outcome.sha1;
        sha1Hex = outcome.sha1Hex;
        fingerprint = outcome.fingerprint;

        configureHosting(outcome.output);

        if (resend) {
            resendAll();
        }
        return outcome.built;
    }

    private void configureHosting(Path output) {
        String mode = config.hostingMode();
        String file = output.toString();

        if ("self-host".equals(mode)) {
            String hostName = config.host();
            int port = config.port();
            boolean same = hostingActive
                    && "self-host".equals(hostingMode)
                    && hostName.equals(hostingHost)
                    && port == hostingPort
                    && file.equals(hostingFile);

            if (!same) {
                try {
                    int boundPort = host.start(hostName, port, output);
                    hostingActive = true;
                    hostingMode = mode;
                    hostingHost = hostName;
                    hostingPort = boundPort;
                    hostingFile = file;
                    plugin.getLogger().info("Resource pack host listening on port " + boundPort);
                } catch (IOException exception) {
                    plugin.getLogger().severe("Could not start resource pack host: " + exception.getMessage());
                    stopHosting();
                    url = null;
                    return;
                }
            }

            String base = config.publicUrl();
            if (base.isBlank()) {
                base = "http://127.0.0.1:" + hostingPort;
            }
            url = base + "/" + output.getFileName();
            plugin.getLogger().info("Resource pack URL: " + url);
            return;
        }

        stopHosting();

        if ("external".equals(mode)) {
            String external = config.externalUrl();
            if (external.isBlank()) {
                plugin.getLogger().warning("Hosting mode is 'external' but external-url is empty");
                url = null;
            } else {
                url = external;
                plugin.getLogger().info("Resource pack URL: " + url);
            }
            return;
        }

        url = null;
        plugin.getLogger().info("Resource pack ready at " + output + " (hosting disabled)");
    }

    private String fingerprint(DarkConfig cfg, Path output, List<DarkSnowItem> itemSnapshot,
                               List<CustomBlock> blockSnapshot,
                               List<FurnitureDefinition> furnitureSnapshot,
                               List<GlyphDefinition> glyphSnapshot) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            update(digest, "format", Integer.toString(cfg.packFormat()));
            update(digest, "description", cfg.packDescription());
            update(digest, "output", output.toString());
            update(digest, "shaders-enabled", Boolean.toString(cfg.shadersEnabled()));
            update(digest, "shaders-shadows", Boolean.toString(cfg.shaderShadows()));
            update(digest, "shaders-clouds", Boolean.toString(cfg.shaderClouds()));
            update(digest, "shaders-distance", Integer.toString(cfg.shaderShadowDistanceChunks()));
            update(digest, "shaders-resolution", Integer.toString(cfg.shaderShadowMapResolution()));
            update(digest, "shaders-samples", Integer.toString(cfg.shaderShadowSamples()));
            update(digest, "shaders-saturation", Float.toString(cfg.shaderSaturation()));
            update(digest, "shaders-contrast", Float.toString(cfg.shaderContrast()));
            update(digest, "shaders-exposure", Integer.toString(cfg.shaderExposure()));
            update(digest, "shaders-godrays", Integer.toString(cfg.shaderGodrays()));
            update(digest, "shaders-tint", String.valueOf(cfg.shaderTint()));
            update(digest, "shaders-tint-amount", Float.toString(cfg.shaderTintAmount()));
            update(digest, "shaders-tint-lift", String.valueOf(cfg.shaderTintLift()));

            for (DarkSnowItem item : itemSnapshot) {
                update(digest, "item", item.id());
                update(digest, "model", String.valueOf(item.itemModel()));
                EquipmentSpec equipment = item.equipment();
                update(digest, "equipment", equipment == null
                        ? "-"
                        : equipment.slot() + "|" + equipment.model() + "|" + equipment.damageOnHurt());
            }
            for (CustomBlock block : blockSnapshot) {
                update(digest, "block", block.id());
                update(digest, "block-state", block.stateIndex() + "|" + block.stateKey());
                update(digest, "block-model", block.model() + "|" + block.itemModel());
                update(digest, "block-text", block.displayName() + "|" + block.lore());
            }
            for (FurnitureDefinition definition : furnitureSnapshot) {
                update(digest, "furniture", definition.id());
                update(digest, "furniture-model", String.valueOf(definition.itemModel()));
                update(digest, "furniture-text", definition.displayName() + "|" + definition.lore());
            }
            for (GlyphDefinition glyph : glyphSnapshot) {
                update(digest, "glyph", glyph.id());
                update(digest, "glyph-data", glyph.character() + "|" + glyph.texture()
                        + "|" + glyph.ascent() + "|" + glyph.height());
            }

            Path pack = dataFolder.toPath().resolve("pack");
            if (Files.isDirectory(pack)) {
                try (Stream<Path> stream = Files.walk(pack)) {
                    for (Path file : stream.filter(Files::isRegularFile).sorted().toList()) {
                        update(digest, "path", pack.relativize(file).toString());
                        update(digest, "size", Long.toString(Files.size(file)));
                        update(digest, "mtime", Long.toString(Files.getLastModifiedTime(file).toMillis()));
                    }
                }
            }

            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException exception) {
            plugin.getLogger().warning("Could not fingerprint resource pack: " + exception.getMessage());
            return "unknown-" + System.nanoTime();
        }
    }

    public void send(Player player) {
        if (url == null || !config.sendingEnabled()) {
            return;
        }

        if (sha1.length == 0) {
            player.setResourcePack(url);
            return;
        }

        player.setResourcePack(
                url,
                sha1,
                MINI_MESSAGE.deserialize(config.packPrompt()),
                config.forcePack()
        );
    }

    public void resendAll() {
        if (url == null || !config.sendingEnabled()) {
            return;
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            send(player);
        }
    }

    public String url() {
        return url;
    }

    public String sha1Hex() {
        return sha1Hex;
    }

    private void clearPack() {
        fingerprint = null;
        sha1 = EMPTY_SHA1;
        sha1Hex = "";
        url = null;
    }

    private void stopHosting() {
        if (hostingActive) {
            host.stop();
        }
        hostingActive = false;
        hostingMode = null;
        hostingHost = null;
        hostingPort = 0;
        hostingFile = null;
    }

    private static void replace(Path temporary, Path target) throws IOException {
        try {
            Files.move(temporary, target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Nothing else to do.
        }
    }

    private static void update(MessageDigest digest, String key, String value) {
        digest.update(key.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) '=');
        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) '\n');
    }

    @Override
    public void close() {
        closed = true;
        buildExecutor.shutdownNow();
        stopHosting();
        synchronized (buildLock) {
            building = false;
            rebuildRequested = false;
            resendRequested = false;
            waitingCallbacks.clear();
        }
    }
}