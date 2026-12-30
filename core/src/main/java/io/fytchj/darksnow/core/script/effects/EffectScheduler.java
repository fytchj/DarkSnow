package io.fytchj.darksnow.core.script.effects;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Tick-driven particle effects that are not tied to a script execution.
 *
 * <p>Waves expand smoothly with an ease-out curve (fast start, soft finish)
 * and use several concentric rings per tick so the front does not look like a
 * jumping circle.</p>
 */
public final class EffectScheduler {

    private final Plugin plugin;
    private final List<Wave> waves = new ArrayList<>();
    private BukkitTask task;

    public EffectScheduler(Plugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (task != null) {
            return;
        }
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        waves.clear();
    }

    /**
     * @param startRadius   radius at the first tick
     * @param endRadius     radius at the last tick
     * @param durationTicks animation length in ticks
     * @param points        particles per ring
     * @param rings         concentric rings per tick (smooth thickness)
     * @param yOffset       vertical offset from the center
     */
    public void wave(Particle particle,
                     Location center,
                     double startRadius,
                     double endRadius,
                     int durationTicks,
                     int points,
                     int rings,
                     double yOffset) {
        World world = center.getWorld();
        if (world == null) {
            return;
        }
        waves.add(new Wave(
                world,
                particle,
                center.clone(),
                Math.max(0.0, startRadius),
                Math.max(0.0, endRadius),
                Math.max(1, durationTicks),
                Math.max(1, Math.min(128, points)),
                Math.max(1, Math.min(8, rings)),
                yOffset
        ));
    }

    public int activeWaves() {
        return waves.size();
    }

    private void tick() {
        if (waves.isEmpty()) {
            return;
        }
        Iterator<Wave> iterator = waves.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().tick()) {
                iterator.remove();
            }
        }
    }

    private static final class Wave {
        private final World world;
        private final Particle particle;
        private final Location center;
        private final double startRadius;
        private final double endRadius;
        private final int duration;
        private final int points;
        private final int rings;
        private final double yOffset;
        private final double[] cosines;
        private final double[] sines;
        private int elapsed;

        private Wave(World world,
                     Particle particle,
                     Location center,
                     double startRadius,
                     double endRadius,
                     int duration,
                     int points,
                     int rings,
                     double yOffset) {
            this.world = world;
            this.particle = particle;
            this.center = center;
            this.startRadius = startRadius;
            this.endRadius = endRadius;
            this.duration = duration;
            this.points = points;
            this.rings = rings;
            this.yOffset = yOffset;
            this.cosines = new double[points];
            this.sines = new double[points];
            for (int i = 0; i < points; i++) {
                double angle = (Math.PI * 2.0 * i) / points;
                cosines[i] = Math.cos(angle);
                sines[i] = Math.sin(angle);
            }
        }

        private boolean tick() {
            double previous = elapsed == 0 ? 0.0 : ease((elapsed - 1) / (double) duration);
            elapsed++;
            double current = ease(elapsed / (double) duration);

            double from = startRadius + (endRadius - startRadius) * previous;
            double to = startRadius + (endRadius - startRadius) * current;

            double y = center.getY() + yOffset;
            for (int ring = 0; ring < rings; ring++) {
                double fraction = rings == 1 ? 1.0 : ring / (double) (rings - 1);
                double radius = from + (to - from) * fraction;
                for (int point = 0; point < points; point++) {
                    double x = center.getX() + cosines[point] * radius;
                    double z = center.getZ() + sines[point] * radius;
                    world.spawnParticle(particle, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
                }
            }
            return elapsed >= duration;
        }

        private static double ease(double progress) {
            double p = Math.max(0.0, Math.min(1.0, progress));
            // Fast start, smooth finish.
            return 1.0 - Math.pow(1.0 - p, 3.0);
        }
    }
}