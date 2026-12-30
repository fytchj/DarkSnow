package io.fytchj.darksnow.core.script.parser;

import java.util.ArrayList;
import java.util.List;

/**
 * Tokenizer for DarkScript expressions.
 */
final class Lexer {

    private final String input;
    private int position;

    Lexer(String input) {
        this.input = input;
    }

    List<Token> tokenize() {
        List<Token> tokens = new ArrayList<>();
        while (true) {
            skipWhitespace();
            if (position >= input.length()) {
                tokens.add(new Token(TokenType.EOF, "", null, position));
                return tokens;
            }

            int start = position;
            char c = input.charAt(position);

            if (Character.isDigit(c) || (c == '.' && position + 1 < input.length()
                    && Character.isDigit(input.charAt(position + 1)))) {
                tokens.add(readNumber(start));
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                position++;
                while (position < input.length()) {
                    char next = input.charAt(position);
                    if (Character.isLetterOrDigit(next) || next == '_') {
                        position++;
                    } else {
                        break;
                    }
                }
                String text = input.substring(start, position);
                tokens.add(new Token(TokenType.IDENT, text, text, start));
                continue;
            }
            if (c == '"' || c == '\'') {
                tokens.add(readString(start, c));
                continue;
            }

            switch (c) {
                case '(' -> { position++; tokens.add(new Token(TokenType.LPAREN, "(", null, start)); }
                case ')' -> { position++; tokens.add(new Token(TokenType.RPAREN, ")", null, start)); }
                case '[' -> { position++; tokens.add(new Token(TokenType.LBRACKET, "[", null, start)); }
                case ']' -> { position++; tokens.add(new Token(TokenType.RBRACKET, "]", null, start)); }
                case ',' -> { position++; tokens.add(new Token(TokenType.COMMA, ",", null, start)); }
                case '.' -> { position++; tokens.add(new Token(TokenType.DOT, ".", null, start)); }
                case '+' -> { position++; tokens.add(new Token(TokenType.PLUS, "+", null, start)); }
                case '-' -> { position++; tokens.add(new Token(TokenType.MINUS, "-", null, start)); }
                case '*' -> { position++; tokens.add(new Token(TokenType.STAR, "*", null, start)); }
                case '/' -> { position++; tokens.add(new Token(TokenType.SLASH, "/", null, start)); }
                case '%' -> { position++; tokens.add(new Token(TokenType.PERCENT, "%", null, start)); }
                case '=' -> {
                    if (peek('=')) {
                        position += 2;
                        tokens.add(new Token(TokenType.EQEQ, "==", null, start));
                    } else {
                        position++;
                        tokens.add(new Token(TokenType.EQ, "=", null, start));
                    }
                }
                case '!' -> {
                    if (peek('=')) {
                        position += 2;
                        tokens.add(new Token(TokenType.NEQ, "!=", null, start));
                    } else {
                        position++;
                        tokens.add(new Token(TokenType.NOT, "!", null, start));
                    }
                }
                case '<' -> {
                    if (peek('=')) {
                        position += 2;
                        tokens.add(new Token(TokenType.LTE, "<=", null, start));
                    } else {
                        position++;
                        tokens.add(new Token(TokenType.LT, "<", null, start));
                    }
                }
                case '>' -> {
                    if (peek('=')) {
                        position += 2;
                        tokens.add(new Token(TokenType.GTE, ">=", null, start));
                    } else {
                        position++;
                        tokens.add(new Token(TokenType.GT, ">", null, start));
                    }
                }
                case '&' -> {
                    if (peek('&')) {
                        position += 2;
                        tokens.add(new Token(TokenType.AND, "&&", null, start));
                    } else {
                        throw error("Unexpected '&' at " + start);
                    }
                }
                case '|' -> {
                    if (peek('|')) {
                        position += 2;
                        tokens.add(new Token(TokenType.OR, "||", null, start));
                    } else {
                        throw error("Unexpected '|' at " + start);
                    }
                }
                default -> throw error("Unexpected character '" + c + "' at " + start);
            }
        }
    }

    private Token readNumber(int start) {
        boolean seenDot = false;
        while (position < input.length()) {
            char c = input.charAt(position);
            if (Character.isDigit(c)) {
                position++;
            } else if (c == '.' && !seenDot) {
                seenDot = true;
                position++;
            } else {
                break;
            }
        }
        String text = input.substring(start, position);
        try {
            return new Token(TokenType.NUMBER, text, Double.parseDouble(text), start);
        } catch (NumberFormatException exception) {
            throw error("Invalid number '" + text + "' at " + start);
        }
    }

    private Token readString(int start, char quote) {
        position++;
        StringBuilder value = new StringBuilder();
        while (position < input.length()) {
            char c = input.charAt(position++);
            if (c == quote) {
                String raw = value.toString();
                return new Token(TokenType.STRING, input.substring(start, position), raw, start);
            }
            if (c == '\\') {
                if (position >= input.length()) {
                    throw error("Unterminated escape in string at " + start);
                }
                char escaped = input.charAt(position++);
                switch (escaped) {
                    case 'n' -> value.append('\n');
                    case 't' -> value.append('\t');
                    case 'r' -> value.append('\r');
                    case '"' -> value.append('"');
                    case '\'' -> value.append('\'');
                    case '\\' -> value.append('\\');
                    case '$' -> value.append('\u0001');
                    default -> value.append(escaped);
                }
            } else {
                value.append(c);
            }
        }
        throw error("Unterminated string starting at " + start);
    }

    private boolean peek(char expected) {
        return position + 1 < input.length() && input.charAt(position + 1) == expected;
    }

    private void skipWhitespace() {
        while (position < input.length() && Character.isWhitespace(input.charAt(position))) {
            position++;
        }
    }

    private ScriptParseException error(String message) {
        return new ScriptParseException(message);
    }
}