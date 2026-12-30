package io.fytchj.darksnow.core.script.builtins;

/**
 * Thread-local marker for damage caused by a DarkScript builtin.
 *
 * <p>Prevents {@code damage()} inside an ability from re-triggering passive
 * on-hit/on-damaged abilities of the same item.</p>
 */
public final class ScriptDamage {

    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private ScriptDamage() {
    }

    public static void enter() {
        DEPTH.set(DEPTH.get() + 1);
    }

    public static void exit() {
        int depth = DEPTH.get() - 1;
        if (depth <= 0) {
            DEPTH.remove();
        } else {
            DEPTH.set(depth);
        }
    }

    public static boolean isActive() {
        return DEPTH.get() > 0;
    }
}