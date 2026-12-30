package io.fytchj.darksnow.core.script.runtime;

import io.fytchj.darksnow.core.script.ast.Ast;
import io.fytchj.darksnow.core.script.builtins.Builtins;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.entity.Player;

/**
 * Resumable interpreter for a compiled DarkScript.
 *
 * <p>Execution is driven by an explicit frame stack, so {@code wait} suspends
 * without threads: the scheduler simply calls {@link #resume()} later.</p>
 */
public final class Execution {

    private sealed interface Frame permits BlockFrame, ForFrame, ForEachFrame, RepeatFrame, WhileFrame, FunctionFrame, RunScriptFrame {
    }

    private static final class BlockFrame implements Frame {
        final List<Ast.Stmt> body;
        int pc;

        BlockFrame(List<Ast.Stmt> body) {
            this.body = body;
        }
    }

    private static final class ForFrame implements Frame {
        final String variable;
        final Iterator<?> iterator;
        final Ast.Block body;

        ForFrame(String variable, Iterator<?> iterator, Ast.Block body) {
            this.variable = variable;
            this.iterator = iterator;
            this.body = body;
        }
    }

    private static final class ForEachFrame implements Frame {
        final String valueVariable;
        final String keyVariable;
        final String indexVariable;
        final Ast.Block body;
        final Iterator<?> iterator;
        final boolean mapEntries;
        int nextIndex = 1;

        ForEachFrame(String valueVariable, String keyVariable, String indexVariable,
                     Ast.Block body, Iterator<?> iterator, boolean mapEntries) {
            this.valueVariable = valueVariable;
            this.keyVariable = keyVariable;
            this.indexVariable = indexVariable;
            this.body = body;
            this.iterator = iterator;
            this.mapEntries = mapEntries;
        }
    }

    private static final class RepeatFrame implements Frame {
        final String valueVariable;
        final Ast.Block body;
        int remaining;
        double current;

        RepeatFrame(String valueVariable, Ast.Block body, int remaining, double start) {
            this.valueVariable = valueVariable;
            this.body = body;
            this.remaining = remaining;
            this.current = start;
        }
    }

    private static final class WhileFrame implements Frame {
        final Ast.Expr condition;
        final Ast.Block body;

        WhileFrame(Ast.Expr condition, Ast.Block body) {
            this.condition = condition;
            this.body = body;
        }
    }

    private static final class FunctionFrame implements Frame {
        final String resultVariable;

        FunctionFrame(String resultVariable) {
            this.resultVariable = resultVariable;
        }
    }

    /**
     * Boundary of a nested script started by {@code run} (Denizen) / a
     * script-to-script call. Owns the pushed scope, script name, args and
     * player override; on exit writes the returned value into the caller's
     * {@code determine} variable.
     */
    private static final class RunScriptFrame implements Frame {
        final CompiledScript previousScript;
        final String determineVariable;

        RunScriptFrame(CompiledScript previousScript, String determineVariable) {
            this.previousScript = previousScript;
            this.determineVariable = determineVariable;
        }
    }

    private final ScriptEngine engine;
    private final ScriptContext context;
    private final Deque<Frame> frames = new ArrayDeque<>();
    private CompiledScript currentScript;

    private boolean finished;
    private int steps;
    private long deadlineNanos;

    Execution(ScriptEngine engine, CompiledScript script, ScriptContext context) {
        this.engine = engine;
        this.currentScript = script;
        this.context = context;
    }

    void startMain() {
        frames.push(new BlockFrame(currentScript.main().statements()));
        run();
    }

    void startFunction(Ast.FunctionDef function, List<Object> args) {
        context.pushScope();
        context.pushArgs(args);
        for (int i = 0; i < function.params().size(); i++) {
            context.set(function.params().get(i), i < args.size() ? args.get(i) : null);
        }
        frames.push(new FunctionFrame(null));
        frames.push(new BlockFrame(function.body().statements()));
        run();
    }

    void startEvent(Ast.Block body) {
        frames.push(new BlockFrame(body.statements()));
        run();
    }

    public void resume() {
        if (!finished) {
            run();
        }
    }

    public boolean isFinished() {
        return finished;
    }

    Object evaluateExpression(Ast.Expr expression) {
        return eval(expression);
    }

    private void run() {
        if (finished) {
            return;
        }
        steps = 0;
        deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(engine.timeoutMs());
        try {
            loop();
        } catch (ScriptRuntimeException exception) {
            fail(exception.getMessage());
        } catch (RuntimeException exception) {
            fail("Internal error: " + exception);
        }
    }

    private void loop() {
        while (!finished && !frames.isEmpty()) {
            if (++steps > engine.maxSteps()) {
                throw new ScriptRuntimeException("Step limit exceeded (" + engine.maxSteps() + ")");
            }
            if ((steps & 255) == 0 && System.nanoTime() > deadlineNanos) {
                throw new ScriptRuntimeException("Execution timed out after " + engine.timeoutMs() + " ms");
            }

            Frame frame = frames.peek();
            if (frame instanceof BlockFrame block) {
                if (block.pc >= block.body.size()) {
                    frames.pop();
                    continue;
                }
                Ast.Stmt statement = block.body.get(block.pc++);
                if (execute(statement)) {
                    return;
                }
            } else if (frame instanceof ForFrame forFrame) {
                if (!forFrame.iterator.hasNext()) {
                    frames.pop();
                    continue;
                }
                context.set(forFrame.variable, forFrame.iterator.next());
                frames.push(new BlockFrame(forFrame.body.statements()));
            } else if (frame instanceof ForEachFrame forEach) {
                if (!forEach.iterator.hasNext()) {
                    frames.pop();
                    continue;
                }
                Object next = forEach.iterator.next();
                if (forEach.mapEntries) {
                    Map.Entry<?, ?> entry = (Map.Entry<?, ?>) next;
                    if (forEach.keyVariable != null) {
                        context.set(forEach.keyVariable, entry.getKey());
                    }
                    context.set(forEach.valueVariable, entry.getValue());
                } else {
                    context.set(forEach.valueVariable, next);
                }
                if (forEach.indexVariable != null) {
                    context.set(forEach.indexVariable, (double) forEach.nextIndex);
                }
                forEach.nextIndex++;
                frames.push(new BlockFrame(forEach.body.statements()));
            } else if (frame instanceof RepeatFrame repeatFrame) {
                if (repeatFrame.remaining <= 0) {
                    frames.pop();
                    continue;
                }
                repeatFrame.remaining--;
                context.set(repeatFrame.valueVariable, repeatFrame.current);
                repeatFrame.current += 1.0;
                frames.push(new BlockFrame(repeatFrame.body.statements()));
            } else if (frame instanceof WhileFrame whileFrame) {
                if (!Values.truthy(eval(whileFrame.condition))) {
                    frames.pop();
                    continue;
                }
                frames.push(new BlockFrame(whileFrame.body.statements()));
            } else if (frame instanceof FunctionFrame functionFrame) {
                frames.pop();
                context.popArgs();
                context.popScope();
                if (functionFrame.resultVariable != null) {
                    context.set(functionFrame.resultVariable, null);
                }
            } else if (frame instanceof RunScriptFrame runFrame) {
                frames.pop();
                finishRun(runFrame, null);
            }
        }
        if (frames.isEmpty()) {
            finished = true;
        }
    }

    /**
     * @return true when the loop must stop (wait scheduled or script finished)
     */
    private boolean execute(Ast.Stmt statement) {
        if (statement instanceof Ast.Assign assign) {
            context.set(assign.name(), eval(assign.value()));
            return false;
        }
        if (statement instanceof Ast.ExprStmt exprStmt) {
            // Bare "foo(...)" in statement position is a script function call
            // (kept compatible with older scripts that omit the "call" keyword).
            if (exprStmt.expr() instanceof Ast.Call call && currentScript.function(call.name()) != null) {
                executeCall(new Ast.CallStmt(call.name(), call.args(), null));
            } else {
                eval(exprStmt.expr());
            }
            return false;
        }
        if (statement instanceof Ast.Say say) {
            engine.builtins().invoke("say", context, List.of(eval(say.value())));
            return false;
        }
        if (statement instanceof Ast.CallStmt callStmt) {
            executeCall(callStmt);
            return false;
        }
        if (statement instanceof Ast.RunScript runStmt) {
            executeRun(runStmt);
            return false;
        }
        if (statement instanceof Ast.If ifStmt) {
            for (Ast.Branch branch : ifStmt.branches()) {
                if (Values.truthy(eval(branch.condition()))) {
                    frames.push(new BlockFrame(branch.body().statements()));
                    return false;
                }
            }
            if (ifStmt.elseBody() != null) {
                frames.push(new BlockFrame(ifStmt.elseBody().statements()));
            }
            return false;
        }
        if (statement instanceof Ast.For forStmt) {
            Object iterable = eval(forStmt.iterable());
            Iterator<?> iterator;
            if (iterable == null) {
                iterator = Collections.emptyIterator();
            } else if (iterable instanceof Iterable<?> collection) {
                iterator = collection.iterator();
            } else if (iterable instanceof Object[] array) {
                iterator = Arrays.asList(array).iterator();
            } else {
                throw new ScriptRuntimeException("for expects a list, got " + Values.typeName(iterable));
            }
            frames.push(new ForFrame(forStmt.variable(), iterator, forStmt.body()));
            return false;
        }
        if (statement instanceof Ast.While whileStmt) {
            frames.push(new WhileFrame(whileStmt.condition(), whileStmt.body()));
            return false;
        }
        if (statement instanceof Ast.ForEach forEachStmt) {
            Object iterable = eval(forEachStmt.iterable());
            Iterator<?> iterator;
            boolean mapEntries = false;
            if (iterable instanceof Map<?, ?> map) {
                iterator = map.entrySet().iterator();
                mapEntries = true;
            } else if (iterable == null) {
                iterator = Collections.emptyIterator();
            } else if (iterable instanceof Iterable<?> collection) {
                iterator = collection.iterator();
            } else if (iterable instanceof Object[] array) {
                iterator = Arrays.asList(array).iterator();
            } else {
                iterator = Collections.singletonList(iterable).iterator();
            }
            frames.push(new ForEachFrame(forEachStmt.valueVariable(), forEachStmt.keyVariable(),
                    forEachStmt.indexVariable(), forEachStmt.body(), iterator, mapEntries));
            return false;
        }
        if (statement instanceof Ast.Group group) {
            frames.push(new BlockFrame(group.body().statements()));
            return false;
        }
        if (statement instanceof Ast.Random randomStmt) {
            List<Ast.Block> branches = randomStmt.branches();
            if (branches.isEmpty()) return false;
            Ast.Block branch = branches.get(ThreadLocalRandom.current().nextInt(branches.size()));
            frames.push(new BlockFrame(branch.statements()));
            return false;
        }
        if (statement instanceof Ast.Repeat repeatStmt) {
            int count = Math.max(0, Values.asInt(eval(repeatStmt.count())));
            if (count <= 0) {
                return false;
            }
            double start = repeatStmt.from() != null ? Values.asDouble(eval(repeatStmt.from())) : 1.0;
            frames.push(new RepeatFrame(repeatStmt.valueVariable(), repeatStmt.body(), count, start));
            return false;
        }
        if (statement instanceof Ast.Wait waitStmt) {
            int ticks = Math.max(1, Math.min(72_000, Values.asInt(eval(waitStmt.ticks()))));
            engine.scheduler().schedule(this, ticks);
            return true;
        }
        if (statement instanceof Ast.Return returnStmt) {
            Object value = returnStmt.value() != null ? eval(returnStmt.value()) : null;
            while (!frames.isEmpty()) {
                Frame frame = frames.pop();
                if (frame instanceof FunctionFrame functionFrame) {
                    context.popArgs();
                    context.popScope();
                    if (functionFrame.resultVariable != null) {
                        context.set(functionFrame.resultVariable, value);
                    }
                    return false;
                }
                if (frame instanceof RunScriptFrame runFrame) {
                    finishRun(runFrame, value);
                    return false;
                }
            }
            finished = true;
            return true;
        }
        if (statement instanceof Ast.Break) {
            jumpLoop(true);
            return false;
        }
        if (statement instanceof Ast.Continue) {
            jumpLoop(false);
            return false;
        }
        throw new ScriptRuntimeException("Unknown statement " + statement.getClass().getSimpleName());
    }

    private void executeCall(Ast.CallStmt call) {
        Ast.FunctionDef function = currentScript.function(call.name());
        if (function != null) {
            List<Object> args = evalArgs(call.args());
            context.pushScope();
            context.pushArgs(args);
            for (int i = 0; i < function.params().size(); i++) {
                context.set(function.params().get(i), i < args.size() ? args.get(i) : null);
            }
            frames.push(new FunctionFrame(call.resultVariable()));
            frames.push(new BlockFrame(function.body().statements()));
            return;
        }
        Builtins.Builtin builtin = engine.builtins().function(call.name());
        if (builtin != null) {
            Object result = builtin.invoke(context, evalArgs(call.args()));
            if (call.resultVariable() != null) {
                context.set(call.resultVariable(), result);
            }
            return;
        }
        throw new ScriptRuntimeException("Unknown function '" + call.name() + "'");
    }

    private void executeRun(Ast.RunScript run) {
        CompiledScript target = engine.scripts().get(run.scriptName());
        if (target == null) {
            throw new ScriptRuntimeException("Script '" + run.scriptName() + "' was not found");
        }
        // All expressions are evaluated in the caller's scope.
        Map<String, Object> definitions = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Ast.Expr> entry : run.definitions().entrySet()) {
            definitions.put(entry.getKey(), eval(entry.getValue()));
        }
        List<Object> args = evalArgs(run.args());
        PlayerOverride override = evalPlayerOverride(run.asPlayer());

        context.pushScope();
        for (Map.Entry<String, Object> entry : definitions.entrySet()) {
            context.set(entry.getKey(), entry.getValue());
        }
        context.pushScriptName(target.name());
        context.pushArgs(args);
        context.pushPlayer(override.player() != null ? override.player() : context.player());

        CompiledScript previous = currentScript;
        frames.push(new RunScriptFrame(previous, run.determineVariable()));
        frames.push(new BlockFrame(target.main().statements()));
        currentScript = target;
    }

    private record PlayerOverride(Player player) {
    }

    private PlayerOverride evalPlayerOverride(Ast.Expr expression) {
        if (expression == null) {
            return new PlayerOverride(null);
        }
        Object value = eval(expression);
        if (!(value instanceof Player player)) {
            throw new ScriptRuntimeException("run 'as:' expects a player, got " + Values.typeName(value));
        }
        return new PlayerOverride(player);
    }

    private void finishRun(RunScriptFrame frame, Object value) {
        context.popScope();
        context.popScriptName();
        context.popArgs();
        context.popPlayer();
        currentScript = frame.previousScript;
        if (frame.determineVariable != null) {
            context.set(frame.determineVariable, value);
        }
    }

    /**
     * Leaves loop bodies for {@code break}/{@code continue} without crossing a
     * function or nested-script boundary, so pushed scopes are never leaked.
     */
    private void jumpLoop(boolean exitLoop) {
        while (!frames.isEmpty()) {
            Frame frame = frames.peek();
            if (frame instanceof ForFrame || frame instanceof ForEachFrame
                    || frame instanceof RepeatFrame || frame instanceof WhileFrame) {
                if (exitLoop) {
                    frames.pop();
                }
                return;
            }
            if (frame instanceof FunctionFrame || frame instanceof RunScriptFrame) {
                break;
            }
            frames.pop();
        }
        throw new ScriptRuntimeException((exitLoop ? "break" : "continue") + " outside a loop");
    }

    private List<Object> evalArgs(List<Ast.Expr> expressions) {
        int size = expressions.size();
        if (size == 0) {
            return List.of();
        }
        if (size == 1) {
            return Collections.singletonList(eval(expressions.get(0)));
        }
        List<Object> values = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            values.add(eval(expressions.get(i)));
        }
        return values;
    }

    private Object eval(Ast.Expr expression) {
        if (expression instanceof Ast.Literal literal) {
            return literal.value();
        }
        if (expression instanceof Ast.Variable variable) {
            Object value = context.resolve(variable.name());
            if (value == ScriptContext.MISSING) {
                throw new ScriptRuntimeException("Unknown variable '" + variable.name() + "'");
            }
            return value;
        }
        if (expression instanceof Ast.Member member) {
            return Values.getProperty(eval(member.target()), member.name());
        }
        if (expression instanceof Ast.Index index) {
            return index(eval(index.target()), eval(index.index()));
        }
        if (expression instanceof Ast.Unary unary) {
            Object value = eval(unary.operand());
            return switch (unary.operator()) {
                case "-" -> -Values.asDouble(value);
                case "+" -> Values.asDouble(value);
                case "not" -> !Values.truthy(value);
                default -> throw new ScriptRuntimeException("Unknown unary operator " + unary.operator());
            };
        }
        if (expression instanceof Ast.Binary binary) {
            if ("and".equals(binary.operator())) {
                if (!Values.truthy(eval(binary.left()))) {
                    return Boolean.FALSE;
                }
                return Values.truthy(eval(binary.right()));
            }
            if ("or".equals(binary.operator())) {
                if (Values.truthy(eval(binary.left()))) {
                    return Boolean.TRUE;
                }
                return Values.truthy(eval(binary.right()));
            }
            Object left = eval(binary.left());
            Object right = eval(binary.right());
            return Values.binary(binary.operator(), left, right);
        }
        if (expression instanceof Ast.Call call) {
            Builtins.Builtin builtin = engine.builtins().function(call.name());
            if (builtin != null) {
                return builtin.invoke(context, evalArgs(call.args()));
            }
            if (currentScript.function(call.name()) != null) {
                throw new ScriptRuntimeException("Script function '" + call.name()
                        + "' cannot be used inside an expression; call it as a statement or use 'let v = call "
                        + call.name() + "(...)'");
            }
            throw new ScriptRuntimeException("Unknown function '" + call.name() + "'");
        }
        if (expression instanceof Ast.ListExpr listExpr) {
            List<Object> values = new ArrayList<>(listExpr.elements().size());
            for (Ast.Expr element : listExpr.elements()) {
                values.add(eval(element));
            }
            return values;
        }
        if (expression instanceof Ast.Interpolated interpolated) {
            StringBuilder builder = new StringBuilder();
            for (Object part : interpolated.parts()) {
                if (part instanceof String text) {
                    builder.append(text);
                } else if (part instanceof Ast.Expr inner) {
                    builder.append(Values.toDisplayString(eval(inner)));
                }
            }
            return builder.toString();
        }
        throw new ScriptRuntimeException("Unknown expression " + expression.getClass().getSimpleName());
    }

    private static Object index(Object target, Object index) {
        if (target == null) {
            throw new ScriptRuntimeException("Cannot index null");
        }
        if (target instanceof List<?> list) {
            int position = Values.asInt(index);
            if (position < 0) {
                position += list.size();
            }
            if (position < 0 || position >= list.size()) {
                throw new ScriptRuntimeException("List index " + Values.asInt(index) + " out of bounds (size "
                        + list.size() + ")");
            }
            return list.get(position);
        }
        if (target instanceof Map<?, ?> map) {
            return map.get(index);
        }
        if (target instanceof String text) {
            int position = Values.asInt(index);
            if (position < 0 || position >= text.length()) {
                throw new ScriptRuntimeException("String index " + position + " out of bounds");
            }
            return String.valueOf(text.charAt(position));
        }
        throw new ScriptRuntimeException("Cannot index " + Values.typeName(target));
    }

    private void fail(String message) {
        engine.reportError(currentScript, context, message);
        frames.clear();
        finished = true;
    }
}