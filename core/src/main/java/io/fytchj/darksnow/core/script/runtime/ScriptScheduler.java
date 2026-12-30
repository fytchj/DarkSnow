package io.fytchj.darksnow.core.script.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Lightweight tick scheduler. All {@code wait} continuations due in the same
 * tick are processed in one loop without allocating a Bukkit task per wait.
 */
public final class ScriptScheduler {

    private final Plugin plugin;
    private final Map<Long, List<Execution>> buckets = new HashMap<>();
    private BukkitTask task;
    private long currentTick;
    private boolean running;

    public ScriptScheduler(Plugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (running) {
            return;
        }
        running = true;
        currentTick = 0;
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void stop() {
        running = false;
        if (task != null) {
            task.cancel();
            task = null;
        }
        buckets.clear();
    }

    public boolean isRunning() {
        return running;
    }

    public long currentTick() {
        return currentTick;
    }

    public void schedule(Execution execution, long delayTicks) {
        if (!running) {
            return;
        }
        long dueTick = currentTick + Math.max(1L, delayTicks);
        buckets.computeIfAbsent(dueTick, key -> new ArrayList<>(4)).add(execution);
    }

    private void tick() {
        if (!running) {
            return;
        }
        currentTick++;
        List<Execution> due = buckets.remove(currentTick);
        if (due == null) {
            return;
        }
        for (Execution execution : due) {
            execution.resume();
        }
    }

    /**
     * Number of ticks that still have pending continuations.
     */
    public int pendingBuckets() {
        return buckets.size();
    }
}