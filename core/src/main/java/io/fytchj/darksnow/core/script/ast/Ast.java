package io.fytchj.darksnow.core.script.ast;

import java.util.List;
import java.util.Map;

/**
 * DarkScript abstract syntax tree.
 */
public final class Ast {

    private Ast() {
    }

    public sealed interface Expr permits Literal, Variable, Member, Index, Unary, Binary, Call, ListExpr, Interpolated {
    }

    public record Literal(Object value) implements Expr {
    }

    public record Variable(String name) implements Expr {
    }

    public record Member(Expr target, String name) implements Expr {
    }

    public record Index(Expr target, Expr index) implements Expr {
    }

    public record Unary(String operator, Expr operand) implements Expr {
    }

    public record Binary(String operator, Expr left, Expr right) implements Expr {
    }

    /**
     * Builtin function call in an expression. Script functions are invoked with
     * the {@link CallStmt} statement so they can suspend on {@code wait}.
     */
    public record Call(String name, List<Expr> args) implements Expr {
        public Call {
            args = List.copyOf(args);
        }
    }

    public record ListExpr(List<Expr> elements) implements Expr {
        public ListExpr {
            elements = List.copyOf(elements);
        }
    }

    /**
     * String with pre-compiled {@code ${...}} interpolation.
     * Parts are either {@link String} or {@link Expr}.
     */
    public record Interpolated(List<Object> parts) implements Expr {
        public Interpolated {
            parts = List.copyOf(parts);
        }
    }

    public sealed interface Stmt permits Assign, ExprStmt, Say, If, For, ForEach, Repeat, While, Wait, Return, Break, Continue, CallStmt, RunScript, Group, Random {
    }

    public record Assign(String name, Expr value) implements Stmt {
    }

    public record ExprStmt(Expr expr) implements Stmt {
    }

    public record Say(Expr value) implements Stmt {
    }

    public record Branch(Expr condition, Block body) {
    }

    public record If(List<Branch> branches, Block elseBody) implements Stmt {
        public If {
            branches = List.copyOf(branches);
        }
    }

    public record Block(List<Stmt> statements) {
        public Block {
            statements = List.copyOf(statements);
        }
    }

    public record For(String variable, Expr iterable, Block body) implements Stmt {
    }

    /**
     * Denizen {@code foreach}: iterates lists or maps, exposing the value
     * variable, an optional map key variable and a 1-based {@code loop_index}.
     */
    public record ForEach(String valueVariable,
                          String keyVariable,
                          String indexVariable,
                          Expr iterable,
                          Block body) implements Stmt {
    }

    /**
     * Denizen {@code repeat}: runs the body a fixed number of times, exposing
     * a counter variable starting at {@code from}.
     */
    public record Repeat(String valueVariable,
                         Expr count,
                         Expr from,
                         Block body) implements Stmt {
    }

    public record While(Expr condition, Block body) implements Stmt {
    }

    public record Wait(Expr ticks) implements Stmt {
    }

    public record Return(Expr value) implements Stmt {
    }

    public record Break() implements Stmt {
    }

    public record Continue() implements Stmt {
    }

    public record CallStmt(String name, List<Expr> args, String resultVariable) implements Stmt {
        public CallStmt {
            args = List.copyOf(args);
        }

        public CallStmt(String name, List<Expr> args) {
            this(name, args, null);
        }
    }

    /**
     * Runs another script's main body inside the current execution, so the
     * callee may {@code wait} and may return a value via {@code determine}
     * (Denizen) / {@code return <value>}.
     */
    public record RunScript(String scriptName,
                            Map<String, Expr> definitions,
                            List<Expr> args,
                            String determineVariable,
                            Expr asPlayer) implements Stmt {
        public RunScript {
            definitions = Map.copyOf(definitions);
            args = List.copyOf(args);
        }
    }

    /** Executes a nested list of statements in sequence (used by YAML block commands). */
    public record Group(Block body) implements Stmt {
    }

    /**
     * Denizen {@code random}: executes exactly one of the listed branches.
     */
    public record Random(List<Block> branches) implements Stmt {
        public Random {
            branches = List.copyOf(branches);
        }
    }

    public record FunctionDef(String name, List<String> params, Block body) {
        public FunctionDef {
            params = List.copyOf(params);
        }
    }
}