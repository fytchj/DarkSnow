package io.fytchj.darksnow.core.script.parser;

public record Token(TokenType type, String text, Object value, int position) {
}