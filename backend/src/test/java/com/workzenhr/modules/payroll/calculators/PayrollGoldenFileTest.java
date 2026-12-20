package com.workzenhr.modules.payroll.calculators;

import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Golden-file harness for the payroll engine: loads the verified case table
 * from {@code payroll-cases.json} and asserts engine output against expected
 * values that were derived INDEPENDENTLY of the engine (hand arithmetic or a
 * signing CA), so a drift in engine math fails the build.
 *
 * <p>Only cases whose {@code verification.status} is {@code CA_VERIFIED}
 * assert. {@code DRAFT} and {@code ENGINE_DRAFT} cases are skipped (not
 * silently passed): an ENGINE_DRAFT expected value is a snapshot of current
 * behaviour and proves nothing, so it must not gate anything. See
 * {@code verification-register.md} next to the fixture for the sign-off rules.
 * While no case has reached CA_VERIFIED the factory emits a single
 * informational pass (the suite stays green) and prints a warning; a case
 * that IS marked CA_VERIFIED but has unfilled expected fields still fails
 * loudly, because that is a fixture bug, not a pass.
 *
 * <p>Field coverage: every {@code expected} field present in a case is
 * compared via {@code compareTo} (scale-insensitive money equality, matching
 * {@link CalculatorAssertions#assertMoney}). A {@code null} expected field
 * means "not asserted yet" and is skipped, with a warning when the case is
 * otherwise CA_VERIFIED (a verified case with unfilled expected fields is a
 * fixture bug, not a pass).
 */
class PayrollGoldenFileTest {

    private static final String FIXTURE = "/payroll-golden/payroll-cases.json";
    /** Statuses whose cases assert: independent hand derivation or a signing CA. */
    private static final java.util.Set<String> ASSERTING = java.util.Set.of("HAND_VERIFIED", "CA_VERIFIED");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TestFactory
    Stream<DynamicTest> goldenPayslipCases() throws Exception {
        JsonNode root;
        try (InputStream in = PayrollGoldenFileTest.class.getResourceAsStream(FIXTURE)) {
            if (in == null) {
                throw new IllegalStateException("missing fixture " + FIXTURE);
            }
            root = MAPPER.readTree(in);
        }
        int version = root.path("version").asInt(0);
        if (version != 1) {
            throw new IllegalStateException("unsupported fixture version " + version
                    + " (harness understands version 1)");
        }
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode c : root.path("cases")) {
            String id = c.path("id").asText("<missing id>");
            String status = c.path("verification").path("status").asText("DRAFT");
            ComputePayslipInput input = buildInput(c);
            if (Boolean.getBoolean("payroll.golden.dump")) {
                dumpCase(c, input);
                continue;
            }
            if (!ASSERTING.contains(status)) {
                continue; // DRAFT / ENGINE_DRAFT assert nothing (see class javadoc).
            }
            JsonNode expected = c.path("expected");
            if (c.path("derivation").isNull() || c.path("derivation").isMissingNode()) {
                throw new IllegalStateException("case " + id
                        + " is " + status + " but has no derivation; a verified case must carry the arithmetic");
            }
            PayslipComputation actual = PayrollEngineCore.computePayslip(input);
            List<String> failures = new ArrayList<>();
            List<String> unfilled = new ArrayList<>();
            collect(expected, "gross", actual.gross(), unfilled, failures);
            collect(expected, "pfEmployee", actual.pfEmployee(), unfilled, failures);
            collect(expected, "esiEmployee", actual.esiEmployee(), unfilled, failures);
            collect(expected, "tds", actual.tds(), unfilled, failures);
            collect(expected, "professionalTax", actual.professionalTax(), unfilled, failures);
            collect(expected, "lwf", actual.lwf(), unfilled, failures);
            collect(expected, "otherDeductions", actual.otherDeductions(), unfilled, failures);
            collect(expected, "totalDeductions", actual.totalDeductions(), unfilled, failures);
            collect(expected, "net", actual.net(), unfilled, failures);
            collect(expected, "employerPf", actual.employerPf(), unfilled, failures);
            collect(expected, "employerEsi", actual.employerEsi(), unfilled, failures);
            collect(expected, "gratuityProvision", actual.gratuityProvision(), unfilled, failures);
            collect(expected, "statutoryBonus", actual.statutoryBonus(), unfilled, failures);
            if (!unfilled.isEmpty()) {
                throw new IllegalStateException("case " + id + " is " + status
                        + " but these expected fields are still null: "
                        + unfilled + " (fill from the derivation, or set status back to DRAFT)");
            }
            tests.add(dynamicTest(id + " " + c.path("name").asText(),
                    () -> org.junit.jupiter.api.Assertions.assertEquals(
                            0, failures.size(),
                            () -> "golden drift for " + id + " (" + c.path("name").asText() + "):\n"
                                    + String.join("\n", failures)
                                    + "\nderivation on record:\n" + c.path("derivation").asText())));
        }
        if (tests.isEmpty()) {
            System.err.println("[payroll-golden] WARNING: no HAND_VERIFIED/CA_VERIFIED cases in "
                    + FIXTURE + "; the harness is inert until at least one case is "
                    + "verified (see payroll-golden/verification-register.md).");
            tests.add(dynamicTest("golden harness ready (no verified cases yet)",
                    () -> { }));
        }
        return tests.stream();
    }

    /**
     * Dump mode ({@code -Dpayroll.golden.dump=true}): runs every case through
     * the engine regardless of verification status and prints the computed
     * payslip, for comparing against a hand derivation while a case is still
     * DRAFT. Never writes the fixture.
     */
    private static void dumpCase(JsonNode c, ComputePayslipInput input) {
        PayslipComputation a = PayrollEngineCore.computePayslip(input);
        System.out.println("DUMP " + c.path("id").asText()
                + " gross=" + a.gross()
                + " pfEmp=" + a.pfEmployee() + " esiEmp=" + a.esiEmployee()
                + " tds=" + a.tds() + " pt=" + a.professionalTax()
                + " lwf=" + a.lwf() + " otherDed=" + a.otherDeductions()
                + " totalDed=" + a.totalDeductions() + " net=" + a.net()
                + " employerPf=" + a.employerPf() + " employerEsi=" + a.employerEsi()
                + " gratuity=" + a.gratuityProvision()
                + " statBonus=" + a.statutoryBonus());
    }

    private static ComputePayslipInput buildInput(JsonNode c) {
        JsonNode s = c.path("salary");
        SalaryInput salary = s.isMissingNode() || s.isNull()
                ? SalaryInput.zero()
                : new SalaryInput(
                        bd(s, "basic"), bd(s, "hra"), bd(s, "otherAllowances"), bd(s, "variablePay"));
        // Each case names its target financial year; an unknown FY fails the
        // harness loudly (statutory presets are per-FY, never silently reused).
        String fy = c.hasNonNull("fy") ? c.get("fy").asText() : null;
        PayrollRuleConfig config = PayrollEngineConfig.normalizeRuleConfig(
                PayrollEngineConfig.DEFAULT_PAYROLL_RULE_CONFIG, fy);
        int workingDays = c.path("workingDays").asInt(22);
        BigDecimal paidDays = c.has("paidDays") && !c.get("paidDays").isNull()
                ? new BigDecimal(c.get("paidDays").asText())
                : BigDecimal.valueOf(workingDays);
        ComputePayslipInput input = ComputePayslipInput.of(salary, config, workingDays, paidDays);
        if (c.has("otherDeductions") && !c.get("otherDeductions").isNull()) {
            input = input.withOtherDeductions(new BigDecimal(c.get("otherDeductions").asText()));
        }
        if (c.has("pfExempt") && !c.get("pfExempt").isNull()) {
            input = input.withPfExempt(c.get("pfExempt").asBoolean());
        }
        JsonNode tp = c.path("taxProfile");
        if (!tp.isMissingNode() && !tp.isNull()) {
            input = input.withTaxProfile(buildTaxProfile(tp));
        }
        JsonNode ytd = c.path("ytd");
        if (!ytd.isMissingNode() && !ytd.isNull()) {
            YtdContext y = YtdContext.of(bd(ytd, "gross"), bd(ytd, "tds"),
                    ytd.path("remainingMonths").asInt(12));
            if (ytd.has("pt") && !ytd.get("pt").isNull()) {
                y = y.withPt(new BigDecimal(ytd.get("pt").asText()));
            }
            if (ytd.has("basic") && !ytd.get("basic").isNull()) {
                y = y.withBasic(new BigDecimal(ytd.get("basic").asText()));
            }
            if (ytd.has("hra") && !ytd.get("hra").isNull()) {
                y = y.withHra(new BigDecimal(ytd.get("hra").asText()));
            }
            input = input.withYtd(y);
        }
        JsonNode comps = c.path("components");
        if (comps.isArray() && !comps.isEmpty()) {
            List<PayrollComponentLine> lines = new ArrayList<>();
            for (JsonNode line : comps) {
                lines.add(new PayrollComponentLine(
                        line.path("key").asText(null),
                        line.path("category").asText("EARNING"),
                        new BigDecimal(line.path("amount").asText()),
                        line.path("isTaxable").asBoolean(true),
                        line.path("inPfWage").asBoolean(false),
                        line.path("inEsiWage").asBoolean(false),
                        line.path("inBonusWage").asBoolean(false)));
            }
            input = input.withComponents(lines);
        }
        return input;
    }

    private static TaxProfileInput buildTaxProfile(JsonNode tp) {
        String regime = tp.path("regime").asText("NEW");
        TaxProfileInput profile = TaxProfileInput.empty(regime);
        if (tp.has("rentPaidAnnual") && !tp.get("rentPaidAnnual").isNull()) {
            profile = profile.withRentPaidAnnual(new BigDecimal(tp.get("rentPaidAnnual").asText()));
        }
        if (tp.has("metroCity") && !tp.get("metroCity").isNull()) {
            profile = profile.withMetroCity(tp.get("metroCity").asBoolean());
        }
        if (tp.has("chapterVIAAnnual") && !tp.get("chapterVIAAnnual").isNull()) {
            profile = profile.withChapterVIAAnnual(new BigDecimal(tp.get("chapterVIAAnnual").asText()));
        }
        if (tp.has("isSeniorSelf") && !tp.get("isSeniorSelf").isNull()) {
            profile = profile.withSeniorFlags(tp.get("isSeniorSelf").asBoolean(),
                    tp.has("isVerySeniorSelf") && !tp.get("isVerySeniorSelf").isNull()
                            ? tp.get("isVerySeniorSelf").asBoolean() : null);
        }
        if (tp.has("otherIncome") && !tp.get("otherIncome").isNull()) {
            profile = profile.withOtherIncome(new BigDecimal(tp.get("otherIncome").asText()));
        }
        if (tp.has("fbpExemptAnnual") && !tp.get("fbpExemptAnnual").isNull()) {
            profile = profile.withFbpExemptAnnual(new BigDecimal(tp.get("fbpExemptAnnual").asText()));
        }
        if (tp.has("declarations") && tp.get("declarations").isObject()) {
            java.util.Map<String, BigDecimal> decls = new java.util.LinkedHashMap<>();
            tp.get("declarations").fields().forEachRemaining(e ->
                    decls.put(e.getKey(), new BigDecimal(e.getValue().asText())));
            profile = profile.withDeclarations(decls);
        }
        return profile;
    }

    private static BigDecimal bd(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(v.asText());
    }

    private static void collect(JsonNode expected, String field, BigDecimal actual,
            List<String> unfilled, List<String> failures) {
        JsonNode e = expected.get(field);
        if (e == null || e.isNull()) {
            unfilled.add(field);
            return;
        }
        BigDecimal want = new BigDecimal(e.asText());
        if (actual == null) {
            failures.add(field + ": expected " + want + " but engine returned null");
            return;
        }
        if (want.compareTo(actual) != 0) {
            failures.add(field + ": expected " + want + " but engine returned " + actual);
        }
    }
}