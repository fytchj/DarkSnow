package io.fytchj.darksnow.core.abilities;

import io.fytchj.darksnow.core.script.ast.Ast;
import java.util.Map;

/**
 * Ability bound to an item trigger in {@code items/*.yml}.
 */
public record AbilityDefinition(
        String id,
        String trigger,
        String script,
        String function,
        long cooldownTicks,
        String cooldownGroup,
        boolean requireTarget,
        Ast.Expr condition,
        Map<String, Object> placeholders
) {

    public AbilityDefinition {
        placeholders = Map.copyOf(placeholders);
    }
}