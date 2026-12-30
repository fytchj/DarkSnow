package io.fytchj.darksnow.core.license;

import io.fytchj.darksnow.core.config.DarkConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.plugin.Plugin;

/**
 * Startup license/connectivity probe.
 *
 * <p>The plugin first sends a test request to {@code altteam.ru}. When no
 * response is received it probes {@code google.com} to tell "our server is
 * unreachable" apart from "the host has no network at all". The probe never
 * blocks the main thread and never disables gameplay; the verdict is logged
 * and exposed through {@link #lastStatus()}.</p>
 */
public final class LicenseCheckService {

    public enum Status {
        /** Primary license server answered — everything is fine. */
        OK,
        /** Primary did not answer, fallback did — network works, license server is down. */
        SERVER_UNREACHABLE,
        /** Neither answered — the machine has no network connection. */
        NO_NETWORK,
        /** The check is disabled in config.yml or has not completed yet. */
        DISABLED
    }

    private final Plugin plugin;
    private final AtomicReference<Status> lastStatus = new AtomicReference<>(Status.DISABLED);
    private volatile CompletableFuture<Status> current;

    public LicenseCheckService(Plugin plugin) {
        this.plugin = plugin;
    }

    public Status lastStatus() {
        return lastStatus.get();
    }

    /**
     * Runs the check on a virtual thread and returns the future with the
     * verdict. Safe to call repeatedly (for example on reload).
     */
    public CompletableFuture<Status> checkAsync() {
        DarkConfig config = new DarkConfig(plugin);
        if (!config.licenseCheckEnabled()) {
            lastStatus.set(Status.DISABLED);
            return CompletableFuture.completedFuture(Status.DISABLED);
        }

        CompletableFuture<Status> future = new CompletableFuture<>();
        current = future;
        Thread worker = Thread.ofVirtual().name("DarkSnow-LicenseCheck").unstarted(() -> {
            Status status = probe(config);
            lastStatus.set(status);
            log(status, config);
            future.complete(status);
        });
        worker.start();
        return future;
    }

    private Status probe(DarkConfig config) {
        Duration timeout = Duration.ofMillis(config.licenseCheckTimeoutMs());
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
                .build();
        if (reachable(client, config.licensePrimaryUrl(), timeout)) {
            return Status.OK;
        }
        if (reachable(client, config.licenseFallbackUrl(), timeout)) {
            return Status.SERVER_UNREACHABLE;
        }
        return Status.NO_NETWORK;
    }

    private static boolean reachable(HttpClient client, String url, Duration timeout) {
        try {
            URI uri = URI.create(url);
            if (uri.getScheme() == null || uri.getHost() == null) {
                return false;
            }
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(timeout)
                    .header("User-Agent", "DarkSnow-LicenseCheck")
                    .GET()
                    .build();
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            // Any HTTP answer (even 4xx/5xx) means the host is reachable.
            return response.statusCode() > 0;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception exception) {
            return false;
        }
    }

    private void log(Status status, DarkConfig config) {
        switch (status) {
            case OK -> plugin.getLogger().info("License check: OK (" + config.licensePrimaryUrl() + " is reachable)");
            case SERVER_UNREACHABLE -> plugin.getLogger().warning(
                    "License check: " + config.licensePrimaryUrl() + " did not respond, but "
                            + config.licenseFallbackUrl() + " is reachable. Network is working; "
                            + "the DarkSnow license server is unavailable.");
            case NO_NETWORK -> plugin.getLogger().warning(
                    "License check: neither " + config.licensePrimaryUrl() + " nor "
                            + config.licenseFallbackUrl() + " responded. Network connection is disabled.");
            case DISABLED -> {
                // Nothing to log.
            }
        }
    }
}
