package com.kltyton.interactiveanimation.scene.molang;

import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.api.molang.MolangRegistry;
import com.kltyton.interactiveanimation.api.molang.MolangVariableStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-dependency compiled AST MoLang expression engine supporting full Bedrock / GeckoLib / PAL / SBM / KBR syntax:
 * numeric & string literals, arithmetic ({@code + - * / % ^}), comparisons, boolean logic ({@code && || !}),
 * null-coalescing ({@code ??}), ternary ({@code ? :}), multi-statement scripts ({@code ;}, {@code return}),
 * local {@code t.*}/{@code temp.*}, persistent {@code v.*}/{@code variable.*}, {@code c.*}/{@code context.*},
 * {@code q.*}/{@code query.*}, and {@code math.*}.
 */
public final class MolangExpression {
    public static final MolangExpression ZERO = constant(0.0);
    public static final MolangExpression ONE = constant(1.0);

    private static final int MAX_CACHE_SIZE = 4096;
    private static final int MAX_DEPTH = 64;
    private static final Map<String, MolangExpression> CACHE = new ConcurrentHashMap<>();

    private final String source;
    private final Node root;
    private final boolean constant;
    private final double constantValue;

    private MolangExpression(String source, Node root, boolean constant, double constantValue) {
        this.source = source;
        this.root = root;
        this.constant = constant;
        this.constantValue = Double.isFinite(constantValue) ? constantValue : 0.0;
    }

    public static MolangExpression constant(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("MoLang constant must be finite");
        return new MolangExpression(Double.toString(value), null, true, value);
    }

    public static MolangExpression parse(String source) {
        if (source == null || source.isBlank()) return ZERO;
        String trimmed = source.trim();
        // Fast path for plain numeric strings (e.g., "15", "-3.5", "0.25")
        Double plain = tryParseFiniteNumber(trimmed);
        if (plain != null) return constant(plain);

        MolangExpression cached = CACHE.get(trimmed);
        if (cached != null) return cached;

        List<Token> tokens = tokenize(trimmed);
        Parser parser = new Parser(tokens, trimmed);
        Node ast = parser.parseProgram();
        MolangExpression compiled;
        if (ast instanceof LiteralNode lit) {
            compiled = new MolangExpression(trimmed, null, true, lit.value);
        } else {
            compiled = new MolangExpression(trimmed, ast, false, 0.0);
        }
        if (CACHE.size() < MAX_CACHE_SIZE) {
            CACHE.putIfAbsent(trimmed, compiled);
        }
        return compiled;
    }

    /** Heuristic distinguishing a MoLang condition expression from a plain Java branch condition key. */
    public static boolean looksLikeExpression(String raw) {
        if (raw == null || raw.isBlank()) return false;
        String s = raw.trim();
        if (s.startsWith("molang:")) return true;
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.startsWith("q.") || lower.startsWith("query.") || lower.startsWith("v.") || lower.startsWith("variable.")
                || lower.startsWith("t.") || lower.startsWith("temp.") || lower.startsWith("c.") || lower.startsWith("context.")
                || lower.startsWith("math.")) {
            return true;
        }
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '(' || ch == ')' || ch == '?' || ch == '=' || ch == '<' || ch == '>'
                    || ch == '&' || ch == '|' || ch == '!' || ch == '+' || ch == '*' || ch == '/' || ch == ';') {
                return true;
            }
        }
        return false;
    }

    /** Heuristic detecting MoLang statements inside timeline marker strings (e.g. {@code v.combo = v.combo + 1;}). */
    public static boolean looksLikeTimelineScript(String instruction) {
        if (instruction == null || instruction.isBlank()) return false;
        String s = instruction.trim();
        // Plain labels like "hit_window" or "impact;" without operators/calls are NOT executed as scripts.
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '=' || ch == '(' || ch == '?') return true;
        }
        return false;
    }

    public static String stripMolangPrefix(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        return s.startsWith("molang:") ? s.substring("molang:".length()).trim() : s;
    }

    public String source() { return source; }
    public boolean isConstant() { return constant; }
    public double constantValue() { return constantValue; }

    public double evaluate(MolangContext context) {
        if (constant) return constantValue;
        MolangContext ctx = context != null ? context : MolangContext.EMPTY;
        EvalState state = new EvalState(ctx);
        double result = root.eval(state);
        return Double.isFinite(result) ? result : 0.0;
    }

    public boolean evaluateBool(MolangContext context) {
        return Math.abs(evaluate(context)) > 1e-6;
    }

    private static Double tryParseFiniteNumber(String s) {
        try {
            double v = Double.parseDouble(s);
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    // ==================== Runtime State ====================

    private static final class EvalState {
        final MolangContext ctx;
        Map<String, Double> temps;
        boolean returned;
        double returnValue;

        EvalState(MolangContext ctx) {
            this.ctx = ctx;
        }

        double getTemp(String name) {
            if (temps == null) return 0.0;
            Double v = temps.get(name);
            return v != null ? v : 0.0;
        }

        void setTemp(String name, double value) {
            if (temps == null) temps = new HashMap<>(4);
            temps.put(name, Double.isFinite(value) ? value : 0.0);
        }

        double getVariable(String name) {
            MolangVariableStore store = ctx.variables();
            if (store != null) {
                Double local = store.getBoxed(name);
                if (local != null && Double.isFinite(local)) return local;
            }
            double bridged = MolangRegistry.readBridgeVariable(name, ctx);
            return Double.isFinite(bridged) ? bridged : 0.0;
        }

        void setVariable(String name, double value) {
            double clean = Double.isFinite(value) ? value : 0.0;
            MolangVariableStore store = ctx.variables();
            if (store != null) store.set(name, clean);
            MolangRegistry.writeBridgeVariable(name, clean, ctx);
        }
    }

    // ==================== AST Nodes ====================

    private interface Node {
        double eval(EvalState s);
    }

    private record LiteralNode(double value) implements Node {
        @Override public double eval(EvalState s) { return value; }
    }

    private record ProgramNode(List<Node> statements) implements Node {
        @Override
        public double eval(EvalState s) {
            double last = 0.0;
            for (Node stmt : statements) {
                last = stmt.eval(s);
                if (s.returned) return s.returnValue;
            }
            return last;
        }
    }

    private record ReturnNode(Node expr) implements Node {
        @Override
        public double eval(EvalState s) {
            double v = expr.eval(s);
            s.returned = true;
            s.returnValue = v;
            return v;
        }
    }

    private record AssignNode(boolean temp, String name, Node value) implements Node {
        @Override
        public double eval(EvalState s) {
            double v = value.eval(s);
            if (temp) s.setTemp(name, v);
            else s.setVariable(name, v);
            return v;
        }
    }

    private record UnaryNode(char op, Node inner) implements Node {
        @Override
        public double eval(EvalState s) {
            double v = inner.eval(s);
            return switch (op) {
                case '-' -> -v;
                case '!' -> Math.abs(v) <= 1e-6 ? 1.0 : 0.0;
                default -> v;
            };
        }
    }

    private record BinaryNode(TokenKind op, Node left, Node right) implements Node {
        @Override
        public double eval(EvalState s) {
            if (op == TokenKind.AND) {
                return Math.abs(left.eval(s)) > 1e-6 && Math.abs(right.eval(s)) > 1e-6 ? 1.0 : 0.0;
            }
            if (op == TokenKind.OR) {
                return Math.abs(left.eval(s)) > 1e-6 || Math.abs(right.eval(s)) > 1e-6 ? 1.0 : 0.0;
            }
            if (op == TokenKind.COALESCE) {
                double l = left.eval(s);
                return (Double.isFinite(l) && Math.abs(l) > 1e-12) ? l : right.eval(s);
            }
            double l = left.eval(s);
            double r = right.eval(s);
            return switch (op) {
                case PLUS -> l + r;
                case MINUS -> l - r;
                case STAR -> l * r;
                case SLASH -> Math.abs(r) < 1e-12 ? 0.0 : l / r;
                case PERCENT -> Math.abs(r) < 1e-12 ? 0.0 : l % r;
                case CARET -> {
                    double p = Math.pow(l, r);
                    yield Double.isFinite(p) ? p : 0.0;
                }
                case EQ -> Math.abs(l - r) <= 1e-6 ? 1.0 : 0.0;
                case NEQ -> Math.abs(l - r) > 1e-6 ? 1.0 : 0.0;
                case LT -> l < r ? 1.0 : 0.0;
                case LTE -> l <= r ? 1.0 : 0.0;
                case GT -> l > r ? 1.0 : 0.0;
                case GTE -> l >= r ? 1.0 : 0.0;
                default -> 0.0;
            };
        }
    }

    private record TernaryNode(Node cond, Node whenTrue, Node whenFalse) implements Node {
        @Override
        public double eval(EvalState s) {
            return Math.abs(cond.eval(s)) > 1e-6 ? whenTrue.eval(s) : whenFalse.eval(s);
        }
    }

    private record VarReadNode(Scope scope, String name) implements Node {
        enum Scope { TEMP, VARIABLE, CONTEXT, QUERY }

        @Override
        public double eval(EvalState s) {
            return switch (scope) {
                case TEMP -> s.getTemp(name);
                case VARIABLE -> s.getVariable(name);
                case CONTEXT -> s.ctx.readContextValue(name);
                case QUERY -> resolveQueryValue(name, EMPTY_ARGS, s.ctx);
            };
        }
    }

    private static final double[] EMPTY_ARGS = new double[0];

    private record CallNode(boolean mathNamespace, String name, List<Node> args) implements Node {
        @Override
        public double eval(EvalState s) {
            double[] evaluated = args.isEmpty() ? EMPTY_ARGS : new double[args.size()];
            for (int i = 0; i < args.size(); i++) {
                evaluated[i] = args.get(i).eval(s);
            }
            if (mathNamespace) {
                return MolangMath.evaluate(name, evaluated, s.ctx);
            }
            return resolveQueryValue(name, evaluated, s.ctx);
        }
    }

    private static double resolveQueryValue(String normalizedName, double[] args, MolangContext ctx) {
        double explicit = MolangRegistry.resolveRegisteredQuery(normalizedName, args, ctx);
        if (Double.isFinite(explicit)) return explicit;
        double builtin = MolangBuiltins.resolveQuery(normalizedName, args, ctx);
        if (Double.isFinite(builtin)) return builtin;
        double bridged = MolangRegistry.resolveFallbackBridgeQuery(normalizedName, args, ctx);
        return Double.isFinite(bridged) ? bridged : 0.0;
    }

    // ==================== Lexer ====================

    private enum TokenKind {
        NUMBER, IDENT, STRING,
        PLUS, MINUS, STAR, SLASH, PERCENT, CARET,
        BANG, EQ, NEQ, LT, LTE, GT, GTE, AND, OR, COALESCE,
        ASSIGN, QUESTION, COLON, SEMICOLON, COMMA, LPAREN, RPAREN,
        EOF
    }

    private record Token(TokenKind kind, String text, double numberValue) {}

    private static List<Token> tokenize(String input) {
        List<Token> out = new ArrayList<>();
        int n = input.length();
        int i = 0;
        while (i < n) {
            char c = input.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (Character.isDigit(c) || (c == '.' && i + 1 < n && Character.isDigit(input.charAt(i + 1)))) {
                int start = i;
                while (i < n && (Character.isDigit(input.charAt(i)) || input.charAt(i) == '.')) i++;
                if (i < n && (input.charAt(i) == 'e' || input.charAt(i) == 'E')) {
                    i++;
                    if (i < n && (input.charAt(i) == '+' || input.charAt(i) == '-')) i++;
                    while (i < n && Character.isDigit(input.charAt(i))) i++;
                }
                String numStr = input.substring(start, i);
                double val = Double.parseDouble(numStr);
                out.add(new Token(TokenKind.NUMBER, numStr, val));
                continue;
            }
            if (c == '\'' || c == '"') {
                char quote = c;
                int start = ++i;
                while (i < n && input.charAt(i) != quote) i++;
                String str = input.substring(start, Math.min(i, n));
                if (i < n && input.charAt(i) == quote) i++;
                out.add(new Token(TokenKind.STRING, str, str.hashCode()));
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                int start = i;
                while (i < n) {
                    char ch = input.charAt(i);
                    if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '.' || ch == ':') {
                        i++;
                    } else {
                        break;
                    }
                }
                out.add(new Token(TokenKind.IDENT, input.substring(start, i), 0.0));
                continue;
            }
            // Multi-char operators
            if (i + 1 < n) {
                char next = input.charAt(i + 1);
                if (c == '=' && next == '=') { out.add(new Token(TokenKind.EQ, "==", 0)); i += 2; continue; }
                if (c == '!' && next == '=') { out.add(new Token(TokenKind.NEQ, "!=", 0)); i += 2; continue; }
                if (c == '<' && next == '=') { out.add(new Token(TokenKind.LTE, "<=", 0)); i += 2; continue; }
                if (c == '>' && next == '=') { out.add(new Token(TokenKind.GTE, ">=", 0)); i += 2; continue; }
                if (c == '&' && next == '&') { out.add(new Token(TokenKind.AND, "&&", 0)); i += 2; continue; }
                if (c == '|' && next == '|') { out.add(new Token(TokenKind.OR, "||", 0)); i += 2; continue; }
                if (c == '?' && next == '?') { out.add(new Token(TokenKind.COALESCE, "??", 0)); i += 2; continue; }
            }
            TokenKind single = switch (c) {
                case '+' -> TokenKind.PLUS;
                case '-' -> TokenKind.MINUS;
                case '*' -> TokenKind.STAR;
                case '/' -> TokenKind.SLASH;
                case '%' -> TokenKind.PERCENT;
                case '^' -> TokenKind.CARET;
                case '!' -> TokenKind.BANG;
                case '=' -> TokenKind.ASSIGN;
                case '<' -> TokenKind.LT;
                case '>' -> TokenKind.GT;
                case '?' -> TokenKind.QUESTION;
                case ':' -> TokenKind.COLON;
                case ';' -> TokenKind.SEMICOLON;
                case ',' -> TokenKind.COMMA;
                case '(' -> TokenKind.LPAREN;
                case ')' -> TokenKind.RPAREN;
                default -> throw new IllegalArgumentException("Unexpected character '" + c + "' in MoLang: " + input);
            };
            out.add(new Token(single, String.valueOf(c), 0));
            i++;
        }
        out.add(new Token(TokenKind.EOF, "", 0));
        return out;
    }

    // ==================== Recursive Descent Parser ====================

    private static final class Parser {
        private final List<Token> tokens;
        private final String raw;
        private int pos;
        private int depth;

        Parser(List<Token> tokens, String raw) {
            this.tokens = tokens;
            this.raw = raw;
        }

        private Token peek() { return tokens.get(pos); }
        private Token next() { return tokens.get(pos++); }
        private boolean match(TokenKind kind) {
            if (peek().kind == kind) { pos++; return true; }
            return false;
        }

        Node parseProgram() {
            List<Node> stmts = new ArrayList<>();
            while (peek().kind != TokenKind.EOF) {
                while (match(TokenKind.SEMICOLON)) {}
                if (peek().kind == TokenKind.EOF) break;
                stmts.add(parseStatement());
                while (match(TokenKind.SEMICOLON)) {}
            }
            if (stmts.isEmpty()) return new LiteralNode(0.0);
            if (stmts.size() == 1 && !(stmts.get(0) instanceof ReturnNode)) return stmts.get(0);
            return new ProgramNode(List.copyOf(stmts));
        }

        private Node parseStatement() {
            if (peek().kind == TokenKind.IDENT && "return".equalsIgnoreCase(peek().text)) {
                next();
                return new ReturnNode(parseTernary());
            }
            // Assignment: v.foo = expr  /  t.bar = expr
            if (peek().kind == TokenKind.IDENT && pos + 1 < tokens.size() && tokens.get(pos + 1).kind == TokenKind.ASSIGN) {
                String ident = next().text.toLowerCase(Locale.ROOT);
                next(); // '='
                Node value = parseTernary();
                if (ident.startsWith("t.")) return new AssignNode(true, ident.substring(2), value);
                if (ident.startsWith("temp.")) return new AssignNode(true, ident.substring(5), value);
                if (ident.startsWith("v.")) return new AssignNode(false, ident.substring(2), value);
                if (ident.startsWith("variable.")) return new AssignNode(false, ident.substring(9), value);
                return new AssignNode(true, ident, value);
            }
            return parseTernary();
        }

        private Node parseTernary() {
            Node cond = parseCoalesce();
            if (match(TokenKind.QUESTION)) {
                Node whenTrue = parseTernary();
                Node whenFalse = match(TokenKind.COLON) ? parseTernary() : new LiteralNode(0.0);
                return new TernaryNode(cond, whenTrue, whenFalse);
            }
            return cond;
        }

        private Node parseCoalesce() {
            Node left = parseOr();
            while (match(TokenKind.COALESCE)) {
                left = new BinaryNode(TokenKind.COALESCE, left, parseOr());
            }
            return left;
        }

        private Node parseOr() {
            Node left = parseAnd();
            while (match(TokenKind.OR)) {
                left = new BinaryNode(TokenKind.OR, left, parseAnd());
            }
            return left;
        }

        private Node parseAnd() {
            Node left = parseEquality();
            while (match(TokenKind.AND)) {
                left = new BinaryNode(TokenKind.AND, left, parseEquality());
            }
            return left;
        }

        private Node parseEquality() {
            Node left = parseRelational();
            while (peek().kind == TokenKind.EQ || peek().kind == TokenKind.NEQ) {
                TokenKind op = next().kind;
                left = new BinaryNode(op, left, parseRelational());
            }
            return left;
        }

        private Node parseRelational() {
            Node left = parseAdditive();
            while (peek().kind == TokenKind.LT || peek().kind == TokenKind.LTE
                    || peek().kind == TokenKind.GT || peek().kind == TokenKind.GTE) {
                TokenKind op = next().kind;
                left = new BinaryNode(op, left, parseAdditive());
            }
            return left;
        }

        private Node parseAdditive() {
            Node left = parseMultiplicative();
            while (peek().kind == TokenKind.PLUS || peek().kind == TokenKind.MINUS) {
                TokenKind op = next().kind;
                Node right = parseMultiplicative();
                left = foldBinary(op, left, right);
            }
            return left;
        }

        private Node parseMultiplicative() {
            Node left = parsePower();
            while (peek().kind == TokenKind.STAR || peek().kind == TokenKind.SLASH || peek().kind == TokenKind.PERCENT) {
                TokenKind op = next().kind;
                Node right = parsePower();
                left = foldBinary(op, left, right);
            }
            return left;
        }

        private Node parsePower() {
            Node left = parseUnary();
            if (match(TokenKind.CARET)) {
                Node right = parsePower();
                return foldBinary(TokenKind.CARET, left, right);
            }
            return left;
        }

        private Node parseUnary() {
            if (++depth > MAX_DEPTH) {
                throw new IllegalArgumentException("MoLang expression exceeds maximum nesting depth: " + raw);
            }
            try {
                if (match(TokenKind.MINUS)) {
                    Node inner = parseUnary();
                    return inner instanceof LiteralNode lit ? new LiteralNode(-lit.value) : new UnaryNode('-', inner);
                }
                if (match(TokenKind.PLUS)) {
                    return parseUnary();
                }
                if (match(TokenKind.BANG)) {
                    Node inner = parseUnary();
                    return inner instanceof LiteralNode lit
                            ? new LiteralNode(Math.abs(lit.value) <= 1e-6 ? 1.0 : 0.0)
                            : new UnaryNode('!', inner);
                }
                return parsePrimary();
            } finally {
                depth--;
            }
        }

        private Node parsePrimary() {
            Token tok = peek();
            if (tok.kind == TokenKind.NUMBER) {
                next();
                return new LiteralNode(tok.numberValue);
            }
            if (tok.kind == TokenKind.STRING) {
                next();
                return new LiteralNode(tok.numberValue);
            }
            if (match(TokenKind.LPAREN)) {
                Node inner = parseTernary();
                if (!match(TokenKind.RPAREN)) {
                    throw new IllegalArgumentException("Missing ')' in MoLang expression: " + raw);
                }
                return inner;
            }
            if (tok.kind == TokenKind.IDENT) {
                next();
                String lower = tok.text.toLowerCase(Locale.ROOT);
                if (match(TokenKind.LPAREN)) {
                    List<Node> args = new ArrayList<>();
                    if (peek().kind != TokenKind.RPAREN) {
                        do {
                            args.add(parseTernary());
                        } while (match(TokenKind.COMMA));
                    }
                    if (!match(TokenKind.RPAREN)) {
                        throw new IllegalArgumentException("Missing ')' in call '" + tok.text + "': " + raw);
                    }
                    return buildCallNode(lower, List.copyOf(args));
                }
                return buildIdentifierNode(lower);
            }
            throw new IllegalArgumentException("Unexpected token '" + tok.text + "' in MoLang expression: " + raw);
        }

        private static Node buildCallNode(String lower, List<Node> args) {
            if (lower.startsWith("math.")) {
                return new CallNode(true, lower.substring(5), args);
            }
            if (lower.startsWith("query.")) {
                return new CallNode(false, lower.substring(6), args);
            }
            if (lower.startsWith("q.")) {
                return new CallNode(false, lower.substring(2), args);
            }
            // Bare math function name fallback (e.g. GeckoLib McLib style sin(...), cos(...), clamp(...))
            return new CallNode(true, lower, args);
        }

        private static Node buildIdentifierNode(String lower) {
            return switch (lower) {
                case "true" -> new LiteralNode(1.0);
                case "false" -> new LiteralNode(0.0);
                case "math.pi", "pi" -> new LiteralNode(Math.PI);
                default -> {
                    if (lower.startsWith("q.")) yield new VarReadNode(VarReadNode.Scope.QUERY, lower.substring(2));
                    if (lower.startsWith("query.")) yield new VarReadNode(VarReadNode.Scope.QUERY, lower.substring(6));
                    if (lower.startsWith("v.")) yield new VarReadNode(VarReadNode.Scope.VARIABLE, lower.substring(2));
                    if (lower.startsWith("variable.")) yield new VarReadNode(VarReadNode.Scope.VARIABLE, lower.substring(9));
                    if (lower.startsWith("t.")) yield new VarReadNode(VarReadNode.Scope.TEMP, lower.substring(2));
                    if (lower.startsWith("temp.")) yield new VarReadNode(VarReadNode.Scope.TEMP, lower.substring(5));
                    if (lower.startsWith("c.")) yield new VarReadNode(VarReadNode.Scope.CONTEXT, lower.substring(2));
                    if (lower.startsWith("context.")) yield new VarReadNode(VarReadNode.Scope.CONTEXT, lower.substring(8));
                    yield new VarReadNode(VarReadNode.Scope.VARIABLE, lower);
                }
            };
        }

        private static Node foldBinary(TokenKind op, Node left, Node right) {
            if (left instanceof LiteralNode l && right instanceof LiteralNode r) {
                double res = new BinaryNode(op, l, r).eval(new EvalState(MolangContext.EMPTY));
                return new LiteralNode(res);
            }
            return new BinaryNode(op, left, right);
        }
    }
}
