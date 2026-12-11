package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure payroll GL journal builder (Zoho Y13 slice R3): turns the persisted
 * money buckets of a run's payslips into balanced double-entry lines. No
 * repository, entity or JSON concerns live here — the service layer maps
 * {@code Payslip} rows + parsed {@code calculation_snapshot} lines into
 * {@link PayslipInput} / {@link SnapshotLine} and {@code SalaryComponent}
 * GL mappings into {@link ComponentGlMapping}.
 *
 * <h3>Entry rules (per payslip, then aggregated)</h3>
 * <ol>
 *   <li><b>Earnings:</b> Dr expense account per earning component, summed
 *       credit-side against net pay (rule 4). Component amounts come from the
 *       payslip's calculation snapshot when present — full-month line amounts
 *       re-prorated exactly as the engine prorated them
 *       ({@link PayrollEngineShared#round} of {@code amount × paidDays /
 *       workingDays}) — otherwise from the four legacy buckets
 *       (BASIC/HRA/OTHER_ALLOWANCES/VARIABLE_PAY). Any residual
 *       ({@code gross − splits}; arrears deltas fold into gross/buckets after
 *       the snapshot was taken) posts as one {@link #ARREARS_ADJUSTMENT}
 *       line on {@link #SALARY_EXPENSE} so earning debits always tie to
 *       gross.</li>
 *   <li><b>Employer statutory cost:</b> Dr PF_EMPLOYER_EXPENSE
 *       {@code employerPf}, Dr EDLI_EXPENSE {@code edli} (the engine charges
 *       EDLI <i>in addition to</i> employer PF — see
 *       {@link PayrollEngineSummary} employer-cost formula), Dr
 *       ESI_EMPLOYER_EXPENSE {@code employerEsi}, Dr LWF_EMPLOYER_EXPENSE
 *       {@code lwfEmployer}. Custom template EMPLOYER_CONTRIBUTION snapshot
 *       lines (when a snapshot exists) post Dr expense / Cr payable per
 *       component, prorated the same way.</li>
 *   <li><b>Employee deductions:</b> the payslip buckets credit their
 *       payables — PF employee, ESI employee, TDS, professional tax, LWF
 *       employee, and {@code otherDeductions}. When a snapshot exists,
 *       custom DEDUCTION component lines split {@code otherDeductions} per
 *       component (each to its own liability account) and the remainder
 *       (loan recoveries / manual others) credits
 *       {@link #OTHER_DEDUCTIONS_PAYABLE}; a negative remainder is a data
 *       inconsistency and fails the build.</li>
 *   <li><b>Net clearing:</b> one credit to the clearing account for
 *       the payslip {@code net} (the gross-credit-minus-deduction-debits
 *       clearing presentation collapsed to its net balance — the bank
 *       payable): the tenant {@link ClearingAccount} override when given
 *       (slice T10), else {@link #SALARY_PAYABLE_NET}. Per-component GL
 *       mappings never apply to this line. A negative net cannot journal
 *       in v1 and fails the build.</li>
 *   <li><b>Employer PF split:</b> the EPS diversion
 *       {@code min(round(epsWages × 8.33%), employerPf)} credits
 *       {@link #EPS_PAYABLE} (mirrors the ECR derivation in
 *       {@code PayrollRunExports#epsContribution}); the remainder of
 *       {@code employerPf} credits {@link #PF_EMPLOYER_PAYABLE}; EDLI
 *       credits {@link #EDLI_PAYABLE}. Employer ESI and employer LWF credit
 *       their payables (LWF employee + employer shares combine into the
 *       single {@link #LWF_PAYABLE} account).</li>
 *   <li><b>Non-cash provisions (slice U2):</b> when the payslip's
 *       {@code gratuityProvision} &gt; 0, Dr
 *       {@link #GRATUITY_PROVISION_EXPENSE} / Cr
 *       {@link #GRATUITY_PROVISION_PAYABLE}; when {@code statutoryBonus}
 *       &gt; 0, Dr {@link #STATUTORY_BONUS_EXPENSE} / Cr
 *       {@link #STATUTORY_BONUS_PAYABLE}. Both accounts are overridable via
 *       a component mapping keyed {@link #KEY_GRATUITY_PROVISION} /
 *       {@link #KEY_STATUTORY_BONUS} (the other pseudo-keys' mechanism).
 *       Provisions are <b>non-cash</b>: they never touch the net clearing
 *       line (rule 4 stays the payslip {@code net}) and they are not part
 *       of {@code gross} or deductions — each posts the same amount on
 *       both sides, so the identity below gains them symmetrically. A
 *       negative provision bucket fails the build.</li>
 * </ol>
 *
 * <h3>Balance proof</h3>
 * Per payslip: earning debits = gross (rule 1 residual guarantee); employer
 * debits = {@code employerPf + edli + employerEsi + lwfEmployer + custom};
 * provision debits = {@code gratuityProvision + statutoryBonus}. Credits =
 * net + employee-deduction buckets + employer payable credits
 * ({@code employerPf} split EPS/employer-net, {@code edli},
 * {@code employerEsi}, {@code lwfEmployer}, custom) + the same two
 * provisions. Since the engine guarantees {@code net = gross −
 * (pfEmployee + esiEmployee + tds + professionalTax + lwf +
 * otherDeductions)}, debits = gross + employer + provisions and credits =
 * net + deductions + employer + provisions = gross + employer +
 * provisions. The builder <b>verifies</b> the identity on every payslip
 * (stored {@code totalDeductions} when present, and
 * {@code gross − Σbuckets = net}) and asserts the final totals equal
 * {@code Σgross + ΣemployerStatutory + ΣcustomEmployer + Σprovisions};
 * any violation throws {@link IllegalStateException} and nothing is
 * persisted. Payslips with zero provisions journal exactly as before this
 * slice (the ₹76,075 R3 oracle is unchanged).
 *
 * <p><b>Still excluded (documented):</b> BENEFIT / REIMBURSEMENT / INFO
 * snapshot categories (the engine gives them no gross/deduction effect).
 *
 * <h3>Default chart and override precedence</h3>
 * Per-component {@link ComponentGlMapping} wins over the defaults below
 * whenever the mapped account is non-blank: earning components use
 * {@code glExpenseAccount} (their {@code glLiabilityAccount} is ignored —
 * earnings always clear through net pay); DEDUCTION components use
 * {@code glLiabilityAccount}; EMPLOYER_CONTRIBUTION components use both.
 * Statutory buckets honour a mapping row keyed by their well-known bucket
 * key ({@code PF_EMPLOYEE}, {@code PF_EMPLOYER}, {@code EPS}, {@code EDLI},
 * {@code ESI_EMPLOYEE}, {@code ESI_EMPLOYER}, {@code PROFESSIONAL_TAX}
 * (alias {@code PT}), {@code TDS}, {@code LWF} (alias {@code LWF_EMPLOYEE}),
 * {@code LWF_EMPLOYER}, {@code GRATUITY_PROVISION}, {@code STATUTORY_BONUS})
 * — {@code glLiabilityAccount} for the payable side,
 * {@code glExpenseAccount} for the employer expense side. Component keys
 * are matched case-insensitively; output {@code componentKey}s are
 * canonical upper-case. The net-pay clearing line is the one exception:
 * a tenant {@link ClearingAccount} (from {@code payroll_gl_config}, V29)
 * overrides {@link #SALARY_PAYABLE_NET} and its chart name, and no
 * component mapping is consulted for it.
 */
public final class PayrollJournalBuilder {

    // -- Default chart: expense accounts (debit) ---------------------------
    public static final String SALARY_EXPENSE = "SALARY_EXPENSE";
    public static final String PF_EMPLOYER_EXPENSE = "PF_EMPLOYER_EXPENSE";
    public static final String ESI_EMPLOYER_EXPENSE = "ESI_EMPLOYER_EXPENSE";
    public static final String EDLI_EXPENSE = "EDLI_EXPENSE";
    public static final String LWF_EMPLOYER_EXPENSE = "LWF_EMPLOYER_EXPENSE";
    public static final String EMPLOYER_CONTRIBUTION_EXPENSE = "EMPLOYER_CONTRIBUTION_EXPENSE";
    /** U2: non-cash gratuity provision expense (Dr). Overridable via {@link #KEY_GRATUITY_PROVISION}. */
    public static final String GRATUITY_PROVISION_EXPENSE = "GRATUITY_PROVISION_EXPENSE";
    /** U2: statutory-bonus provision expense (Dr). Overridable via {@link #KEY_STATUTORY_BONUS}. */
    public static final String STATUTORY_BONUS_EXPENSE = "STATUTORY_BONUS_EXPENSE";

    // -- Default chart: liability / clearing accounts (credit) -------------
    public static final String SALARY_PAYABLE_NET = "SALARY_PAYABLE_NET";
    public static final String PF_EMPLOYEE_PAYABLE = "PF_EMPLOYEE_PAYABLE";
    public static final String PF_EMPLOYER_PAYABLE = "PF_EMPLOYER_PAYABLE";
    public static final String EPS_PAYABLE = "EPS_PAYABLE";
    public static final String EDLI_PAYABLE = "EDLI_PAYABLE";
    public static final String ESI_EMPLOYEE_PAYABLE = "ESI_EMPLOYEE_PAYABLE";
    public static final String ESI_EMPLOYER_PAYABLE = "ESI_EMPLOYER_PAYABLE";
    public static final String PT_PAYABLE = "PT_PAYABLE";
    public static final String TDS_PAYABLE = "TDS_PAYABLE";
    public static final String LWF_PAYABLE = "LWF_PAYABLE";
    public static final String OTHER_DEDUCTIONS_PAYABLE = "OTHER_DEDUCTIONS_PAYABLE";
    public static final String EMPLOYER_CONTRIBUTION_PAYABLE = "EMPLOYER_CONTRIBUTION_PAYABLE";
    /** U2: gratuity provision payable (Cr). Overridable via {@link #KEY_GRATUITY_PROVISION}. */
    public static final String GRATUITY_PROVISION_PAYABLE = "GRATUITY_PROVISION_PAYABLE";
    /** U2: statutory-bonus provision payable (Cr). Overridable via {@link #KEY_STATUTORY_BONUS}. */
    public static final String STATUTORY_BONUS_PAYABLE = "STATUTORY_BONUS_PAYABLE";

    /** Component key of the gross-residual (arrears-fold) earning line. */
    public static final String ARREARS_ADJUSTMENT = "ARREARS_ADJUSTMENT";
    /** Component key of the non-component remainder of {@code otherDeductions}. */
    public static final String OTHER_DEDUCTIONS_KEY = "OTHER_DEDUCTIONS";

    // Canonical component/bucket keys used on journal lines.
    public static final String KEY_BASIC = "BASIC";
    public static final String KEY_HRA = "HRA";
    public static final String KEY_OTHER_ALLOWANCES = "OTHER_ALLOWANCES";
    public static final String KEY_VARIABLE_PAY = "VARIABLE_PAY";
    public static final String KEY_PF_EMPLOYEE = "PF_EMPLOYEE";
    public static final String KEY_PF_EMPLOYER = "PF_EMPLOYER";
    public static final String KEY_EPS = "EPS";
    public static final String KEY_EDLI = "EDLI";
    public static final String KEY_ESI_EMPLOYEE = "ESI_EMPLOYEE";
    public static final String KEY_ESI_EMPLOYER = "ESI_EMPLOYER";
    public static final String KEY_PROFESSIONAL_TAX = "PROFESSIONAL_TAX";
    public static final String KEY_TDS = "TDS";
    public static final String KEY_LWF = "LWF";
    public static final String KEY_LWF_EMPLOYER = "LWF_EMPLOYER";
    /** U2 pseudo-key for the gratuity provision bucket (mapping override + line component key). */
    public static final String KEY_GRATUITY_PROVISION = "GRATUITY_PROVISION";
    /** U2 pseudo-key for the statutory-bonus provision bucket (mapping override + line component key). */
    public static final String KEY_STATUTORY_BONUS = "STATUTORY_BONUS";

    /** EPS pension diversion rate (statutory 8.33%; mirrors the ECR derivation). */
    private static final BigDecimal EPS_RATE = new BigDecimal("0.0833");

    private static final BigDecimal ZERO2 = BigDecimal.ZERO.setScale(2);

    private static final Map<String, String> DEFAULT_NAMES = Map.ofEntries(
            Map.entry(SALARY_EXPENSE, "Salary expense"),
            Map.entry(PF_EMPLOYER_EXPENSE, "Employer PF expense"),
            Map.entry(ESI_EMPLOYER_EXPENSE, "Employer ESI expense"),
            Map.entry(EDLI_EXPENSE, "EDLI expense"),
            Map.entry(LWF_EMPLOYER_EXPENSE, "Employer LWF expense"),
            Map.entry(EMPLOYER_CONTRIBUTION_EXPENSE, "Employer contribution expense"),
            Map.entry(SALARY_PAYABLE_NET, "Salary payable (net)"),
            Map.entry(PF_EMPLOYEE_PAYABLE, "PF payable - employee"),
            Map.entry(PF_EMPLOYER_PAYABLE, "PF payable - employer"),
            Map.entry(EPS_PAYABLE, "EPS payable"),
            Map.entry(EDLI_PAYABLE, "EDLI payable"),
            Map.entry(ESI_EMPLOYEE_PAYABLE, "ESI payable - employee"),
            Map.entry(ESI_EMPLOYER_PAYABLE, "ESI payable - employer"),
            Map.entry(PT_PAYABLE, "Professional tax payable"),
            Map.entry(TDS_PAYABLE, "TDS payable"),
            Map.entry(LWF_PAYABLE, "Labour welfare fund payable"),
            Map.entry(OTHER_DEDUCTIONS_PAYABLE, "Other deductions payable"),
            Map.entry(EMPLOYER_CONTRIBUTION_PAYABLE, "Employer contribution payable"),
            Map.entry(GRATUITY_PROVISION_EXPENSE, "Gratuity provision expense"),
            Map.entry(STATUTORY_BONUS_EXPENSE, "Statutory bonus provision expense"),
            Map.entry(GRATUITY_PROVISION_PAYABLE, "Gratuity provision payable"),
            Map.entry(STATUTORY_BONUS_PAYABLE, "Statutory bonus provision payable"));

    private PayrollJournalBuilder() {
    }

    /**
     * One payslip's persisted money buckets plus its parsed calculation
     * snapshot (full-month component amounts; {@code null}/empty = legacy
     * four-bucket mode). {@code totalDeductions} is the stored bucket total
     * (nullable) — the builder re-derives it from the deduction buckets and
     * cross-checks when present. {@code gratuityProvision} /
     * {@code statutoryBonus} are the engine-computed non-cash provision
     * buckets (slice U2; null = zero — see the legacy constructor below,
     * kept so pre-U2 callers/fixtures compile and journal unchanged).
     */
    public record PayslipInput(
            String employeeId,
            Integer workingDays,
            BigDecimal paidDays,
            BigDecimal basic,
            BigDecimal hra,
            BigDecimal allowances,
            BigDecimal variablePay,
            BigDecimal gross,
            BigDecimal pfEmployee,
            BigDecimal esiEmployee,
            BigDecimal tds,
            BigDecimal professionalTax,
            BigDecimal lwf,
            BigDecimal lwfEmployer,
            BigDecimal otherDeductions,
            BigDecimal totalDeductions,
            BigDecimal net,
            BigDecimal employerPf,
            BigDecimal employerEsi,
            BigDecimal edli,
            BigDecimal epsWages,
            BigDecimal gratuityProvision,
            BigDecimal statutoryBonus,
            List<SnapshotLine> snapshot) {

        /** Pre-U2 shape (no provision buckets): provisions default to zero. */
        public PayslipInput(
                String employeeId,
                Integer workingDays,
                BigDecimal paidDays,
                BigDecimal basic,
                BigDecimal hra,
                BigDecimal allowances,
                BigDecimal variablePay,
                BigDecimal gross,
                BigDecimal pfEmployee,
                BigDecimal esiEmployee,
                BigDecimal tds,
                BigDecimal professionalTax,
                BigDecimal lwf,
                BigDecimal lwfEmployer,
                BigDecimal otherDeductions,
                BigDecimal totalDeductions,
                BigDecimal net,
                BigDecimal employerPf,
                BigDecimal employerEsi,
                BigDecimal edli,
                BigDecimal epsWages,
                List<SnapshotLine> snapshot) {
            this(employeeId, workingDays, paidDays, basic, hra, allowances, variablePay, gross,
                    pfEmployee, esiEmployee, tds, professionalTax, lwf, lwfEmployer,
                    otherDeductions, totalDeductions, net, employerPf, employerEsi, edli,
                    epsWages, null, null, snapshot);
        }
    }

    /** One evaluated component line from a payslip's calculation snapshot. */
    public record SnapshotLine(String key, String category, BigDecimal amount) {
    }

    /**
     * GL mapping for one salary component (from its {@code SalaryComponent}
     * row): {@code key} is the component key (any case), accounts nullable
     * (= builder default). {@code name} is only a display label for
     * tenant-mapped account names.
     */
    public record ComponentGlMapping(String key, String name, String glExpenseAccount,
                                     String glLiabilityAccount) {
    }

    /**
     * Tenant bank-clearing override for the net-pay line (slice T10, from
     * the tenant's {@code payroll_gl_config} row): {@code code} replaces
     * {@link #SALARY_PAYABLE_NET}; {@code name} replaces its chart name
     * (null/blank = chart name for the code, else the code itself). A
     * null override — or a blank code — keeps the builder defaults.
     */
    public record ClearingAccount(String code, String name) {
    }

    /** One aggregated journal line ({@code employeeId} null at run level). */
    public record DraftLine(String accountCode, String accountName, BigDecimal debit,
                            BigDecimal credit, String componentKey, String employeeId,
                            int sortOrder) {
    }

    /** Balanced journal draft: lines in posting order plus scale-2 totals. */
    public record JournalDraft(List<DraftLine> lines, BigDecimal totalDebit, BigDecimal totalCredit) {
    }

    /**
     * Builds the journal for one run.
     *
     * @param payslips       the run's payslip inputs (null treated as empty;
     *                       an empty run builds an empty, trivially balanced
     *                       draft — the service refuses empty runs upstream)
     * @param mappingByKey   component key (any case) → GL mapping; null = defaults
     * @param employeeLevel  true: one line set per employee
     *                       ({@code employeeId} set); false: run-level totals
     *                       aggregated by (account, component, side)
     * @throws IllegalStateException when any payslip's buckets do not tie
     *                               ({@code gross − deductions = net}, stored
     *                               total vs bucket sum), a net or a provision
     *                               bucket is negative, custom deduction
     *                               splits exceed {@code otherDeductions}, or
     *                               the final debits do not equal credits /
     *                               the expected {@code gross + employer
     *                               contributions + provisions}
     */
    public static JournalDraft build(List<PayslipInput> payslips,
                                     Map<String, ComponentGlMapping> mappingByKey,
                                     boolean employeeLevel) {
        return build(payslips, mappingByKey, employeeLevel, null);
    }

    /**
     * Builds the journal with a tenant clearing-account override (slice
     * T10): the net-pay credit posts to {@code clearingAccount} instead of
     * {@link #SALARY_PAYABLE_NET}. Totals are unaffected — only the
     * clearing line's account code/name change.
     *
     * @param clearingAccount tenant override, or null for builder defaults
     */
    public static JournalDraft build(List<PayslipInput> payslips,
                                     Map<String, ComponentGlMapping> mappingByKey,
                                     boolean employeeLevel,
                                     ClearingAccount clearingAccount) {
        Map<String, ComponentGlMapping> mapping = normalizeMapping(mappingByKey);
        Aggregator agg = new Aggregator(employeeLevel);
        BigDecimal expectedTotal = ZERO2;

        if (payslips != null) {
            for (PayslipInput p : payslips) {
                if (p == null) {
                    continue;
                }
                expectedTotal = expectedTotal.add(buildPayslip(p, mapping, agg, clearingAccount));
            }
        }

        List<DraftLine> lines = agg.toLines();
        BigDecimal totalDebit = ZERO2;
        BigDecimal totalCredit = ZERO2;
        for (DraftLine line : lines) {
            totalDebit = totalDebit.add(line.debit());
            totalCredit = totalCredit.add(line.credit());
        }
        totalDebit = scale2(totalDebit);
        totalCredit = scale2(totalCredit);
        expectedTotal = scale2(expectedTotal);
        if (totalDebit.compareTo(totalCredit) != 0 || totalDebit.compareTo(expectedTotal) != 0) {
            throw new IllegalStateException("Payroll journal unbalanced: debits=" + totalDebit
                    + ", credits=" + totalCredit
                    + ", expected (gross + employer contributions + provisions)="
                    + expectedTotal + ". Refusing to produce an unbalanced journal.");
        }
        return new JournalDraft(List.copyOf(lines), totalDebit, totalCredit);
    }

    /** EPS pension diversion of employer PF (mirrors the ECR derivation). */
    public static BigDecimal epsContribution(BigDecimal epsWages, BigDecimal employerPf) {
        BigDecimal diversion = PayrollEngineShared.round(
                PayrollEngineShared.nonNeg(epsWages).multiply(EPS_RATE));
        return scale2(diversion
                .min(PayrollEngineShared.nonNeg(employerPf))
                .max(BigDecimal.ZERO));
    }

    // ------------------------------------------------------------------
    // Per-payslip posting. Returns this payslip's contribution to the
    // expected journal total (gross + employer statutory + custom employer
    // + non-cash provisions, slice U2).
    // ------------------------------------------------------------------
    private static BigDecimal buildPayslip(PayslipInput p, Map<String, ComponentGlMapping> mapping,
                                           Aggregator agg, ClearingAccount clearingAccount) {
        String employeeKey = agg.employeeKey(p.employeeId());
        BigDecimal gross = z(p.gross());
        BigDecimal pfEmp = z(p.pfEmployee());
        BigDecimal esiEmp = z(p.esiEmployee());
        BigDecimal tds = z(p.tds());
        BigDecimal pt = z(p.professionalTax());
        BigDecimal lwf = z(p.lwf());
        BigDecimal lwfEmployer = z(p.lwfEmployer());
        BigDecimal other = z(p.otherDeductions());
        BigDecimal net = z(p.net());
        BigDecimal employerPf = z(p.employerPf());
        BigDecimal employerEsi = z(p.employerEsi());
        BigDecimal edli = z(p.edli());
        BigDecimal gratuityProvision = z(p.gratuityProvision());
        BigDecimal statutoryBonus = z(p.statutoryBonus());

        BigDecimal deductionSum = pfEmp.add(esiEmp).add(tds).add(pt).add(lwf).add(other);
        if (p.totalDeductions() != null && scale2(p.totalDeductions()).compareTo(deductionSum) != 0) {
            throw unbalanced(p, "stored totalDeductions " + scale2(p.totalDeductions())
                    + " does not equal the sum of deduction buckets " + deductionSum);
        }
        if (gross.subtract(deductionSum).compareTo(net) != 0) {
            throw unbalanced(p, "gross - deductions (" + gross.subtract(deductionSum)
                    + ") does not equal net " + net);
        }
        if (net.signum() < 0) {
            throw unbalanced(p, "negative net pay " + net
                    + " cannot be journalised in v1 (recover it through deductions first)");
        }
        // Provisions are expense/payable pairs on the persisted buckets; a
        // negative bucket has no posting meaning and must fail, not net off.
        if (gratuityProvision.signum() < 0) {
            throw unbalanced(p, "negative gratuityProvision " + gratuityProvision
                    + " cannot be journalised");
        }
        if (statutoryBonus.signum() < 0) {
            throw unbalanced(p, "negative statutoryBonus " + statutoryBonus
                    + " cannot be journalised");
        }

        BigDecimal ratio = prorationRatio(p);
        List<SnapshotLine> snapshot = p.snapshot() == null ? List.of() : p.snapshot();
        boolean hasSnapshot = !snapshot.isEmpty();

        // -- Rule 1: earning expense debits --------------------------------
        BigDecimal earningSum = ZERO2;
        if (hasSnapshot) {
            for (SnapshotLine line : snapshot) {
                if (line == null || !"EARNING".equalsIgnoreCase(trim(line.category()))) {
                    continue;
                }
                BigDecimal amount = prorate(line.amount(), ratio);
                if (amount.signum() == 0) {
                    continue;
                }
                String key = canonicalKey(line.key());
                agg.add(employeeKey, expenseAccount(mapping, key, SALARY_EXPENSE), true, amount,
                        key, nameFor(mapping, key, expenseAccount(mapping, key, SALARY_EXPENSE)));
                earningSum = earningSum.add(amount);
            }
        } else {
            earningSum = earningSum.add(bucketEarning(agg, employeeKey, mapping, KEY_BASIC, p.basic()));
            earningSum = earningSum.add(bucketEarning(agg, employeeKey, mapping, KEY_HRA, p.hra()));
            earningSum = earningSum.add(bucketEarning(agg, employeeKey, mapping,
                    KEY_OTHER_ALLOWANCES, p.allowances()));
            earningSum = earningSum.add(bucketEarning(agg, employeeKey, mapping,
                    KEY_VARIABLE_PAY, p.variablePay()));
        }
        BigDecimal residual = gross.subtract(earningSum);
        if (residual.signum() > 0) {
            agg.add(employeeKey, SALARY_EXPENSE, true, residual, ARREARS_ADJUSTMENT,
                    DEFAULT_NAMES.get(SALARY_EXPENSE));
        } else if (residual.signum() < 0) {
            agg.add(employeeKey, SALARY_EXPENSE, false, residual.negate(), ARREARS_ADJUSTMENT,
                    DEFAULT_NAMES.get(SALARY_EXPENSE));
        }

        // -- Rule 2: employer statutory + custom contribution debits -------
        BigDecimal customEmployer = ZERO2;
        if (hasSnapshot) {
            for (SnapshotLine line : snapshot) {
                if (line == null || !"EMPLOYER_CONTRIBUTION".equalsIgnoreCase(trim(line.category()))) {
                    continue;
                }
                BigDecimal amount = prorate(line.amount(), ratio);
                if (amount.signum() == 0) {
                    continue;
                }
                String key = canonicalKey(line.key());
                String expense = expenseAccount(mapping, key, EMPLOYER_CONTRIBUTION_EXPENSE);
                String liability = liabilityAccount(mapping, List.of(key), EMPLOYER_CONTRIBUTION_PAYABLE);
                agg.add(employeeKey, expense, true, amount, key, nameFor(mapping, key, expense));
                agg.add(employeeKey, liability, false, amount, key, nameFor(mapping, key, liability));
                customEmployer = customEmployer.add(amount);
            }
        }
        addDebitIfNonZero(agg, employeeKey, mapping, KEY_PF_EMPLOYER, employerPf,
                PF_EMPLOYER_EXPENSE, true);
        addDebitIfNonZero(agg, employeeKey, mapping, KEY_EDLI, edli, EDLI_EXPENSE, true);
        addDebitIfNonZero(agg, employeeKey, mapping, KEY_ESI_EMPLOYER, employerEsi,
                ESI_EMPLOYER_EXPENSE, true);
        addDebitIfNonZero(agg, employeeKey, mapping, KEY_LWF_EMPLOYER, lwfEmployer,
                LWF_EMPLOYER_EXPENSE, true);

        // -- Rule 4: net-pay clearing credit --------------------------------
        // Tenant clearing override (T10) wins over the SALARY_PAYABLE_NET
        // default; component mappings never apply to this line.
        if (net.signum() != 0) {
            String clearingCode = clearingCode(clearingAccount);
            agg.add(employeeKey, clearingCode, false, net, null,
                    clearingName(clearingAccount, clearingCode));
        }

        // -- Rules 3+5: deduction / employer payable credits ----------------
        addCreditIfNonZero(agg, employeeKey, mapping, List.of(KEY_PF_EMPLOYEE), pfEmp,
                PF_EMPLOYEE_PAYABLE, KEY_PF_EMPLOYEE);
        BigDecimal eps = epsContribution(p.epsWages(), employerPf);
        if (eps.signum() != 0) {
            addCreditIfNonZero(agg, employeeKey, mapping, List.of(KEY_EPS), eps,
                    EPS_PAYABLE, KEY_EPS);
        }
        BigDecimal employerPfNet = employerPf.subtract(eps);
        if (employerPfNet.signum() < 0) {
            throw unbalanced(p, "EPS diversion " + eps + " exceeds employer PF " + employerPf);
        }
        addCreditIfNonZero(agg, employeeKey, mapping, List.of(KEY_PF_EMPLOYER), employerPfNet,
                PF_EMPLOYER_PAYABLE, KEY_PF_EMPLOYER);
        addCreditIfNonZero(agg, employeeKey, mapping, List.of(KEY_EDLI), edli,
                EDLI_PAYABLE, KEY_EDLI);
        addCreditIfNonZero(agg, employeeKey, mapping, List.of(KEY_ESI_EMPLOYEE), esiEmp,
                ESI_EMPLOYEE_PAYABLE, KEY_ESI_EMPLOYEE);
        addCreditIfNonZero(agg, employeeKey, mapping, List.of(KEY_ESI_EMPLOYER), employerEsi,
                ESI_EMPLOYER_PAYABLE, KEY_ESI_EMPLOYER);
        addCreditIfNonZero(agg, employeeKey, mapping, List.of(KEY_TDS), tds,
                TDS_PAYABLE, KEY_TDS);
        addCreditIfNonZero(agg, employeeKey, mapping,
                List.of(KEY_PROFESSIONAL_TAX, "PT"), pt, PT_PAYABLE, KEY_PROFESSIONAL_TAX);
        // LWF employee + employer shares combine into the one payable account.
        addCreditIfNonZero(agg, employeeKey, mapping, List.of(KEY_LWF, KEY_LWF_EMPLOYER),
                lwf.add(lwfEmployer), LWF_PAYABLE, KEY_LWF);

        // otherDeductions: custom DEDUCTION components split it when a
        // snapshot exists; the remainder is the generic payable.
        BigDecimal componentDeductionSum = ZERO2;
        if (hasSnapshot) {
            for (SnapshotLine line : snapshot) {
                if (line == null || !"DEDUCTION".equalsIgnoreCase(trim(line.category()))) {
                    continue;
                }
                BigDecimal amount = prorate(line.amount(), ratio);
                if (amount.signum() == 0) {
                    continue;
                }
                String key = canonicalKey(line.key());
                String liability = liabilityAccount(mapping, List.of(key), OTHER_DEDUCTIONS_PAYABLE);
                agg.add(employeeKey, liability, false, amount, key, nameFor(mapping, key, liability));
                componentDeductionSum = componentDeductionSum.add(amount);
            }
        }
        BigDecimal otherRemainder = other.subtract(componentDeductionSum);
        if (otherRemainder.signum() < 0) {
            throw unbalanced(p, "custom deduction components (" + componentDeductionSum
                    + ") exceed otherDeductions bucket (" + other + ")");
        }
        if (otherRemainder.signum() != 0) {
            agg.add(employeeKey, OTHER_DEDUCTIONS_PAYABLE, false, otherRemainder,
                    OTHER_DEDUCTIONS_KEY, DEFAULT_NAMES.get(OTHER_DEDUCTIONS_PAYABLE));
        }

        // -- Rule 6 (U2): non-cash provision pairs ---------------------------
        // Appended after the R3 lines so pre-U2 line orderings are unchanged
        // when provisions are present. Each pair posts the same amount Dr
        // and Cr and never touches the net clearing line (rule 4 above).
        addProvisionPair(agg, employeeKey, mapping, KEY_GRATUITY_PROVISION,
                gratuityProvision, GRATUITY_PROVISION_EXPENSE, GRATUITY_PROVISION_PAYABLE);
        addProvisionPair(agg, employeeKey, mapping, KEY_STATUTORY_BONUS,
                statutoryBonus, STATUTORY_BONUS_EXPENSE, STATUTORY_BONUS_PAYABLE);

        return gross.add(employerPf).add(edli).add(employerEsi).add(lwfEmployer).add(customEmployer)
                .add(gratuityProvision).add(statutoryBonus);
    }

    private static BigDecimal bucketEarning(Aggregator agg, String employeeKey,
                                            Map<String, ComponentGlMapping> mapping,
                                            String key, BigDecimal bucketAmount) {
        BigDecimal amount = z(bucketAmount);
        if (amount.signum() == 0) {
            return ZERO2;
        }
        String account = expenseAccount(mapping, key, SALARY_EXPENSE);
        agg.add(employeeKey, account, true, amount, key, nameFor(mapping, key, account));
        return amount;
    }

    private static void addDebitIfNonZero(Aggregator agg, String employeeKey,
                                          Map<String, ComponentGlMapping> mapping,
                                          String mappingKey, BigDecimal amount,
                                          String defaultExpense, boolean employerExpense) {
        if (amount == null || amount.signum() == 0) {
            return;
        }
        String account = employerExpense
                ? expenseAccount(mapping, mappingKey, defaultExpense)
                : defaultExpense;
        agg.add(employeeKey, account, true, amount, mappingKey, nameFor(mapping, mappingKey, account));
    }

    /**
     * One U2 provision pair: Dr expense / Cr payable for the same amount,
     * both overridable via the mapping entry keyed by the provision's
     * pseudo-key. Zero amounts post nothing (R3 journals stay byte-identical).
     */
    private static void addProvisionPair(Aggregator agg, String employeeKey,
                                         Map<String, ComponentGlMapping> mapping,
                                         String key, BigDecimal amount,
                                         String defaultExpense, String defaultPayable) {
        if (amount == null || amount.signum() == 0) {
            return;
        }
        String expense = expenseAccount(mapping, key, defaultExpense);
        agg.add(employeeKey, expense, true, amount, key, nameFor(mapping, key, expense));
        String payable = liabilityAccount(mapping, List.of(key), defaultPayable);
        agg.add(employeeKey, payable, false, amount, key, nameFor(mapping, key, payable));
    }

    private static void addCreditIfNonZero(Aggregator agg, String employeeKey,
                                           Map<String, ComponentGlMapping> mapping,
                                           List<String> mappingKeys, BigDecimal amount,
                                           String defaultLiability, String componentKey) {
        if (amount == null || amount.signum() == 0) {
            return;
        }
        String account = liabilityAccount(mapping, mappingKeys, defaultLiability);
        String nameKey = mappingKeys.size() == 1 ? mappingKeys.get(0) : componentKey;
        agg.add(employeeKey, account, false, amount, componentKey, nameFor(mapping, nameKey, account));
    }

    // ------------------------------------------------------------------
    // Mapping / account resolution
    // ------------------------------------------------------------------
    private static Map<String, ComponentGlMapping> normalizeMapping(
            Map<String, ComponentGlMapping> mappingByKey) {
        if (mappingByKey == null || mappingByKey.isEmpty()) {
            return Map.of();
        }
        Map<String, ComponentGlMapping> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, ComponentGlMapping> entry : mappingByKey.entrySet()) {
            String key = entry.getKey() != null ? entry.getKey() : null;
            ComponentGlMapping mapping = entry.getValue();
            String effectiveKey = canonicalKey(key != null ? key : mapping == null ? null : mapping.key());
            if (effectiveKey != null && mapping != null) {
                normalized.putIfAbsent(effectiveKey, mapping);
            }
        }
        return normalized;
    }

    private static String expenseAccount(Map<String, ComponentGlMapping> mapping, String key,
                                         String defaultAccount) {
        ComponentGlMapping m = key == null ? null : mapping.get(key);
        String mapped = m == null ? null : blankToNull(m.glExpenseAccount());
        return mapped != null ? mapped : defaultAccount;
    }

    private static String liabilityAccount(Map<String, ComponentGlMapping> mapping,
                                           List<String> keys, String defaultAccount) {
        for (String key : keys) {
            ComponentGlMapping m = key == null ? null : mapping.get(key);
            String mapped = m == null ? null : blankToNull(m.glLiabilityAccount());
            if (mapped != null) {
                return mapped;
            }
        }
        return defaultAccount;
    }

    /** Clearing account code: tenant override when non-blank, else the default. */
    private static String clearingCode(ClearingAccount clearingAccount) {
        String code = clearingAccount == null ? null : blankToNull(clearingAccount.code());
        return code != null ? code : SALARY_PAYABLE_NET;
    }

    /**
     * Clearing display name: the tenant override name when given, else the
     * default chart name for the code, else the code itself.
     */
    private static String clearingName(ClearingAccount clearingAccount, String code) {
        String name = clearingAccount == null ? null : blankToNull(clearingAccount.name());
        if (name != null) {
            return name;
        }
        return DEFAULT_NAMES.getOrDefault(code, code);
    }

    /**
     * Display name: the default chart name when the account is a known
     * default code, else the component's display name when the mapping
     * carries one, else the account code itself.
     */
    private static String nameFor(Map<String, ComponentGlMapping> mapping, String key, String account) {
        String defaultName = DEFAULT_NAMES.get(account);
        if (defaultName != null) {
            return defaultName;
        }
        ComponentGlMapping m = key == null ? null : mapping.get(key);
        String componentName = m == null ? null : blankToNull(m.name());
        return componentName != null ? componentName : account;
    }

    // ------------------------------------------------------------------
    // Money / key helpers
    // ------------------------------------------------------------------
    private static BigDecimal prorate(BigDecimal fullMonthAmount, BigDecimal ratio) {
        BigDecimal prorated = PayrollEngineShared.round(
                PayrollEngineShared.nonNeg(fullMonthAmount).multiply(ratio));
        return scale2(prorated);
    }

    /** Engine proration ratio: paidSafe / workingDays, clamped like the engine. */
    private static BigDecimal prorationRatio(PayslipInput p) {
        int working = p.workingDays() == null ? 0 : p.workingDays();
        if (working <= 0) {
            return BigDecimal.ONE;
        }
        BigDecimal paid = p.paidDays() == null ? BigDecimal.valueOf(working)
                : p.paidDays().max(BigDecimal.ZERO).min(BigDecimal.valueOf(working));
        return paid.divide(BigDecimal.valueOf(working), MathContext.DECIMAL128);
    }

    private static IllegalStateException unbalanced(PayslipInput p, String detail) {
        return new IllegalStateException("Payroll journal unbalanced for employee "
                + p.employeeId() + ": " + detail + ". Refusing to produce an unbalanced journal.");
    }

    private record GroupKey(String employeeId, String accountCode, String componentKey, boolean debit) {
    }

    /** Insertion-ordered aggregation by (employee, account, component, side). */
    private static final class Aggregator {
        private final boolean employeeLevel;
        private final Map<GroupKey, DraftLine> lines = new LinkedHashMap<>();

        private Aggregator(boolean employeeLevel) {
            this.employeeLevel = employeeLevel;
        }

        private String employeeKey(String employeeId) {
            return employeeLevel ? employeeId : null;
        }

        private void add(String employeeKey, String accountCode, boolean debit, BigDecimal amount,
                         String componentKey, String accountName) {
            if (accountCode == null || amount == null || amount.signum() == 0) {
                return;
            }
            GroupKey key = new GroupKey(employeeKey, accountCode, componentKey, debit);
            DraftLine existing = lines.get(key);
            if (existing == null) {
                lines.put(key, new DraftLine(accountCode, accountName,
                        debit ? scale2(amount) : ZERO2,
                        debit ? ZERO2 : scale2(amount),
                        componentKey, employeeKey, 0));
            } else {
                lines.put(key, new DraftLine(existing.accountCode(), existing.accountName(),
                        existing.debit().add(debit ? scale2(amount) : ZERO2),
                        existing.credit().add(debit ? ZERO2 : scale2(amount)),
                        existing.componentKey(), existing.employeeId(), 0));
            }
        }

        private List<DraftLine> toLines() {
            List<DraftLine> out = new ArrayList<>(lines.size());
            int order = 1;
            for (DraftLine line : lines.values()) {
                out.add(new DraftLine(line.accountCode(), line.accountName(),
                        scale2(line.debit()), scale2(line.credit()),
                        line.componentKey(), line.employeeId(), order++));
            }
            return out;
        }
    }

    private static BigDecimal z(BigDecimal value) {
        return value == null ? ZERO2 : scale2(value);
    }

    private static BigDecimal scale2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static String canonicalKey(String key) {
        String trimmed = blankToNull(key);
        return trimmed == null ? null : trimmed.toUpperCase(Locale.ROOT);
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
