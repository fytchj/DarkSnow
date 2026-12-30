package io.fytchj.darksnow.core.hooks;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

/**
 * Soft MythicMobs (5.x) hook.
 *
 * <p>Reflection-only access to {@code MythicBukkit.inst().getAPIHelper()}:
 * spawning mythic mobs, casting skills, checking mob type/level and despawning.
 * Every method returns a neutral value when MythicMobs is missing or a call
 * fails, so DarkScript never hard-depends on it.</p>
 */
public final class MythicMobsHook {

    private Plugin plugin;
    private boolean available;
    private Object apiHelper;

    private Method spawnMob;
    private Method spawnMobWithLevel;
    private Method isMythicMob;
    private Method getMythicMobInstance;
    private Method castSkill;

    private Method activeMobType;
    private Method activeMobLevel;
    private Method activeMobDespawn;


    public void enable(Plugin plugin) {
        this.plugin = plugin;
        if (available) {
            return;
        }
        Plugin mythic = plugin.getServer().getPluginManager().getPlugin("MythicMobs");
        if (mythic == null || !mythic.isEnabled()) {
            return;
        }
        try {
            ClassLoader loader = mythic.getClass().getClassLoader();
            Class<?> mythicBukkit = Class.forName("io.lumine.mythic.bukkit.MythicBukkit", true, loader);
            Object instance = mythicBukkit.getMethod("inst").invoke(null);
            if (instance == null) {
                return;
            }
            Object helper = mythicBukkit.getMethod("getAPIHelper").invoke(instance);
            if (helper == null) {
                return;
            }
            Class<?> helperType = Class.forName("io.lumine.mythic.bukkit.BukkitAPIHelper", true, loader);
            spawnMob = helperType.getMethod("spawnMythicMob", String.class, Location.class);
            spawnMobWithLevel = helperType.getMethod("spawnMythicMob", String.class, Location.class, int.class);
            isMythicMob = helperType.getMethod("isMythicMob", Entity.class);
            getMythicMobInstance = helperType.getMethod("getMythicMobInstance", Entity.class);
            castSkill = helperType.getMethod("castSkill", Entity.class, String.class);

            Class<?> activeMobClass = Class.forName("io.lumine.mythic.core.mobs.ActiveMob", true, loader);
            activeMobType = activeMobClass.getMethod("getMobType");
            activeMobLevel = activeMobClass.getMethod("getLevel");
            activeMobDespawn = activeMobClass.getMethod("despawn");

            this.apiHelper = helper;
            this.available = true;
            plugin.getLogger().info("Hooked into MythicMobs API");
        } catch (ReflectiveOperationException | LinkageError exception) {
            available = false;
            plugin.getLogger().warning("MythicMobs is present but its API is unavailable: "
                    + exception.getMessage());
        }
    }

    public boolean available() {
        return available && ready();
    }

    /** Spawns a MythicMob by internal name at the location, or returns null. */
    public Entity spawn(String mobType, Location location, Integer level) {
        if (!available() || mobType == null || mobType.isBlank() || location == null
                || location.getWorld() == null) {
            return null;
        }
        String type = mobType.trim();
        try {
            Object entity = level == null
                    ? spawnMob.invoke(apiHelper, type, location)
                    : spawnMobWithLevel.invoke(apiHelper, type, location, level);
            return entity instanceof Entity bukkit ? bukkit : null;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("spawn", exception);
            return null;
        }
    }

    /** Casts a MythicMobs skill on the entity. */
    public boolean castSkill(Entity entity, String skill) {
        if (!available() || entity == null || skill == null || skill.isBlank()) {
            return false;
        }
        try {
            Object result = castSkill.invoke(apiHelper, entity, skill.trim());
            return Boolean.TRUE.equals(result);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("castSkill", exception);
            return false;
        }
    }

    public boolean isMythic(Entity entity) {
        if (!available() || entity == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(isMythicMob.invoke(apiHelper, entity));
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("isMythicMob", exception);
            return false;
        }
    }

    /** Internal MythicMob type name, or an empty string when not a mythic mob. */
    public String mobType(Entity entity) {
        Object active = activeMob(entity);
        if (active == null) {
            return "";
        }
        try {
            Object value = activeMobType.invoke(active);
            return value == null ? "" : String.valueOf(value);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("getMobType", exception);
            return "";
        }
    }

    /** Level of the mythic mob, or 0 when the entity is not mythic. */
    public double level(Entity entity) {
        Object active = activeMob(entity);
        if (active == null) {
            return 0.0;
        }
        try {
            Object value = activeMobLevel.invoke(active);
            return value instanceof Number number ? number.doubleValue() : 0.0;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("getLevel", exception);
            return 0.0;
        }
    }

    /** Despawns a mythic mob through MythicMobs, or returns false. */
    public boolean despawn(Entity entity) {
        Object active = activeMob(entity);
        if (active == null) {
            return false;
        }
        try {
            activeMobDespawn.invoke(active);
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("despawn", exception);
            return false;
        }
    }

    private Object activeMob(Entity entity) {
        if (!available() || entity == null) {
            return null;
        }
        try {
            return getMythicMobInstance.invoke(apiHelper, entity);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("getMythicMobInstance", exception);
            return null;
        }
    }

    private boolean ready() {
        return plugin != null && plugin.isEnabled()
                && plugin.getServer().getPluginManager().isPluginEnabled("MythicMobs");
    }

    private void debug(String action, Exception exception) {
        if (plugin == null) {
            return;
        }
        Throwable cause = exception instanceof InvocationTargetException invocation
                && invocation.getCause() != null ? invocation.getCause() : exception;
        plugin.getLogger().fine("MythicMobs " + action + " failed: " + cause);
    }
}
