package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.platform.tenant.ExitEmployeeFacts;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Full &amp; final settlement math + settlement JSON, extracted from
 * {@code ExitServiceImpl} (mechanical move, no behaviour change) as pure
 * functions from inputs: the facade supplies the port results (salary base,
 * encashable days, LOP port result, unreturned-asset count, manual HR lines)
 * and this helper computes the DTO amounts. Rounding is preserved exactly:
 * {@code earnedTillLwd = round(salaryBase × LWD day ÷ daysInMonth)},
 * encashment {@code round(days × salaryBase ÷ 30)}, LOP deduction
 * {@code round(lopDays × salaryBase ÷ daysInMonth)}; all {@code HALF_UP} at
 * scale 0. A null salary base yields null (honest refusal, never fabricated).
 *
 * <p>The settlement JSON is written/read with plain string handling (no JSON
 * library): field names and order match the TS shape, so TS-written rows
 * parse too (round-trip identical).</p>
 *
 * <p>Visibility (Wave S1): the class and the members the bulk settlement
 * adapter in {@code modules.lifecycle.infrastructure} uses are public so the
 * adapter can reuse this exact math instead of duplicating it; behaviour is
 * unchanged.</p>
 */
public final class SettlementCalculator {

    // V14 unavailable-line reasons (named, never hidden behind fabricated zeros).
    public static final String REASON_NOTICE_PAY =
            "noticePayAmount: no notice-period/waiver terms source (supply manually at settle)";
    public static final String REASON_GRATUITY =
            "gratuityAmount: gratuity wage base (basic+DA) not exposed by the salary-base port (supply manually at settle)";
    public static final String REASON_LOP = "lopDays: attendance LOP port not configured";
    public static final String REASON_REIMBURSEMENT =
            "reimbursementTotal: expense/reimbursement source not wired (supply manually at settle)";
    public static final String REASON_ADVANCES =
            "advancesRecovered: loan/advance source not wired (supply manually at settle)";

    public static String joinReasons(List<String> reasons) {
        if (reasons == null || reasons.isEmpty()) {
            return null;
        }
        return String.join("; ", reasons);
    }

    private static final Pattern NUMBER_FIELD = Pattern.compile(
            "\"%s\"\\s*:\\s*(null|-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)");
    private static final Pattern CURRENCY_FIELD = Pattern.compile(
            "\"currency\"\\s*:\\s*\"([^\"]*)\"");
    private static final String CURRENCY = "INR";

    private SettlementCalculator() {
    }

    /** LWD parsed for range/earned math; null when absent, blank or unparsable. */
    public static LocalDate parseLastWorkingDate(String lastWorkingDate) {
        if (lastWorkingDate == null || lastWorkingDate.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(lastWorkingDate.trim());
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    /**
     * LOP port-result mapping: port present + employee absent from the map
     * (or a null map/value) = honestly zero. Availability (null = absent or
     * failing port) is resolved by the facade before calling this.
     */
    public static BigDecimal lopDays(Map<String, BigDecimal> lopByEmployee, String employeeId) {
        BigDecimal lopDays = lopByEmployee == null ? BigDecimal.ZERO
                : lopByEmployee.getOrDefault(employeeId, BigDecimal.ZERO);
        if (lopDays == null) {
            lopDays = BigDecimal.ZERO;
        }
        return lopDays;
    }

    /**
     * Pure F&amp;F computation from port results. {@code lopDays} null =
     * unavailable (no deduction, named by the caller); ignored when the LWD
     * is absent/unparsable, exactly as the pre-extraction code behaved.
     * Returns null when there is no salary base to compute honestly.
     */
    public static ExitNumbers compute(BigDecimal salaryBase, LocalDate lwd, BigDecimal encashedDays,
                               BigDecimal lopDays, long unreturnedAssetCount) {
        if (salaryBase == null) {
            return null;
        }
        BigDecimal earnedTillLwd = null;
        BigDecimal resolvedLopDays = null;
        int daysInMonth = 0;
        if (lwd != null) {
            daysInMonth = lwd.lengthOfMonth();
            earnedTillLwd = salaryBase.multiply(BigDecimal.valueOf(lwd.getDayOfMonth()))
                    .divide(BigDecimal.valueOf(daysInMonth), 0, RoundingMode.HALF_UP);
            resolvedLopDays = lopDays;
        }
        BigDecimal days = encashedDays == null ? BigDecimal.ZERO : encashedDays;
        BigDecimal leaveEncashment = days.multiply(salaryBase)
                .divide(BigDecimal.valueOf(30), 0, RoundingMode.HALF_UP);
        return new ExitNumbers(salaryBase, earnedTillLwd, leaveEncashment, days, unreturnedAssetCount,
                resolvedLopDays, daysInMonth);
    }

    /** Computed F&amp;F components (all real data, never fabricated). {@code lopDays} null = unavailable. */
    public record ExitNumbers(
            BigDecimal salaryBase,
            BigDecimal earnedTillLwd,
            BigDecimal leaveEncashment,
            BigDecimal encashedDays,
            long unreturnedAssetCount,
            BigDecimal lopDays,
            int daysInMonth) {

        BigDecimal netPayable(BigDecimal otherCredits, BigDecimal recoveries, BigDecimal statutoryDeductions) {
            return netPayable(otherCredits, recoveries, statutoryDeductions,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }

        BigDecimal netPayable(BigDecimal otherCredits, BigDecimal recoveries, BigDecimal statutoryDeductions,
                              BigDecimal noticePay, BigDecimal gratuity,
                              BigDecimal reimbursement, BigDecimal advances) {
            if (earnedTillLwd == null) {
                return null;
            }
            BigDecimal net = earnedTillLwd
                    .add(leaveEncashment == null ? BigDecimal.ZERO : leaveEncashment)
                    .add(otherCredits == null ? BigDecimal.ZERO : otherCredits)
                    .add(noticePay == null ? BigDecimal.ZERO : noticePay)
                    .add(gratuity == null ? BigDecimal.ZERO : gratuity)
                    .add(reimbursement == null ? BigDecimal.ZERO : reimbursement)
                    .subtract(recoveries == null ? BigDecimal.ZERO : recoveries)
                    .subtract(statutoryDeductions == null ? BigDecimal.ZERO : statutoryDeductions)
                    .subtract(advances == null ? BigDecimal.ZERO : advances);
            // LOP deduction: lopDays x salaryBase / days-in-LWD-month (same divisor
            // as earnedTillLwd, so the final month is internally consistent).
            if (lopDays != null && daysInMonth > 0 && salaryBase != null) {
                BigDecimal lopAmount = lopDays.multiply(salaryBase)
                        .divide(BigDecimal.valueOf(daysInMonth), 0, RoundingMode.HALF_UP);
                net = net.subtract(lopAmount);
            }
            return net.setScale(0, RoundingMode.HALF_UP);
        }
    }

    /**
     * Settlement DTO from computed numbers + manual lines. Supplied values
     * are real HR inputs; nulls become explicit ZERO plus an
     * unavailableReasons entry (never fabricated). Manual-line supplied-ness
     * is read from {@code body} exactly as before (null body/line = missing).
     */
    static ExitSettlementDto settlement(ExitNumbers numbers, ExitSettleRequestDto body,
                                        BigDecimal otherCredits, BigDecimal recoveries,
                                        BigDecimal statutoryDeductions, BigDecimal noticePay,
                                        BigDecimal gratuity, BigDecimal reimbursement,
                                        BigDecimal advances) {
        return settlement(numbers, body, otherCredits, recoveries, statutoryDeductions,
                noticePay, gratuity, reimbursement, advances, false, false);
    }

    /**
     * Port-aware settlement: when HR did not supply a line and the
     * expense/loan source resolved it ({@code reimbursementKnown} /
     * {@code advancesKnown}), the resolved amount is used and its
     * unavailable reason is omitted. Explicit HR input still wins.
     */
    static ExitSettlementDto settlement(ExitNumbers numbers, ExitSettleRequestDto body,
                                        BigDecimal otherCredits, BigDecimal recoveries,
                                        BigDecimal statutoryDeductions, BigDecimal noticePay,
                                        BigDecimal gratuity, BigDecimal reimbursement,
                                        BigDecimal advances, boolean reimbursementKnown,
                                        boolean advancesKnown) {
        List<String> unavailable = new ArrayList<>();
        if (numbers == null || numbers.lopDays() == null) {
            unavailable.add(REASON_LOP);
        }
        if (body == null || body.noticePayAmount() == null) {
            unavailable.add(REASON_NOTICE_PAY);
        }
        if (body == null || body.gratuityAmount() == null) {
            unavailable.add(REASON_GRATUITY);
        }
        if (!reimbursementKnown && (body == null || body.reimbursementTotal() == null)) {
            unavailable.add(REASON_REIMBURSEMENT);
        }
        if (!advancesKnown && (body == null || body.advancesRecovered() == null)) {
            unavailable.add(REASON_ADVANCES);
        }
        return new ExitSettlementDto(
                numbers == null ? null : numbers.earnedTillLwd(),
                numbers == null ? null : numbers.leaveEncashment(),
                numbers == null ? null : numbers.encashedDays(),
                otherCredits,
                recoveries,
                statutoryDeductions,
                numbers == null ? null
                        : numbers.netPayable(otherCredits, recoveries, statutoryDeductions,
                                noticePay, gratuity, reimbursement, advances),
                CURRENCY,
                noticePay,
                gratuity,
                numbers != null && numbers.lopDays() != null ? numbers.lopDays() : BigDecimal.ZERO,
                reimbursement,
                advances,
                joinReasons(unavailable));
    }

    /** Live-record preview: computed numbers, manual lines ZERO + named reasons. */
    public static ExitPreviewDto previewFromNumbers(ExitNumbers numbers) {
        return previewFromNumbers(numbers, null, null);
    }

    /**
     * Live-record preview with the auto-resolved expense reimbursement and
     * loan advance balances. A null argument means the source was not wired
     * (or failed): the line stays ZERO with its unavailable reason. A
     * non-null value (including ZERO for "nothing owed") is folded into the
     * net payable and drops the reason.
     */
    public static ExitPreviewDto previewFromNumbers(ExitNumbers numbers, BigDecimal reimbursement,
                                                    BigDecimal advances) {
        List<String> unavailable = new ArrayList<>();
        if (numbers.lopDays() == null) {
            unavailable.add(REASON_LOP);
        }
        unavailable.add(REASON_NOTICE_PAY);
        unavailable.add(REASON_GRATUITY);
        if (reimbursement == null) {
            unavailable.add(REASON_REIMBURSEMENT);
        }
        if (advances == null) {
            unavailable.add(REASON_ADVANCES);
        }
        BigDecimal reimb = reimbursement == null ? BigDecimal.ZERO : reimbursement;
        BigDecimal adv = advances == null ? BigDecimal.ZERO : advances;
        return new ExitPreviewDto(
                numbers.salaryBase(),
                numbers.earnedTillLwd(),
                numbers.leaveEncashment(),
                numbers.encashedDays(),
                Math.toIntExact(numbers.unreturnedAssetCount()),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                numbers.netPayable(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, reimb, adv),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                numbers.lopDays() == null ? BigDecimal.ZERO : numbers.lopDays(),
                reimb,
                adv,
                joinReasons(unavailable));
    }

    /** SETTLED-record preview from the stored breakdown (salaryBase/unreturned stay null, as TS). */
    static ExitPreviewDto previewFromSettlement(ExitSettlementDto settlement) {
        return new ExitPreviewDto(
                null,
                settlement.earnedTillLwd(),
                settlement.leaveEncashment(),
                settlement.encashedDays(),
                null,
                settlement.otherCredits(),
                settlement.recoveries(),
                settlement.statutoryDeductions(),
                settlement.netPayable(),
                settlement.noticePayAmount(),
                settlement.gratuityAmount(),
                settlement.lopDays(),
                settlement.reimbursementTotal(),
                settlement.advancesRecovered(),
                settlement.unavailableReasons());
    }

    static ExitRecordDto toRecordDto(ExitRecord r, ExitEmployeeFacts facts, int[] taskCounts) {
        return new ExitRecordDto(
                r.getId(),
                r.getEmployeeId(),
                facts == null ? null : facts.employeeName(),
                facts == null ? null : facts.employeeCode(),
                facts == null ? null : facts.designationTitle(),
                facts == null ? null : facts.departmentName(),
                facts == null ? null : facts.joiningDate(),
                r.getType(), r.getReason(), r.getNoticeDate(), r.getLastWorkingDate(),
                r.getStatus(),
                parseSettlement(r.getSettlement()),
                r.getInitiatedBy(), r.getInitiatedAt(), r.getSettledAt(), r.getSettledBy(),
                r.getNotes(),
                taskCounts != null ? new ExitTaskCountsDto(taskCounts[0], taskCounts[1]) : null,
                r.getFlowId());
    }

    static String displayName(ExitEmployeeFacts facts) {
        if (facts == null) {
            return "employee";
        }
        return facts.employeeName() == null || facts.employeeName().isBlank()
                ? "employee" : facts.employeeName() + " (" + facts.employeeCode() + ")";
    }

    // ------------------------------------------------------------------
    // Settlement JSON (TS field names/order, no library).
    // ------------------------------------------------------------------

    /** Builds the settlement JSON string (TS field names/order) without a JSON library. */
    static String toSettlementJson(ExitSettlementDto s) {
        StringBuilder json = new StringBuilder();
        json.append('{');
        appendNumber(json, "earnedTillLwd", s.earnedTillLwd(), true);
        appendNumber(json, "leaveEncashment", s.leaveEncashment(), false);
        appendNumber(json, "encashedDays", s.encashedDays(), false);
        appendNumber(json, "otherCredits", s.otherCredits(), false);
        appendNumber(json, "recoveries", s.recoveries(), false);
        appendNumber(json, "statutoryDeductions", s.statutoryDeductions(), false);
        appendNumber(json, "netPayable", s.netPayable(), false);
        json.append(",\"currency\":");
        if (s.currency() == null) {
            json.append("null");
        } else {
            json.append(jsonString(s.currency()));
        }
        appendNumber(json, "noticePayAmount", s.noticePayAmount(), false);
        appendNumber(json, "gratuityAmount", s.gratuityAmount(), false);
        appendNumber(json, "lopDays", s.lopDays(), false);
        appendNumber(json, "reimbursementTotal", s.reimbursementTotal(), false);
        appendNumber(json, "advancesRecovered", s.advancesRecovered(), false);
        json.append(",\"unavailableReasons\":");
        json.append(s.unavailableReasons() == null ? "null" : jsonString(s.unavailableReasons()));
        json.append('}');
        return json.toString();
    }

    private static void appendNumber(StringBuilder json, String field, BigDecimal value, boolean first) {
        if (!first) {
            json.append(',');
        }
        json.append('"').append(field).append("\":");
        json.append(value != null ? value.toPlainString() : "null");
    }

    /** Minimal JSON string literal (quotes/backslashes/control chars). */
    static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
        return out.toString();
    }

    /** Parses a settlement JSON string written by TS or this impl; null input/unparseable -> null. */
    static ExitSettlementDto parseSettlement(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        String currency = null;
        Matcher currencyMatcher = CURRENCY_FIELD.matcher(json);
        if (currencyMatcher.find()) {
            currency = currencyMatcher.group(1);
        }
        return new ExitSettlementDto(
                numberField(json, "earnedTillLwd"),
                numberField(json, "leaveEncashment"),
                numberField(json, "encashedDays"),
                numberField(json, "otherCredits"),
                numberField(json, "recoveries"),
                numberField(json, "statutoryDeductions"),
                numberField(json, "netPayable"),
                currency,
                numberField(json, "noticePayAmount"),
                numberField(json, "gratuityAmount"),
                numberField(json, "lopDays"),
                numberField(json, "reimbursementTotal"),
                numberField(json, "advancesRecovered"),
                ExitFlowSeeder.stringField(json, "unavailableReasons"));
    }

    private static BigDecimal numberField(String json, String field) {
        Matcher matcher = Pattern.compile(String.format(NUMBER_FIELD.pattern(), Pattern.quote(field)))
                .matcher(json);
        if (!matcher.find()) {
            return null;
        }
        String raw = matcher.group(1);
        if (raw == null || "null".equals(raw)) {
            return null;
        }
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
