package io.fytchj.darksnow.core.script.parser;

import io.fytchj.darksnow.core.script.Triggers;
import io.fytchj.darksnow.core.script.ast.Ast;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Line-based recursive descent parser for DarkScript.
 *
 * <p>Indentation defines blocks. Expressions use a small Pratt-style
 * precedence chain. No external parser generator is used.</p>
 */
public final class Parser {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern ASSIGNMENT = Pattern.compile("^([A-Za-z_][A-Za-z0-9_]*)\\s*=(?!=)\\s*(.+)$");
    private static final Pattern COMPOUND_ASSIGNMENT =
            Pattern.compile("^([A-Za-z_][A-Za-z0-9_]*)\\s*(\\+=|-=|\\*=|/=|%=)\\s*(.+)$");
    private static final Pattern CALL_ASSIGNMENT =
            Pattern.compile("^([A-Za-z_][A-Za-z0-9_]*)\\s*=\\s*call\\s+(.+)$");
    private static final Pattern FOR_HEADER = Pattern.compile("^for\\s+([A-Za-z_][A-Za-z0-9_]*)\\s+in\\s+(.+)$");
    private static final Pattern FUNCTION_HEADER =
            Pattern.compile("^function\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*\\((.*)\\)$");

    private record Line(int indent, String text, int number) {
    }

    private final List<Line> lines;
    private final String sourceName;
    private int index;

    private Parser(List<Line> lines, String sourceName) {
        this.lines = lines;
        this.sourceName = sourceName;
    }

    public static ParsedScript parse(String source, String sourceName) {
        List<Line> lines = preprocess(source);
        return new Parser(lines, sourceName).parseScript();
    }

    public static Ast.Expr parseExpression(String source, String sourceName) {
        Parser parser = new Parser(List.of(), sourceName);
        return parser.parseExpressionSource(source, 1);
    }

    private static List<Line> preprocess(String source) {
        String[] rawLines = source.split("\\R", -1);
        List<Line> result = new ArrayList<>();
        for (int i = 0; i < rawLines.length; i++) {
            String raw = stripComment(rawLines[i]);
            if (raw.isBlank()) {
                continue;
            }
            int indent = 0;
            int pos = 0;
            while (pos < raw.length()) {
                char c = raw.charAt(pos);
                if (c == ' ') {
                    indent++;
                } else if (c == '\t') {
                    indent += 4;
                } else {
                    break;
                }
                pos++;
            }
            String text = raw.substring(pos).stripTrailing();
            if (!text.isEmpty()) {
                result.add(new Line(indent, text, i + 1));
            }
        }
        return result;
    }

    private static String stripComment(String line) {
        boolean inString = false;
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    inString = false;
                }
            } else if (c == '"' || c == '\'') {
                inString = true;
                quote = c;
            } else if (c == '#') {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private ParsedScript parseScript() {
        Map<String, Ast.FunctionDef> functions = new LinkedHashMap<>();
        Map<String, Ast.Block> events = new LinkedHashMap<>();
        List<Ast.Stmt> main = new ArrayList<>();

        while (index < lines.size()) {
            Line line = lines.get(index);
            if (line.indent != 0) {
                throw error(line, "Unexpected indentation");
            }
            if (line.text.equals("function") || line.text.startsWith("function ")) {
                index++;
                Ast.FunctionDef function = parseFunctionHeader(line);
                Ast.Block body = parseBlock(0, line);
                Ast.FunctionDef definition = new Ast.FunctionDef(function.name(), function.params(), body);
                if (functions.putIfAbsent(definition.name(), definition) != null) {
                    throw error(line, "Duplicate function '" + definition.name() + "'");
                }
            } else if (line.text.startsWith("on ")) {
                index++;
                String event = parseEventHeader(line);
                Ast.Block body = parseBlock(0, line);
                if (events.putIfAbsent(event, body) != null) {
                    throw error(line, "Duplicate event handler '" + event + "'");
                }
            } else {
                main.add(parseStatement(0));
            }
        }

        return new ParsedScript(Map.copyOf(functions), Map.copyOf(events), new Ast.Block(main));
    }

    private Ast.FunctionDef parseFunctionHeader(Line line) {
        String text = stripBlockColon(line);
        Matcher matcher = FUNCTION_HEADER.matcher(text);
        if (!matcher.matches()) {
            throw error(line, "Invalid function header");
        }
        String name = matcher.group(1);
        List<String> params = new ArrayList<>();
        String rawParams = matcher.group(2).trim();
        if (!rawParams.isEmpty()) {
            for (String rawParam : rawParams.split(",")) {
                String param = rawParam.trim();
                if (!IDENTIFIER.matcher(param).matches()) {
                    throw error(line, "Invalid parameter name '" + param + "'");
                }
                params.add(param);
            }
        }
        return new Ast.FunctionDef(name, params, new Ast.Block(List.of()));
    }

    private String parseEventHeader(Line line) {
        String text = stripBlockColon(line);
        if (!text.startsWith("on ")) {
            throw error(line, "Invalid event header");
        }
        String event = Triggers.canonical(text.substring(3));
        if (!Triggers.isKnown(event)) {
            throw error(line, "Unknown event '" + event + "'");
        }
        return event;
    }

    private Ast.Block parseBlock(int parentIndent, Line header) {
        if (index >= lines.size() || lines.get(index).indent <= parentIndent) {
            throw error(header, "Expected an indented block after '" + header.text + "'");
        }
        int blockIndent = lines.get(index).indent;
        List<Ast.Stmt> statements = new ArrayList<>();
        while (index < lines.size()) {
            Line line = lines.get(index);
            if (line.indent < blockIndent) {
                break;
            }
            if (line.indent > blockIndent) {
                throw error(line, "Unexpected indentation");
            }
            statements.add(parseStatement(blockIndent));
        }
        return new Ast.Block(statements);
    }

    private Ast.Stmt parseStatement(int indent) {
        Line line = lines.get(index);
        String text = line.text;

        if (text.startsWith("function ") || text.equals("function") || text.startsWith("on ")) {
            throw error(line, "Functions and events are only allowed at the top level");
        }
        if (text.startsWith("elif ") || text.equals("else:") || text.equals("else")) {
            throw error(line, "Unexpected '" + text + "'");
        }

        if (text.startsWith("if ")) {
            return parseIf(indent);
        }
        if (text.startsWith("for ")) {
            return parseFor(indent);
        }
        if (text.startsWith("while ")) {
            return parseWhile(indent);
        }
        if (text.endsWith(":")) {
            throw error(line, "Unknown block statement");
        }

        index++;

        if (text.startsWith("say ")) {
            return new Ast.Say(parseExpressionSource(text.substring(4).trim(), line.number));
        }
        if (text.equals("wait") || text.startsWith("wait ")) {
            String expression = text.length() > 4 ? text.substring(4).trim() : "";
            if (expression.isEmpty()) {
                throw error(line, "wait expects a tick count");
            }
            return new Ast.Wait(parseExpressionSource(expression, line.number));
        }
        if (text.startsWith("wait(")) {
            return new Ast.Wait(parseExpressionSource(text.substring(4).trim(), line.number));
        }
        if (text.equals("return")) {
            return new Ast.Return(null);
        }
        if (text.startsWith("return ")) {
            return new Ast.Return(parseExpressionSource(text.substring(7).trim(), line.number));
        }
        if (text.equals("break")) {
            return new Ast.Break();
        }
        if (text.equals("continue")) {
            return new Ast.Continue();
        }
        if (text.startsWith("call ")) {
            Ast.Expr expression = parseExpressionSource(text.substring(5).trim(), line.number);
            if (!(expression instanceof Ast.Call call)) {
                throw error(line, "call expects a function call");
            }
            return new Ast.CallStmt(call.name(), call.args());
        }
        if (text.startsWith("set ") || text.startsWith("let ")) {
            return parseAssignment(text.substring(text.indexOf(' ') + 1).trim(), line);
        }

        if (CALL_ASSIGNMENT.matcher(text).matches()
                || COMPOUND_ASSIGNMENT.matcher(text).matches()
                || ASSIGNMENT.matcher(text).matches()) {
            return parseAssignment(text, line);
        }

        return new Ast.ExprStmt(parseExpressionSource(text, line.number));
    }

    private Ast.Stmt parseAssignment(String text, Line line) {
        Matcher callMatcher = CALL_ASSIGNMENT.matcher(text);
        if (callMatcher.matches()) {
            Ast.Expr expression = parseExpressionSource(callMatcher.group(2).trim(), line.number);
            if (!(expression instanceof Ast.Call call)) {
                throw error(line, "Expected a function call after 'call'");
            }
            return new Ast.CallStmt(call.name(), call.args(), callMatcher.group(1));
        }
        Matcher compound = COMPOUND_ASSIGNMENT.matcher(text);
        if (compound.matches()) {
            String operator = compound.group(2).substring(0, 1);
            return new Ast.Assign(compound.group(1), new Ast.Binary(
                    operator,
                    new Ast.Variable(compound.group(1)),
                    parseExpressionSource(compound.group(3).trim(), line.number)
            ));
        }
        Matcher matcher = ASSIGNMENT.matcher(text);
        if (!matcher.matches()) {
            throw error(line, "Invalid assignment");
        }
        return new Ast.Assign(matcher.group(1), parseExpressionSource(matcher.group(2).trim(), line.number));
    }

    private Ast.Stmt parseIf(int indent) {
        Line first = lines.get(index);
        List<Ast.Branch> branches = new ArrayList<>();
        index++;
        branches.add(new Ast.Branch(parseCondition(first, "if"), parseBlock(indent, first)));

        Ast.Block elseBody = null;
        while (index < lines.size()) {
            Line next = lines.get(index);
            if (next.indent != indent) {
                break;
            }
            if (next.text.startsWith("elif ")) {
                if (elseBody != null) {
                    throw error(next, "elif after else");
                }
                index++;
                branches.add(new Ast.Branch(parseCondition(next, "elif"), parseBlock(indent, next)));
            } else if (next.text.equals("else:") || next.text.equals("else")) {
                if (elseBody != null) {
                    throw error(next, "Duplicate else");
                }
                if (!next.text.endsWith(":")) {
                    throw error(next, "else must end with ':'");
                }
                index++;
                elseBody = parseBlock(indent, next);
            } else {
                break;
            }
        }
        return new Ast.If(branches, elseBody);
    }

    private Ast.Stmt parseFor(int indent) {
        Line line = lines.get(index);
        String headerText = stripBlockColon(line);
        Matcher matcher = FOR_HEADER.matcher(headerText);
        if (!matcher.matches()) {
            throw error(line, "Invalid for header, expected 'for name in list:'");
        }
        index++;
        Ast.Expr iterable = parseExpressionSource(matcher.group(2).trim(), line.number);
        return new Ast.For(matcher.group(1), iterable, parseBlock(indent, line));
    }

    private Ast.Stmt parseWhile(int indent) {
        Line line = lines.get(index);
        index++;
        Ast.Expr condition = parseCondition(line, "while");
        return new Ast.While(condition, parseBlock(indent, line));
    }

    private Ast.Expr parseCondition(Line line, String keyword) {
        String header = stripBlockColon(line);
        if (!header.startsWith(keyword + " ")) {
            throw error(line, "Invalid " + keyword + " header");
        }
        String expression = header.substring(keyword.length() + 1).trim();
        if (expression.isEmpty()) {
            throw error(line, "Empty condition");
        }
        return parseExpressionSource(expression, line.number);
    }

    private String stripBlockColon(Line line) {
        if (!line.text.endsWith(":")) {
            throw error(line, "Expected ':' at the end of the line");
        }
        return line.text.substring(0, line.text.length() - 1).trim();
    }

    private Ast.Expr parseExpressionSource(String source, int lineNumber) {
        return new ExprParser(source, lineNumber).parse();
    }

    private ScriptParseException error(Line line, String message) {
        return new ScriptParseException("Line " + line.number + ": " + message + " [" + sourceName + "]");
    }

    /**
     * Parser for a single expression. Instances are independent so string
     * interpolation can recursively parse inner expressions.
     */
    private final class ExprParser {

        private final List<Token> tokens;
        private final int lineNumber;
        private int position;

        ExprParser(String source, int lineNumber) {
            this.tokens = new Lexer(source).tokenize();
            this.lineNumber = lineNumber;
        }

        Ast.Expr parse() {
            Ast.Expr expression = parseOr();
            Token extra = peek();
            if (extra.type() != TokenType.EOF) {
                throw error("Unexpected '" + extra.text() + "'");
            }
            return expression;
        }

        private Ast.Expr parseOr() {
            Ast.Expr left = parseAnd();
            while (match(TokenType.OR) || matchKeyword("or")) {
                left = new Ast.Binary("or", left, parseAnd());
            }
            return left;
        }

        private Ast.Expr parseAnd() {
            Ast.Expr left = parseNot();
            while (match(TokenType.AND) || matchKeyword("and")) {
                left = new Ast.Binary("and", left, parseNot());
            }
            return left;
        }

        /**
         * Keyword {@code not} binds looser than comparisons ({@code not a == b}
         * means {@code not (a == b)}), while {@code !} stays a tight unary.
         */
        private Ast.Expr parseNot() {
            if (match(TokenType.NOT) || matchKeyword("not")) {
                return new Ast.Unary("not", parseNot());
            }
            return parseEquality();
        }

        private Ast.Expr parseEquality() {
            Ast.Expr left = parseComparison();
            while (true) {
                if (match(TokenType.EQEQ)) {
                    left = new Ast.Binary("==", left, parseComparison());
                } else if (match(TokenType.NEQ)) {
                    left = new Ast.Binary("!=", left, parseComparison());
                } else {
                    return left;
                }
            }
        }

        private Ast.Expr parseComparison() {
            Ast.Expr left = parseAdditive();
            while (true) {
                if (match(TokenType.LT)) {
                    left = new Ast.Binary("<", left, parseAdditive());
                } else if (match(TokenType.LTE)) {
                    left = new Ast.Binary("<=", left, parseAdditive());
                } else if (match(TokenType.GT)) {
                    left = new Ast.Binary(">", left, parseAdditive());
                } else if (match(TokenType.GTE)) {
                    left = new Ast.Binary(">=", left, parseAdditive());
                } else {
                    return left;
                }
            }
        }

        private Ast.Expr parseAdditive() {
            Ast.Expr left = parseMultiplicative();
            while (true) {
                if (match(TokenType.PLUS)) {
                    left = new Ast.Binary("+", left, parseMultiplicative());
                } else if (match(TokenType.MINUS)) {
                    left = new Ast.Binary("-", left, parseMultiplicative());
                } else {
                    return left;
                }
            }
        }

        private Ast.Expr parseMultiplicative() {
            Ast.Expr left = parseUnary();
            while (true) {
                if (match(TokenType.STAR)) {
                    left = new Ast.Binary("*", left, parseUnary());
                } else if (match(TokenType.SLASH)) {
                    left = new Ast.Binary("/", left, parseUnary());
                } else if (match(TokenType.PERCENT)) {
                    left = new Ast.Binary("%", left, parseUnary());
                } else {
                    return left;
                }
            }
        }

        private Ast.Expr parseUnary() {
            if (match(TokenType.MINUS)) {
                return new Ast.Unary("-", parseUnary());
            }
            if (match(TokenType.PLUS)) {
                return new Ast.Unary("+", parseUnary());
            }
            if (match(TokenType.NOT)) {
                return new Ast.Unary("not", parseUnary());
            }
            return parsePostfix();
        }

        private Ast.Expr parsePostfix() {
            Ast.Expr expression = parsePrimary();
            while (true) {
                if (match(TokenType.DOT)) {
                    Token name = expect(TokenType.IDENT, "member name");
                    expression = new Ast.Member(expression, name.text());
                } else if (match(TokenType.LBRACKET)) {
                    Ast.Expr indexExpr = parseOr();
                    expect(TokenType.RBRACKET, "']'");
                    expression = new Ast.Index(expression, indexExpr);
                } else {
                    return expression;
                }
            }
        }

        private Ast.Expr parsePrimary() {
            Token token = peek();
            switch (token.type()) {
                case NUMBER -> {
                    advance();
                    return new Ast.Literal(token.value());
                }
                case STRING -> {
                    advance();
                    return parseString((String) token.value());
                }
                case IDENT -> {
                    advance();
                    String lower = token.text().toLowerCase(Locale.ROOT);
                    if (match(TokenType.LPAREN)) {
                        List<Ast.Expr> args = new ArrayList<>();
                        if (!check(TokenType.RPAREN)) {
                            do {
                                args.add(parseOr());
                            } while (match(TokenType.COMMA));
                        }
                        expect(TokenType.RPAREN, "')'");
                        return new Ast.Call(token.text(), args);
                    }
                    return switch (lower) {
                        case "true" -> new Ast.Literal(Boolean.TRUE);
                        case "false" -> new Ast.Literal(Boolean.FALSE);
                        case "null" -> new Ast.Literal(null);
                        default -> new Ast.Variable(token.text());
                    };
                }
                case LPAREN -> {
                    advance();
                    Ast.Expr expression = parseOr();
                    expect(TokenType.RPAREN, "')'");
                    return expression;
                }
                case LBRACKET -> {
                    advance();
                    List<Ast.Expr> elements = new ArrayList<>();
                    if (!check(TokenType.RBRACKET)) {
                        do {
                            elements.add(parseOr());
                        } while (match(TokenType.COMMA));
                    }
                    expect(TokenType.RBRACKET, "']'");
                    return new Ast.ListExpr(elements);
                }
                default -> throw error("Unexpected token '" + token.text() + "'");
            }
        }

        private Ast.Expr parseString(String raw) {
            List<Object> parts = new ArrayList<>();
            StringBuilder literal = new StringBuilder();
            int i = 0;
            while (i < raw.length()) {
                char c = raw.charAt(i);
                if (c == '\u0001') {
                    literal.append('$');
                    i++;
                    continue;
                }
                if (c == '$' && i + 1 < raw.length() && raw.charAt(i + 1) == '{') {
                    int start = i + 2;
                    int depth = 1;
                    int j = start;
                    boolean inString = false;
                    char quote = 0;
                    while (j < raw.length() && depth > 0) {
                        char d = raw.charAt(j);
                        if (inString) {
                            if (d == '\\') {
                                j++;
                            } else if (d == quote) {
                                inString = false;
                            }
                        } else if (d == '"' || d == '\'') {
                            inString = true;
                            quote = d;
                        } else if (d == '{') {
                            depth++;
                        } else if (d == '}') {
                            depth--;
                        }
                        if (depth > 0) {
                            j++;
                        }
                    }
                    if (depth != 0) {
                        throw error("Unterminated ${...} in string");
                    }
                    if (literal.length() > 0) {
                        parts.add(literal.toString());
                        literal.setLength(0);
                    }
                    String inner = raw.substring(start, j).trim();
                    if (inner.isEmpty()) {
                        throw error("Empty ${} placeholder");
                    }
                    parts.add(new ExprParser(inner, lineNumber).parse());
                    i = j + 1;
                } else {
                    literal.append(c);
                    i++;
                }
            }
            if (literal.length() > 0) {
                parts.add(literal.toString());
            }
            if (parts.isEmpty()) {
                return new Ast.Literal("");
            }
            if (parts.size() == 1 && parts.get(0) instanceof String text) {
                return new Ast.Literal(text);
            }
            return new Ast.Interpolated(parts);
        }

        private Token peek() {
            return tokens.get(position);
        }

        private void advance() {
            if (position < tokens.size() - 1) {
                position++;
            }
        }

        private boolean check(TokenType type) {
            return peek().type() == type;
        }

        private boolean match(TokenType type) {
            if (check(type)) {
                advance();
                return true;
            }
            return false;
        }

        private boolean matchKeyword(String keyword) {
            Token token = peek();
            if (token.type() == TokenType.IDENT && token.text().equalsIgnoreCase(keyword)) {
                advance();
                return true;
            }
            return false;
        }

        private Token expect(TokenType type, String description) {
            Token token = peek();
            if (token.type() != type) {
                throw error("Expected " + description + " but found '" + token.text() + "'");
            }
            advance();
            return token;
        }

        private ScriptParseException error(String message) {
            return new ScriptParseException("Line " + lineNumber + ": " + message + " [" + sourceName + "]");
        }
    }
}