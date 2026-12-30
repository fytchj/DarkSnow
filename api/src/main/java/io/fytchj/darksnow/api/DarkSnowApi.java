package io.fytchj.darksnow.api;

/**
 * Public entry point of DarkSnow.
 *
 * <p>Other plugins obtain this through {@code Bukkit.getServicesManager()}
 * rather than depending on the implementation modules:</p>
 *
 * <pre>{@code
 * DarkSnowApi api = Bukkit.getServicesManager().load(DarkSnowApi.class);
 * }</pre>
 *
 * <p>DarkSnow is a standalone server plugin: it does not register plugin
 * channels and does not require a client companion mod.</p>
 */
public interface DarkSnowApi {

    /**
     * @return plugin version, for example {@code 1.3.0}
     */
    String version();
}
