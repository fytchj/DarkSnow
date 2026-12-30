package io.fytchj.darksnow.core.script.runtime;

import io.fytchj.darksnow.core.script.ast.Ast;
import io.fytchj.darksnow.core.script.builtins.Builtins;
import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Facade that starts compiled scripts and reports runtime errors.
 */
public final class ScriptEngine {

    public enum RunResult {
        STARTED,
        NOT_FOUND,
        NO_ENTRY
    }

    private final Plugin plugin;
    private final ScriptRegistry scripts;
    private final ScriptScheduler scheduler;
    private final Builtins builtins;
    private final int maxSteps;
    private volatile int timeoutMs;

    public ScriptEngine(Plugin plugin, ScriptRegistry scripts, ScriptScheduler scheduler, Builtins builtins) {
        this.plugin = plugin;
        this.scripts = scripts;
        this.scheduler = scheduler;
        this.builtins = builtins;
        this.timeoutMs = 50;
        this.maxSteps = 100_000;
    }

    public void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = Math.max(1, timeoutMs);
    }

    public int timeoutMs() {
        return timeoutMs;
    }

    public int maxSteps() {
        return maxSteps;
    }

    public Plugin plugin() {
        return plugin;
    }

    public ScriptRegistry scripts() {
        return scripts;
    }

    public ScriptScheduler scheduler() {
        return scheduler;
    }

    public Builtins builtins() {
        return builtins;
    }

    public Execution startMain(CompiledScript script, ScriptContext context) {
        Execution execution = new Execution(this, script, context);
        execution.startMain();
        return execution;
    }

    public Execution startFunction(CompiledScript script, String functionName, ScriptContext context) {
        return startFunction(script, functionName, context, List.of());
    }

    public Execution startFunction(CompiledScript script, String functionName, ScriptContext context,
                                   List<Object> args) {
        Ast.FunctionDef function = script.function(functionName);
        if (function == null) {
            return null;
        }
        Execution execution = new Execution(this, script, context);
        execution.startFunction(function, args == null ? List.of() : args);
        return execution;
    }

    public Execution startEvent(CompiledScript script, String canonicalTrigger, ScriptContext context) {
        Ast.Block body = script.event(canonicalTrigger);
        if (body == null) {
            return null;
        }
        Execution execution = new Execution(this, script, context);
        execution.startEvent(body);
        return execution;
    }

    /**
     * Evaluates a single pre-compiled expression in the supplied context,
     * without starting any frames. Used by ability conditions.
     */
    public Object evaluate(CompiledScript script, ScriptContext context, Ast.Expr expression) {
        return new Execution(this, script, context).evaluateExpression(expression);
    }

    public RunResult runScript(String name, Player player, List<String> args) {
        CompiledScript script = scripts.get(name);
        if (script == null) {
            return RunResult.NOT_FOUND;
        }
        if (!script.hasMain()) {
            return RunResult.NO_ENTRY;
        }
        ScriptContext context = new ScriptContext(
                plugin,
                script.name(),
                player,
                null,
                null,
                null,
                null,
                args
        );
        startMain(script, context);
        return RunResult.STARTED;
    }

    void reportError(CompiledScript script, ScriptContext context, String message) {
        String who = context.player() == null ? "" : " (player=" + context.player().getName() + ")";
        plugin.getLogger().warning("DarkScript error in '" + script.name() + "'" + who + ": " + message);
    }
}