package io.fytchj.darksnow.core.script.parser;

import io.fytchj.darksnow.core.script.ast.Ast;
import java.util.Map;

public record ParsedScript(
        Map<String, Ast.FunctionDef> functions,
        Map<String, Ast.Block> events,
        Ast.Block main
) {
}