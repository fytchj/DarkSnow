package io.fytchj.darksnow.core.script.runtime;

import io.fytchj.darksnow.core.script.ast.Ast;
import io.fytchj.darksnow.core.script.parser.ParsedScript;
import java.nio.file.Path;
import java.util.Map;

public record CompiledScript(
        String name,
        Path file,
        Map<String, Ast.FunctionDef> functions,
        Map<String, Ast.Block> events,
        Ast.Block main,
        boolean globalEvents
) {

    public static CompiledScript from(String name, Path file, ParsedScript parsed) {
        return from(name, file, parsed, false);
    }

    public static CompiledScript from(String name, Path file, ParsedScript parsed, boolean globalEvents) {
        return new CompiledScript(name, file, parsed.functions(), parsed.events(), parsed.main(), globalEvents);
    }

    public boolean hasMain() {
        return !main.statements().isEmpty();
    }

    public Ast.FunctionDef function(String name) {
        return functions.get(name);
    }

    public Ast.Block event(String canonicalTrigger) {
        return events.get(canonicalTrigger);
    }
}