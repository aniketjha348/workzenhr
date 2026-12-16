package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Safe payroll formula DSL (Wave AC): a tiny arithmetic language evaluated
 * with {@link BigDecimal}. There is no arbitrary code execution - the parser
 * understands only numbers, the four documented variables, three functions
 * and comparison operators. Anything else is rejected loudly with
 * {@link IllegalArgumentException} (the service layer turns that into a 400
 * so a broken template fails the compute instead of paying silently wrong
 * amounts).
 *
 * <p>Variables (case-insensitive): {@code BASIC}, {@code GROSS},
 * {@code CTC}, {@code RUNNING} (sum of the EARNING lines already evaluated
 * earlier in the same template - see
 * {@link SalaryComponents#componentLinesFromTemplate}). Null context values
 * read as 0.</p>
 *
 * <p>Wave AD adds component references: a formula may also name an
 * earlier-evaluated template line by its component key (upper-case,
 * e.g. {@code HRA_BASIC}). The map only ever contains lines already
 * evaluated earlier in the same template, so self- and forward
 * references (and therefore cycles) are impossible by construction - they
 * fail loudly like unknown variables. Built-in variables take precedence
 * over component keys.</p>
 *
 * <p>Functions: {@code MIN(a, b)}, {@code MAX(a, b)},
 * {@code IF(cond, a, b)} where {@code cond} is a comparison
 * ({@code > < >= <= == !=}) of two additive expressions, or any numeric
 * expression (non-zero means true). Operators: {@code + - * /} with the
 * usual precedence, parentheses, unary minus. Division by zero yields 0
 * (documented; mirrors the engine's non-neg clamp philosophy for garbage
 * divisors rather than crashing a whole pay run).</p>
 *
 * <p>Recursion depth is capped (64) so a pathological expression cannot
 * overflow the stack. Results are NOT rounded here; the caller applies the
 * engine's paise rounding ({@code round2}) and the non-negative clamp.</p>
 */
public final class PayrollFormula {

    /** Evaluation variables for one template line. */
    public record Context(BigDecimal basic, BigDecimal gross, BigDecimal ctc, BigDecimal running,
                          Map<String, BigDecimal> components) {

        public Context {
            Map<String, BigDecimal> normalized = new LinkedHashMap<>();
            if (components != null) {
                for (Map.Entry<String, BigDecimal> entry : components.entrySet()) {
                    if (entry.getKey() != null) {
                        normalized.put(entry.getKey().trim().toUpperCase(Locale.ROOT),
                                entry.getValue() == null ? BigDecimal.ZERO : entry.getValue());
                    }
                }
            }
            components = Map.copyOf(normalized);
        }

        /** Back-compat constructor without component references (Wave AC shape). */
        public Context(BigDecimal basic, BigDecimal gross, BigDecimal ctc, BigDecimal running) {
            this(basic, gross, ctc, running, Map.of());
        }
    }

    private static final int MAX_DEPTH = 64;

    private PayrollFormula() {
    }

    /**
     * Parses and evaluates {@code expression} against {@code context}.
     *
     * @throws IllegalArgumentException on a blank expression, unknown
     *         identifier/function, syntax error, trailing garbage, or
     *         excessive nesting
     */
    public static BigDecimal evaluate(String expression, Context context) {
        if (expression == null || expression.isBlank()) {
            throw new IllegalArgumentException("Payroll formula is blank.");
        }
        Parser parser = new Parser(expression, context == null
                ? new Context(null, null, null, null, Map.of()) : context);
        BigDecimal value = parser.parseExpression();
        parser.skipWhitespace();
        if (!parser.atEnd()) {
            throw new IllegalArgumentException("Unexpected trailing characters in payroll formula: " + expression);
        }
        return value;
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static final class Parser {

        private final String input;
        private final Context context;
        private int pos;
        private int depth;

        Parser(String input, Context context) {
            this.input = input;
            this.context = context;
        }

        boolean atEnd() {
            return pos >= input.length();
        }

        void skipWhitespace() {
            while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) {
                pos++;
            }
        }

        private char peek() {
            skipWhitespace();
            return pos < input.length() ? input.charAt(pos) : '\0';
        }

        private boolean consume(String token) {
            skipWhitespace();
            if (input.startsWith(token, pos)) {
                pos += token.length();
                return true;
            }
            return false;
        }

        private void expect(char expected) {
            skipWhitespace();
            if (pos >= input.length() || input.charAt(pos) != expected) {
                throw new IllegalArgumentException(
                        "Expected '" + expected + "' in payroll formula: " + input);
            }
            pos++;
        }

        private void enter() {
            depth++;
            if (depth > MAX_DEPTH) {
                throw new IllegalArgumentException("Payroll formula nesting too deep: " + input);
            }
        }

        private void exit() {
            depth--;
        }

        /** expression := comparison */
        BigDecimal parseExpression() {
            return parseComparison();
        }

        /** comparison := additive (comparisonOp additive)? - yields 1 or 0. */
        private BigDecimal parseComparison() {
            BigDecimal left = parseAdditive();
            String op = matchComparisonOperator();
            if (op == null) {
                return left;
            }
            BigDecimal right = parseAdditive();
            int cmp = left.compareTo(right);
            boolean result = switch (op) {
                case ">" -> cmp > 0;
                case "<" -> cmp < 0;
                case ">=" -> cmp >= 0;
                case "<=" -> cmp <= 0;
                case "==" -> cmp == 0;
                case "!=" -> cmp != 0;
                default -> throw new IllegalArgumentException("Unknown comparison operator: " + op);
            };
            return result ? BigDecimal.ONE : BigDecimal.ZERO;
        }

        private String matchComparisonOperator() {
            skipWhitespace();
            for (String op : new String[] {">=", "<=", "==", "!=", ">", "<"}) {
                if (input.startsWith(op, pos)) {
                    pos += op.length();
                    return op;
                }
            }
            return null;
        }

        private BigDecimal parseAdditive() {
            BigDecimal value = parseMultiplicative();
            while (true) {
                if (consume("+")) {
                    value = value.add(parseMultiplicative());
                } else if (consume("-")) {
                    value = value.subtract(parseMultiplicative());
                } else {
                    return value;
                }
            }
        }

        private BigDecimal parseMultiplicative() {
            BigDecimal value = parseUnary();
            while (true) {
                if (consume("*")) {
                    value = value.multiply(parseUnary());
                } else if (consume("/")) {
                    BigDecimal divisor = parseUnary();
                    value = divisor.compareTo(BigDecimal.ZERO) == 0
                            ? BigDecimal.ZERO
                            : value.divide(divisor, MathContext.DECIMAL128);
                } else {
                    return value;
                }
            }
        }

        private BigDecimal parseUnary() {
            if (consume("-")) {
                enter();
                BigDecimal value = parseUnary().negate();
                exit();
                return value;
            }
            if (consume("+")) {
                return parseUnary();
            }
            return parsePrimary();
        }

        private BigDecimal parsePrimary() {
            skipWhitespace();
            if (pos >= input.length()) {
                throw new IllegalArgumentException("Unexpected end of payroll formula: " + input);
            }
            char ch = input.charAt(pos);
            if (ch == '(') {
                pos++;
                enter();
                BigDecimal value = parseExpression();
                exit();
                expect(')');
                return value;
            }
            if (Character.isDigit(ch) || ch == '.') {
                return parseNumber();
            }
            if (Character.isLetter(ch) || ch == '_') {
                return parseIdentifierOrFunction();
            }
            throw new IllegalArgumentException("Unexpected character '" + ch + "' in payroll formula: " + input);
        }

        private BigDecimal parseNumber() {
            int start = pos;
            while (pos < input.length()) {
                char ch = input.charAt(pos);
                if (Character.isDigit(ch) || ch == '.') {
                    pos++;
                } else {
                    break;
                }
            }
            String text = input.substring(start, pos);
            try {
                return new BigDecimal(text);
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Invalid number '" + text + "' in payroll formula: " + input);
            }
        }

        private BigDecimal parseIdentifierOrFunction() {
            int start = pos;
            while (pos < input.length()) {
                char ch = input.charAt(pos);
                if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '.') {
                    pos++;
                } else {
                    break;
                }
            }
            String name = input.substring(start, pos).toUpperCase(Locale.ROOT);
            if (peek() == '(') {
                return parseFunction(name);
            }
            return switch (name) {
                case "BASIC" -> orZero(context.basic());
                case "GROSS" -> orZero(context.gross());
                case "CTC" -> orZero(context.ctc());
                case "RUNNING" -> orZero(context.running());
                default -> {
                    BigDecimal component = context.components() == null ? null : context.components().get(name);
                    if (component != null) {
                        yield component;
                    }
                    throw new IllegalArgumentException(
                            "Unknown payroll formula variable: " + name + " in: " + input);
                }
            };
        }

        private BigDecimal parseFunction(String name) {
            expect('(');
            enter();
            try {
                BigDecimal result;
                switch (name) {
                    case "MIN" -> {
                        BigDecimal a = parseExpression();
                        expect(',');
                        BigDecimal b = parseExpression();
                        result = a.min(b);
                    }
                    case "MAX" -> {
                        BigDecimal a = parseExpression();
                        expect(',');
                        BigDecimal b = parseExpression();
                        result = a.max(b);
                    }
                    case "IF" -> {
                        BigDecimal condition = parseExpression();
                        expect(',');
                        BigDecimal whenTrue = parseExpression();
                        expect(',');
                        BigDecimal whenFalse = parseExpression();
                        result = condition.compareTo(BigDecimal.ZERO) != 0 ? whenTrue : whenFalse;
                    }
                    default -> throw new IllegalArgumentException(
                            "Unknown payroll formula function: " + name + " in: " + input);
                }
                expect(')');
                return result;
            } finally {
                exit();
            }
        }
    }
}
