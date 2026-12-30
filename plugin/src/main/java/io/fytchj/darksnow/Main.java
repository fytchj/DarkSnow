package io.fytchj.darksnow;

import io.fytchj.darksnow.api.DarkSnowApi;
import io.fytchj.darksnow.core.DarkSnowCore;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Bukkit entry point.
 *
 * <p>All logic lives in {@link DarkSnowCore}; this class wires the plugin
 * lifecycle to the core and registers {@link DarkSnowApi} in the server's
 * {@code ServicesManager} so other plugins can use DarkSnow without depending
 * on its implementation classes.</p>
 */
public final class Main extends JavaPlugin {

    private DarkSnowCore core;
    private boolean apiRegistered;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        core = new DarkSnowCore(this);
        core.enable();
        getServer().getServicesManager().register(DarkSnowApi.class, core, this, ServicePriority.Normal);
        apiRegistered = true;

        getLogger().info("DarkSnow " + core.version() + " enabled (API registered)");
    }

    @Override
    public void onDisable() {
        if (apiRegistered && core != null) {
            getServer().getServicesManager().unregister(DarkSnowApi.class, core);
            apiRegistered = false;
        }
        if (core != null) {
            core.disable();
        }
        getLogger().info("DarkSnow disabled");
    }

    public DarkSnowCore core() {
        return core;
    }
}
