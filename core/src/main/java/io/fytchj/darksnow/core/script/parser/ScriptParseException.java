package io.fytchj.darksnow.core.script.parser;

public final class ScriptParseException extends RuntimeException {

    public ScriptParseException(String message) {
        super(message);
    }

    public ScriptParseException(String message, Throwable cause) {
        super(message, cause);
    }
}