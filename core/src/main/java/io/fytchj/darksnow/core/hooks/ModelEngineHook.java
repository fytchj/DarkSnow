package io.fytchj.darksnow.core.hooks;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

/**
 * Soft ModelEngine (R4.x) hook.
 *
 * <p>Uses reflection only — no compile-time or runtime hard dependency.
 * ModelEngine attaches its own fake display entities to a Bukkit entity through
 * {@code ModelEngineAPI}; all methods here simply mirror that public API and
 * return {@code false} when ModelEngine is missing or the call fails.</p>
 */
public final class ModelEngineHook {

    private Plugin plugin;
    private boolean available;

    private Method getBlueprint;
    private Method getModeledEntity;
    private Method getOrCreateModeledEntity;
    private Method createActiveModel;
    private Method removeModeledEntity;

    private Method modeledAddModel;
    private Method modeledRemoveModel;
    private Method modeledGetModels;
    private Method modeledSetBaseVisible;
    private Method modeledIsDestroyed;

    private Method activeGetAnimationHandler;
    private Method activeSetScale;
    private Method activeDestroy;

    private Method playAnimation;
    private Method stopAnimation;
    private Method forceStopAnimation;
    private Method forceStopAllAnimations;
    private Method isPlayingAnimation;

    public void enable(Plugin plugin) {
        this.plugin = plugin;
        if (available) {
            return;
        }
        Plugin modelEngine = plugin.getServer().getPluginManager().getPlugin("ModelEngine");
        if (modelEngine == null || !modelEngine.isEnabled()) {
            return;
        }
        try {
            ClassLoader loader = modelEngine.getClass().getClassLoader();
            Class<?> api = Class.forName("com.ticxo.modelengine.api.ModelEngineAPI", true, loader);
            Class<?> modeledType = Class.forName("com.ticxo.modelengine.api.model.ModeledEntity", true, loader);
            Class<?> activeType = Class.forName("com.ticxo.modelengine.api.model.ActiveModel", true, loader);
            Class<?> handlerType = Class.forName(
                    "com.ticxo.modelengine.api.animation.handler.AnimationHandler", true, loader);

            getBlueprint = api.getMethod("getBlueprint", String.class);
            getModeledEntity = api.getMethod("getModeledEntity", Entity.class);
            getOrCreateModeledEntity = api.getMethod("getOrCreateModeledEntity", Entity.class);
            createActiveModel = api.getMethod("createActiveModel", String.class);
            removeModeledEntity = api.getMethod("removeModeledEntity", java.util.UUID.class);

            modeledAddModel = modeledType.getMethod("addModel", activeType, boolean.class);
            modeledRemoveModel = modeledType.getMethod("removeModel", String.class);
            modeledGetModels = modeledType.getMethod("getModels");
            modeledSetBaseVisible = modeledType.getMethod("setBaseEntityVisible", boolean.class);
            modeledIsDestroyed = modeledType.getMethod("isDestroyed");

            activeGetAnimationHandler = activeType.getMethod("getAnimationHandler");
            activeSetScale = activeType.getMethod("setScale", double.class);
            activeDestroy = activeType.getMethod("destroy");

            playAnimation = handlerType.getMethod(
                    "playAnimation", String.class, double.class, double.class, double.class, boolean.class);
            stopAnimation = handlerType.getMethod("stopAnimation", String.class);
            forceStopAnimation = handlerType.getMethod("forceStopAnimation", String.class);
            forceStopAllAnimations = handlerType.getMethod("forceStopAllAnimations");
            isPlayingAnimation = handlerType.getMethod("isPlayingAnimation", String.class);

            available = true;
            plugin.getLogger().info("Hooked into ModelEngine API");
        } catch (ReflectiveOperationException | LinkageError exception) {
            available = false;
            plugin.getLogger().warning("ModelEngine is present but its API is unavailable: "
                    + exception.getMessage());
        }
    }

    public boolean available() {
        return available && ready();
    }

    /**
     * Attaches a ModelEngine blueprint to a Bukkit entity.
     *
     * @param scale    uniform model scale (values {@code <= 0} keep the default 1.0)
     * @param hideBase hide the vanilla entity for other players while the model is attached
     */
    public boolean spawn(Entity entity, String modelId, double scale, boolean hideBase) {
        if (!available() || entity == null || modelId == null || modelId.isBlank()) {
            return false;
        }
        String id = normalize(modelId);
        Object active = null;
        try {
            if (getBlueprint.invoke(null, id) == null) {
                return false;
            }
            Object modeled = getOrCreateModeledEntity.invoke(null, entity);
            if (modeled == null || Boolean.TRUE.equals(modeledIsDestroyed.invoke(modeled))) {
                return false;
            }
            active = createActiveModel.invoke(null, id);
            if (active == null) {
                return false;
            }
            if (Double.isFinite(scale) && scale > 0.0) {
                activeSetScale.invoke(active, scale);
            }
            Object previous = modeledAddModel.invoke(modeled, active, true);
            Map<?, ?> models = models(modeled);
            if (models == null || findKey(models, id) == null) {
                destroyQuietly(active);
                return false;
            }
            if (previous instanceof Optional<?> optional) {
                optional.ifPresent(this::destroyQuietly);
            }
            modeledSetBaseVisible.invoke(modeled, !hideBase);
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            destroyQuietly(active);
            debug("spawn", exception);
            return false;
        }
    }

    /**
     * Removes one model or, when {@code modelId} is null/blank/{@code *}, every
     * model from the entity. The vanilla base is made visible again when no
     * models remain.
     */
    public boolean remove(Entity entity, String modelId) {
        if (!available() || entity == null) {
            return false;
        }
        try {
            Object modeled = getModeledEntity.invoke(null, entity);
            if (modeled == null) {
                return false;
            }
            Map<?, ?> models = models(modeled);
            if (models == null || models.isEmpty()) {
                return false;
            }
            boolean removed = false;
            if (modelId == null || modelId.isBlank() || "*".equals(modelId.trim())) {
                List<Object> keys = new ArrayList<>(models.keySet());
                for (Object key : keys) {
                    removed |= destroyModel(modeled, key);
                }
            } else {
                Object key = findKey(models, normalize(modelId));
                if (key == null) {
                    return false;
                }
                removed = destroyModel(modeled, key);
            }
            if (removed) {
                Map<?, ?> remaining = models(modeled);
                if (remaining == null || remaining.isEmpty()) {
                    modeledSetBaseVisible.invoke(modeled, true);
                    removeModeledEntity.invoke(null, entity.getUniqueId());
                }
            }
            return removed;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("remove", exception);
            return false;
        }
    }

    /**
     * Starts an animation on an attached model.
     *
     * <p>ModelEngine's handler takes lerp durations in seconds, while scripts
     * use ticks (like Denizen/Mythic); they are divided by 20 here.</p>
     */
    public boolean animate(Entity entity, String modelId, String animation,
                           double speed, double lerpInTicks, double lerpOutTicks, boolean force) {
        if (!available() || entity == null || modelId == null || animation == null) {
            return false;
        }
        try {
            Object handler = handler(entity, modelId);
            if (handler == null) {
                return false;
            }
            double lerpIn = Math.max(0.0, lerpInTicks) / 20.0;
            double lerpOut = Math.max(0.0, lerpOutTicks) / 20.0;
            double safeSpeed = Double.isFinite(speed) && speed > 0.0 ? speed : 1.0;
            Object property = playAnimation.invoke(handler, animation.toLowerCase(Locale.ROOT),
                    lerpIn, lerpOut, safeSpeed, force);
            return property != null;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("animate", exception);
            return false;
        }
    }

    /**
     * Stops one animation (gracefully or immediately) or every animation when
     * {@code animation} is null/blank/{@code *}.
     */
    public boolean stop(Entity entity, String modelId, String animation, boolean immediate) {
        if (!available() || entity == null || modelId == null) {
            return false;
        }
        try {
            Object handler = handler(entity, modelId);
            if (handler == null) {
                return false;
            }
            if (animation == null || animation.isBlank() || "*".equals(animation.trim())) {
                forceStopAllAnimations.invoke(handler);
                return true;
            }
            String name = animation.toLowerCase(Locale.ROOT);
            if (!Boolean.TRUE.equals(isPlayingAnimation.invoke(handler, name))) {
                return false;
            }
            if (immediate) {
                forceStopAnimation.invoke(handler, name);
            } else {
                stopAnimation.invoke(handler, name);
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("stop", exception);
            return false;
        }
    }

    /**
     * With a model id: whether that model is attached to the entity.
     * Without one: whether the entity has at least one ModelEngine model.
     */
    public boolean exists(Entity entity, String modelId) {
        if (!available() || entity == null) {
            return false;
        }
        try {
            Object modeled = getModeledEntity.invoke(null, entity);
            if (modeled == null || Boolean.TRUE.equals(modeledIsDestroyed.invoke(modeled))) {
                return false;
            }
            Map<?, ?> models = models(modeled);
            if (models == null || models.isEmpty()) {
                return false;
            }
            return modelId == null || modelId.isBlank() || findKey(models, normalize(modelId)) != null;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("exists", exception);
            return false;
        }
    }

    /** Whether ModelEngine currently knows a blueprint with this id. */
    public boolean hasBlueprint(String modelId) {
        if (!available() || modelId == null || modelId.isBlank()) {
            return false;
        }
        try {
            return getBlueprint.invoke(null, normalize(modelId)) != null;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("blueprint", exception);
            return false;
        }
    }

    private boolean ready() {
        return plugin != null && plugin.isEnabled()
                && plugin.getServer().getPluginManager().isPluginEnabled("ModelEngine");
    }

    private Object handler(Entity entity, String modelId) throws ReflectiveOperationException {
        Object modeled = getModeledEntity.invoke(null, entity);
        if (modeled == null) {
            return null;
        }
        Map<?, ?> models = models(modeled);
        if (models == null) {
            return null;
        }
        Object key = findKey(models, normalize(modelId));
        if (key == null) {
            return null;
        }
        Object active = models.get(key);
        if (active == null) {
            return null;
        }
        return activeGetAnimationHandler.invoke(active);
    }

    private boolean destroyModel(Object modeled, Object key) throws ReflectiveOperationException {
        Object result = modeledRemoveModel.invoke(modeled, key);
        if (result instanceof Optional<?> optional && optional.isPresent()) {
            destroyQuietly(optional.get());
            return true;
        }
        return false;
    }

    private Map<?, ?> models(Object modeled) throws ReflectiveOperationException {
        Object value = modeledGetModels.invoke(modeled);
        return value instanceof Map<?, ?> map ? map : null;
    }

    private void destroyQuietly(Object active) {
        if (active == null || activeDestroy == null) {
            return;
        }
        try {
            activeDestroy.invoke(active);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            debug("destroy", exception);
        }
    }

    private void debug(String action, Exception exception) {
        if (plugin == null) {
            return;
        }
        Throwable cause = exception instanceof InvocationTargetException invocation
                && invocation.getCause() != null ? invocation.getCause() : exception;
        plugin.getLogger().fine("ModelEngine " + action + " failed: " + cause);
    }

    private static Object findKey(Map<?, ?> models, String normalizedId) {
        if (models.containsKey(normalizedId)) {
            return normalizedId;
        }
        for (Object key : models.keySet()) {
            if (key != null && key.toString().equalsIgnoreCase(normalizedId)) {
                return key;
            }
        }
        return null;
    }

    private static String normalize(String modelId) {
        return modelId.trim().toLowerCase(Locale.ROOT);
    }
}
