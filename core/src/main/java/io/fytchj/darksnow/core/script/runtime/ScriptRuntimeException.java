package io.fytchj.darksnow.core.script.runtime;

public final class ScriptRuntimeException extends RuntimeException {

    public ScriptRuntimeException(String message) {
        super(message);
    }

    public ScriptRuntimeException(String message, Throwable cause) {
        super(message, cause);
    }
}