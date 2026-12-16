package com.workzenhr.modules.leave.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * V16 typed eligibility policy stored on {@code LeaveType.eligibilityJson}.
 *
 * <p>Schema (all fields optional; absent/empty = unrestricted on that
 * dimension):
 * <pre>
 * {
 *   "departmentIds": ["dept-1", ...],
 *   "designationIds": ["des-1", ...],
 *   "locationIds": ["loc-1", ...],
 *   "employmentTypes": ["FULL_TIME", ...],   // matched case-insensitively
 *   "minTenureMonths": 12,                    // complete months since joining
 *   "probationEligible": false,               // false blocks probationers
 *   "effectiveFrom": "2026-04-01"             // policy applies from this date
 * }
 * </pre>
 *
 * <p>{@link #parse(String)} is the strict write path (create/patch of a leave
 * type): malformed JSON, unknown fields, wrong types, negative tenure or an
 * unreal effectiveFrom all raise {@link BusinessException} (HTTP 400, the
 * leave module's existing validation style). The stored value is the
 * canonical re-serialisation ({@link #toCanonicalJson()}), or {@code null}
 * when the policy restricts nothing.
 *
 * <p>{@link #parseLenient(String)} is the enforcement read path: a stored
 * value that somehow fails to parse (legacy/corrupt row) is treated as
 * unrestricted rather than silently blocking accruals/requests — write-path
 * validation is what keeps bad values out.
 *
 * <p>Probation derivation ({@link LeaveEmployeeFacts#onProbationAt}): status
 * {@code PROBATION}, or not-yet-confirmed inside the probation window.
 */
public record LeaveEligibilityPolicy(
        List<String> departmentIds,
        List<String> designationIds,
        List<String> locationIds,
        List<String> employmentTypes,
        Integer minTenureMonths,
        Boolean probationEligible,
        String effectiveFrom) {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter STRICT_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> KNOWN_FIELDS = Set.of(
            "departmentIds", "designationIds", "locationIds", "employmentTypes",
            "minTenureMonths", "probationEligible", "effectiveFrom");
    private static final int MAX_MIN_TENURE_MONTHS = 600;

    public static final LeaveEligibilityPolicy UNRESTRICTED =
            new LeaveEligibilityPolicy(null, null, null, null, null, null, null);

    /** Strict parse for leave-type create/patch. Blank/null = unrestricted. */
    public static LeaveEligibilityPolicy parse(String json) {
        if (json == null || json.isBlank()) {
            return UNRESTRICTED;
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException ex) {
            throw invalid("eligibilityJson is not valid JSON");
        }
        if (root == null || root.isNull()) {
            return UNRESTRICTED;
        }
        if (!root.isObject()) {
            throw invalid("eligibilityJson must be a JSON object");
        }
        Iterator<String> fieldNames = root.fieldNames();
        while (fieldNames.hasNext()) {
            String field = fieldNames.next();
            if (!KNOWN_FIELDS.contains(field)) {
                throw invalid("eligibilityJson contains unknown field '" + field + "'");
            }
        }
        List<String> departments = stringList(root, "departmentIds");
        List<String> designations = stringList(root, "designationIds");
        List<String> locations = stringList(root, "locationIds");
        List<String> employmentTypes = stringList(root, "employmentTypes");
        Integer tenure = integerField(root, "minTenureMonths");
        if (tenure != null && (tenure < 0 || tenure > MAX_MIN_TENURE_MONTHS)) {
            throw invalid("eligibilityJson.minTenureMonths must be between 0 and " + MAX_MIN_TENURE_MONTHS);
        }
        Boolean probation = null;
        JsonNode probationNode = root.get("probationEligible");
        if (probationNode != null && !probationNode.isNull()) {
            if (!probationNode.isBoolean()) {
                throw invalid("eligibilityJson.probationEligible must be a boolean");
            }
            probation = probationNode.booleanValue();
        }
        String effectiveFrom = null;
        JsonNode effectiveNode = root.get("effectiveFrom");
        if (effectiveNode != null && !effectiveNode.isNull()) {
            if (!effectiveNode.isTextual() || parseDateOrNull(effectiveNode.asText()) == null) {
                throw invalid("eligibilityJson.effectiveFrom must be a real YYYY-MM-DD date");
            }
            effectiveFrom = effectiveNode.asText().trim();
        }
        return new LeaveEligibilityPolicy(departments, designations, locations,
                employmentTypes, tenure, probation, effectiveFrom);
    }

    /** Enforcement read path: corrupt stored JSON degrades to unrestricted. */
    public static LeaveEligibilityPolicy parseLenient(String json) {
        try {
            return parse(json);
        } catch (RuntimeException ex) {
            return UNRESTRICTED;
        }
    }

    /** Canonical stored form; null when nothing is restricted. */
    public String toCanonicalJson() {
        Map<String, Object> map = new LinkedHashMap<>();
        if (departmentIds != null && !departmentIds.isEmpty()) {
            map.put("departmentIds", departmentIds);
        }
        if (designationIds != null && !designationIds.isEmpty()) {
            map.put("designationIds", designationIds);
        }
        if (locationIds != null && !locationIds.isEmpty()) {
            map.put("locationIds", locationIds);
        }
        if (employmentTypes != null && !employmentTypes.isEmpty()) {
            map.put("employmentTypes", employmentTypes);
        }
        if (minTenureMonths != null) {
            map.put("minTenureMonths", minTenureMonths);
        }
        if (probationEligible != null) {
            map.put("probationEligible", probationEligible);
        }
        if (effectiveFrom != null && !effectiveFrom.isBlank()) {
            map.put("effectiveFrom", effectiveFrom);
        }
        if (map.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(map);
        } catch (JsonProcessingException ex) {
            // Unreachable for the value types above; never store garbage.
            throw invalid("eligibilityJson could not be serialised");
        }
    }

    public boolean isUnrestricted() {
        return toCanonicalJson() == null;
    }

    /**
     * Eligibility of one employee as of {@code asOf}. Unknown facts (null)
     * are eligible — callers with no employee read path preserve pre-policy
     * behaviour instead of hiding/blocking everyone.
     */
    public boolean isEligible(LeaveEmployeeFacts facts, LocalDate asOf) {
        if (facts == null || isUnrestricted()) {
            return true;
        }
        LocalDate effective = parseDateOrNull(effectiveFrom);
        if (effective != null && asOf != null && asOf.isBefore(effective)) {
            return true;
        }
        if (restricted(departmentIds) && !departmentIds.contains(facts.departmentId())) {
            return false;
        }
        if (restricted(designationIds) && !designationIds.contains(facts.designationId())) {
            return false;
        }
        if (restricted(locationIds) && !locationIds.contains(facts.locationId())) {
            return false;
        }
        if (restricted(employmentTypes)) {
            boolean matches = false;
            for (String allowed : employmentTypes) {
                if (allowed != null && facts.employmentType() != null
                        && allowed.trim().equalsIgnoreCase(facts.employmentType().trim())) {
                    matches = true;
                    break;
                }
            }
            if (!matches) {
                return false;
            }
        }
        if (minTenureMonths != null && minTenureMonths > 0) {
            if (completeMonthsBetween(facts.joiningDate(), asOf) < minTenureMonths) {
                return false;
            }
        }
        if (Boolean.FALSE.equals(probationEligible) && facts.onProbationAt(asOf)) {
            return false;
        }
        return true;
    }

    /** Complete calendar months from joiningDate to asOf; -1 when unknown/before joining. */
    static long completeMonthsBetween(String joiningDate, LocalDate asOf) {
        LocalDate joining = parseDateOrNull(joiningDate);
        if (joining == null || asOf == null || asOf.isBefore(joining)) {
            return -1;
        }
        return ChronoUnit.MONTHS.between(joining, asOf);
    }

    static LocalDate parseDateOrNull(String value) {
        if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return null;
        }
        try {
            return LocalDate.parse(value, STRICT_DATE);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static boolean restricted(List<String> ids) {
        return ids != null && !ids.isEmpty();
    }

    private static List<String> stringList(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isArray()) {
            throw invalid("eligibilityJson." + field + " must be an array of strings");
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isTextual() || item.asText().isBlank()) {
                throw invalid("eligibilityJson." + field + " must contain non-blank strings");
            }
            String value = item.asText().trim();
            if (!out.contains(value)) {
                out.add(value);
            }
        }
        return out;
    }

    private static Integer integerField(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isIntegralNumber()) {
            throw invalid("eligibilityJson." + field + " must be an integer");
        }
        long value = node.longValue();
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw invalid("eligibilityJson." + field + " is out of range");
        }
        return (int) value;
    }

    private static BusinessException invalid(String message) {
        // Legacy leave-module style: message-only BusinessException -> HTTP 400.
        return new BusinessException(message + ".");
    }
}
