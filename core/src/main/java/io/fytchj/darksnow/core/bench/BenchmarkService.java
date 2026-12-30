package io.fytchj.darksnow.core.bench;

import io.fytchj.darksnow.core.script.parser.ParsedScript;
import io.fytchj.darksnow.core.script.parser.Parser;
import io.fytchj.darksnow.core.script.runtime.CompiledScript;
import io.fytchj.darksnow.core.script.runtime.ScriptContext;
import io.fytchj.darksnow.core.script.runtime.ScriptEngine;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.bukkit.plugin.Plugin;

/**
 * Small benchmark used by {@code /ds bench}.
 *
 * <p>Two shapes are measured: a realistic passive ability body and a
 * deliberately heavy loop. The 100-run figure uses the ability body, which is
 * the practical equivalent of 100 independent tick continuations. The
 * benchmark avoids Bukkit APIs so it can run without a player.</p>
 */
public final class BenchmarkService {

    private static final String ABILITY_SOURCE = """
            set souls = 3
            set damage = 4
            set target_health = 20
            set souls = min(10, souls + 1)
            set damage = damage * 1.15
            set target_health = target_health - damage
            if target_health <= 0:
                set souls = min(10, souls + 2)
            set ratio = clamp(damage / 10, 0, 1)
            set text = "souls=${souls} hp=${target_health} ratio=${ratio}"
            """;

    private static final String STRESS_SOURCE = """
            set total = 0
            set i = 0
            while i < 200:
                set total = total + i * 2
                if total % 3 == 0:
                    set total = total + 1
                set i = i + 1
            function work(value):
                return value * 2 + 1
            set j = 0
            while j < 20:
                call work(j)
                set j = j + 1
            set text = "total=${total}"
            """;

    private static final Path BENCH_FILE = Path.of("<benchmark>");

    private final Plugin plugin;
    private final ScriptEngine engine;

    public BenchmarkService(Plugin plugin, ScriptEngine engine) {
        this.plugin = plugin;
        this.engine = engine;
    }

    public Report run(int iterations) {
        int ops = Math.max(10, Math.min(10_000, iterations));
        long usedBefore = usedMemory();

        long started = System.nanoTime();
        for (int i = 0; i < ops; i++) {
            Parser.parse(ABILITY_SOURCE, "benchmark-ability");
        }
        long parseNanos = System.nanoTime() - started;

        CompiledScript ability = compile(ABILITY_SOURCE, "benchmark-ability");
        started = System.nanoTime();
        for (int i = 0; i < ops; i++) {
            engine.startMain(ability, context());
        }
        long abilityNanos = System.nanoTime() - started;

        CompiledScript stress = compile(STRESS_SOURCE, "benchmark-stress");
        int stressOps = Math.max(10, Math.min(500, ops / 2));
        started = System.nanoTime();
        for (int i = 0; i < stressOps; i++) {
            engine.startMain(stress, context());
        }
        long stressNanos = (System.nanoTime() - started) / stressOps;

        started = System.nanoTime();
        for (int i = 0; i < 100; i++) {
            engine.startMain(ability, context());
        }
        long hundredNanos = System.nanoTime() - started;

        long usedAfter = usedMemory();
        return new Report(ops, parseNanos / ops, abilityNanos / ops, stressNanos, hundredNanos,
                usedBefore, usedAfter, engine.maxSteps());
    }

    private CompiledScript compile(String source, String name) {
        ParsedScript parsed = Parser.parse(source, name);
        return CompiledScript.from(name, BENCH_FILE, parsed);
    }

    private ScriptContext context() {
        return new ScriptContext(plugin, "benchmark", null, null, null, null, null, List.of());
    }

    private static long usedMemory() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    public record Report(
            int iterations,
            long parseNanosPerOp,
            long abilityNanosPerOp,
            long stressNanosPerOp,
            long hundredNanos,
            long usedBefore,
            long usedAfter,
            int maxSteps
    ) {
        public String format() {
            return String.format(Locale.ROOT,
                    "parse %.3f ms/op | ability %.3f ms/op | stress %.3f ms/op | 100 runs %.3f ms (%.4f ms/run) | heap %d -> %d MB | step limit %d",
                    parseNanosPerOp / 1_000_000.0,
                    abilityNanosPerOp / 1_000_000.0,
                    stressNanosPerOp / 1_000_000.0,
                    hundredNanos / 1_000_000.0,
                    hundredNanos / 100.0 / 1_000_000.0,
                    usedBefore / (1024 * 1024),
                    usedAfter / (1024 * 1024),
                    maxSteps);
        }
    }
}