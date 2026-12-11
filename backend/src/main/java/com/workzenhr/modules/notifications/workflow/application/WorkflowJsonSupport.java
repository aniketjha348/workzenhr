package com.workzenhr.modules.notifications.workflow.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Conditions/actions JSON contract for workflow rules (V23), shared by the
 * admin service (write-time validation) and the engine (evaluation-time
 * defensive re-parse). Jackson is already on the classpath via
 * {@code spring-boot-starter-web} (used all over the tree), so no hand-rolled
 * parser and no pom change.
 *
 * <p><b>Conditions ({@code conditions_json}, nullable):</b> null/blank =
 * match-all. Accepted shapes, all meaning "every predicate must hold" (AND):
 * <ol>
 *   <li>array of predicates:
 *       {@code [{"field":"status","op":"equals","value":"APPROVED"}]}</li>
 *   <li>a single predicate object in the same shape;</li>
 *   <li>flat shorthand object: {@code {"status":"APPROVED",
 *       "days":{"op":"in","values":[1,2]}}} — scalar values mean
 *       {@code equals}, object values carrying {@code op} are predicates on
 *       that key.</li>
 * </ol>
 * Operators: {@code equals} (default), {@code notEquals}, {@code in}
 * (case-insensitive; {@code _}/{@code -} ignored, so {@code not_equals}
 * also works). {@code equals}/{@code notEquals} take {@code value};
 * {@code in} takes a {@code values} array (a {@code value} array is also
 * accepted). Only FLAT payload fields are compared (string/number/boolean;
 * a null payload field only equals a null condition value). A missing field
 * never matches — for every operator, including {@code notEquals}.
 *
 * <p><b>Actions ({@code actions_json}):</b> a JSON array of objects, each
 * with a textual {@code type} in {@code EMAIL|WEBHOOK|NOTIFY|FIELD_UPDATE}
 * (case-insensitive at evaluation; admin CRUD requires the canonical set).
 * Remaining members are per-type free-form params; string params support
 * {@code ${field}} substitution from flat payload fields
 * (missing/non-scalar → empty). {@code FIELD_UPDATE} (V26) params:
 * {@code employeeId} (else payload {@code employeeId}), {@code field} (one
 * of the port's allowed org fields), {@code value} (new raw id).
 *
 * <p>Anything structurally off (unparseable JSON, wrong root shape, blank
 * field, unknown op, non-scalar comparison value, {@code in} without an
 * array) raises {@link MalformedRuleException}: CRUD turns it into a 400,
 * the engine turns it into a skipped-rule execution row.
 */
final class WorkflowJsonSupport {

    /** Canonical action types (admin CRUD rejects anything else). */
    static final List<String> ACTION_TYPES = List.of("EMAIL", "WEBHOOK", "NOTIFY", "FIELD_UPDATE");

    private WorkflowJsonSupport() {
    }

    /** A stored rule/action document cannot be parsed into the contract above. */
    static final class MalformedRuleException extends RuntimeException {
        MalformedRuleException(String message) {
            super(message);
        }
    }

    enum Op {EQUALS, NOT_EQUALS, IN}

    record Condition(String field, Op op, JsonNode value, List<JsonNode> values) {
    }

    // ------------------------------------------------------------ conditions

    static List<Condition> parseConditions(ObjectMapper mapper, String conditionsJson) {
        if (conditionsJson == null || conditionsJson.isBlank()) {
            return List.of();
        }
        JsonNode root = readTree(mapper, conditionsJson, "conditions_json");
        List<Condition> out = new ArrayList<>();
        if (root.isArray()) {
            for (JsonNode node : root) {
                out.add(parsePredicate(node, null));
            }
            return List.copyOf(out);
        }
        if (!root.isObject()) {
            throw new MalformedRuleException(
                    "conditions_json must be an object or an array of predicates.");
        }
        if (root.has("field")) {
            out.add(parsePredicate(root, null));
            return List.copyOf(out);
        }
        Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            JsonNode node = entry.getValue();
            if (node != null && node.isObject() && node.has("op")) {
                out.add(parsePredicate(node, entry.getKey()));
            } else {
                out.add(new Condition(entry.getKey(), Op.EQUALS, node, List.of()));
            }
        }
        return List.copyOf(out);
    }

    private static Condition parsePredicate(JsonNode node, String shorthandField) {
        if (node == null || !node.isObject()) {
            throw new MalformedRuleException("each condition must be an object.");
        }
        String field = shorthandField;
        if (field == null) {
            JsonNode fieldNode = node.get("field");
            if (fieldNode == null || !fieldNode.isTextual() || fieldNode.asText().isBlank()) {
                throw new MalformedRuleException("each condition requires a non-blank 'field'.");
            }
            field = fieldNode.asText().trim();
        }
        Op op = parseOp(node.get("op"));
        if (op == Op.IN) {
            JsonNode valuesNode = node.get("values");
            if (valuesNode == null) {
                valuesNode = node.get("value");
            }
            if (valuesNode == null || !valuesNode.isArray()) {
                throw new MalformedRuleException(
                        "condition on '" + field + "' with op 'in' requires a 'values' array.");
            }
            List<JsonNode> values = new ArrayList<>();
            for (JsonNode element : valuesNode) {
                requireScalar(element, field);
                values.add(element);
            }
            return new Condition(field, Op.IN, null, List.copyOf(values));
        }
        if (!node.has("value")) {
            throw new MalformedRuleException(
                    "condition on '" + field + "' requires a 'value'.");
        }
        JsonNode value = node.get("value");
        requireScalar(value, field);
        return new Condition(field, op, value, List.of());
    }

    private static Op parseOp(JsonNode opNode) {
        if (opNode == null || opNode.isNull()) {
            return Op.EQUALS;
        }
        if (!opNode.isTextual()) {
            throw new MalformedRuleException("condition 'op' must be a string.");
        }
        String normalized = opNode.asText().trim()
                .toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        return switch (normalized) {
            case "equals", "eq", "" -> Op.EQUALS;
            case "notequals", "neq" -> Op.NOT_EQUALS;
            case "in" -> Op.IN;
            default -> throw new MalformedRuleException(
                    "unknown condition op '" + opNode.asText() + "' (use equals, notEquals or in).");
        };
    }

    private static void requireScalar(JsonNode node, String field) {
        if (node != null && (node.isObject() || node.isArray())) {
            throw new MalformedRuleException(
                    "condition on '" + field + "' must compare a flat scalar (string/number/boolean).");
        }
    }

    /** True when every predicate holds against the flat payload object. */
    static boolean matches(List<Condition> conditions, JsonNode payloadObject) {
        if (conditions == null || conditions.isEmpty()) {
            return true;
        }
        for (Condition condition : conditions) {
            if (!matchesOne(condition, payloadObject)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesOne(Condition condition, JsonNode payloadObject) {
        JsonNode actual = payloadObject == null ? null : payloadObject.get(condition.field());
        // Missing field = no match, for every operator (including notEquals).
        if (actual == null || actual.isMissingNode()) {
            return false;
        }
        // Flat fields only: a nested object/array payload value never matches.
        if (actual.isObject() || actual.isArray()) {
            return false;
        }
        return switch (condition.op()) {
            case EQUALS -> scalarEquals(condition.value(), actual);
            case NOT_EQUALS -> !scalarEquals(condition.value(), actual);
            case IN -> condition.values().stream().anyMatch(v -> scalarEquals(v, actual));
        };
    }

    /**
     * Scalar equality across JSON types: numbers compare numerically
     * (payload {@code 2} equals condition {@code 2.0}, and a numeric payload
     * equals its numeric-string condition), booleans compare as booleans
     * (also against {@code "true"}-{@code "false"} strings), everything else
     * compares textually. Explicit null only equals explicit null.
     */
    static boolean scalarEquals(JsonNode expected, JsonNode actual) {
        if (expected == null || actual == null) {
            return false;
        }
        if (expected.isNull() || actual.isNull()) {
            return expected.isNull() && actual.isNull();
        }
        BigDecimal expectedNumber = asDecimal(expected);
        BigDecimal actualNumber = asDecimal(actual);
        if (expectedNumber != null || actualNumber != null) {
            return expectedNumber != null && actualNumber != null
                    && expectedNumber.compareTo(actualNumber) == 0;
        }
        Boolean expectedBool = asBoolean(expected);
        Boolean actualBool = asBoolean(actual);
        if (expectedBool != null || actualBool != null) {
            return expectedBool != null && actualBool != null
                    && expectedBool.equals(actualBool);
        }
        return expected.asText().equals(actual.asText());
    }

    private static BigDecimal asDecimal(JsonNode node) {
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (node.isTextual()) {
            try {
                return new BigDecimal(node.asText().trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static Boolean asBoolean(JsonNode node) {
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isTextual()) {
            String text = node.asText().trim();
            if ("true".equalsIgnoreCase(text)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(text)) {
                return Boolean.FALSE;
            }
        }
        return null;
    }

    // --------------------------------------------------------------- actions

    /**
     * Parses {@code actions_json} into its action objects. Structural problems
     * (unparseable, not an array, a non-object element, missing/blank
     * {@code type}) are malformed; an unknown-but-present {@code type} is NOT
     * malformed here (the engine records it as a per-action failure so sibling
     * actions still run; admin CRUD applies the stricter canonical check).
     */
    static List<JsonNode> parseActions(ObjectMapper mapper, String actionsJson) {
        if (actionsJson == null || actionsJson.isBlank()) {
            throw new MalformedRuleException("actions_json is required.");
        }
        JsonNode root = readTree(mapper, actionsJson, "actions_json");
        if (!root.isArray()) {
            throw new MalformedRuleException("actions_json must be a JSON array of action objects.");
        }
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode node : root) {
            if (node == null || !node.isObject()) {
                throw new MalformedRuleException("each action must be an object with a 'type'.");
            }
            JsonNode type = node.get("type");
            if (type == null || !type.isTextual() || type.asText().isBlank()) {
                throw new MalformedRuleException("each action requires a non-blank 'type'.");
            }
            out.add(node);
        }
        return List.copyOf(out);
    }

    /** Canonical upper-case action type of one parsed action object. */
    static String actionType(JsonNode action) {
        JsonNode type = action == null ? null : action.get("type");
        return type == null || !type.isTextual() ? "" : type.asText().trim().toUpperCase(Locale.ROOT);
    }

    /**
     * First present action param among {@code names}, as text (textual nodes
     * verbatim, other scalars via {@code asText}); null when none is present
     * or the present value is a nested object/array.
     */
    static String textParam(JsonNode action, String... names) {
        if (action == null || names == null) {
            return null;
        }
        for (String name : names) {
            JsonNode node = action.get(name);
            if (node == null || node.isNull() || node.isMissingNode()) {
                continue;
            }
            if (node.isObject() || node.isArray()) {
                continue;
            }
            return node.asText();
        }
        return null;
    }

    /**
     * Replaces {@code ${field}} placeholders with the flat payload field's
     * scalar text (numbers in plain form). Missing or non-scalar fields
     * become the empty string; an unterminated {@code ${} is left as-is.
     * A null template stays null.
     */
    static String substitute(String template, JsonNode payloadObject) {
        if (template == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < template.length()) {
            int start = template.indexOf("${", i);
            if (start < 0) {
                out.append(template, i, template.length());
                break;
            }
            int end = template.indexOf('}', start + 2);
            if (end < 0) {
                out.append(template, i, template.length());
                break;
            }
            out.append(template, i, start);
            String field = template.substring(start + 2, end).trim();
            out.append(payloadScalarText(payloadObject, field));
            i = end + 1;
        }
        return out.toString();
    }

    static String payloadScalarText(JsonNode payloadObject, String field) {
        if (payloadObject == null || field == null || field.isEmpty()) {
            return "";
        }
        JsonNode node = payloadObject.get(field);
        if (node == null || node.isNull() || node.isMissingNode()
                || node.isObject() || node.isArray()) {
            return "";
        }
        if (node.isNumber()) {
            return node.decimalValue().stripTrailingZeros().toPlainString();
        }
        return node.asText();
    }

    static JsonNode readTree(ObjectMapper mapper, String json, String label) {
        try {
            JsonNode root = mapper.readTree(json);
            if (root == null) {
                throw new MalformedRuleException(label + " is not valid JSON.");
            }
            return root;
        } catch (JsonProcessingException e) {
            throw new MalformedRuleException(label + " is not valid JSON: " + e.getOriginalMessage());
        }
    }

    static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
