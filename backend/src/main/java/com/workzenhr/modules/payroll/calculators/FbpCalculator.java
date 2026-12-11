package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure Flexible Benefit Plan (FBP) calculator — Java-first, no TS port: FBP
 * is new surface (Zoho gap Y4), so this defines the arithmetic instead of
 * porting it. Zoho model (gap report section 3 + Y4): the employee
 * distributes a CTC basket across heads (HRA/LTA/conveyance/fuel/driver…)
 * within preset per-head limits; a head may be restrict-override (take the
 * full limit or nothing); whatever is not allocated falls to a taxable
 * other-allowance head. This calculator is the single definition of those
 * rules for both the write path (strict {@link #validateAllocations}) and
 * the deferred computeRun hook (clamping {@link #compute}).
 *
 * <p><b>Inputs.</b> Plan heads with limits ({@link PlanComponent}: component
 * id/key plus the salary component's {@code category}/{@code isTaxable}
 * flags, limit — {@code null} = no cap — and restrict-override), the
 * employee's chosen full-month amounts ({@link Allocation}), the period
 * working/paid days, and the monthly basket total available to distribute
 * ({@code null} = unknown, residual then reads 0). No DB, no tenant: the
 * service assembles these records from {@code fbp_plan_component} +
 * {@code payroll_salary_components} + {@code employee_fbp_allocation} rows.</p>
 *
 * <p><b>Effective amount.</b> Allocated clamped to the head's limit:
 * {@code effective = limit == null ? allocated : min(allocated, limit)}
 * (non-restrict heads). Proration mirrors the engine exactly
 * ({@link PayrollEngineEarnings}): {@code prorated = round(effective ×
 * paidDays/workingDays)} with whole-rupee {@link PayrollEngineShared#round}
 * applied per line; totals are sums of the already-rounded lines. Days are
 * validated fail-loud ({@code workingDays >= 1},
 * {@code 0 <= paidDays <= workingDays} — the {@link ArrearsCalculator}
 * precedent), never clamped-and-guessed.</p>
 *
 * <p><b>Restrict-override.</b> A restrict head accepts exactly two choices:
 * 0 (excluded) or the full monthly limit (the max). Any other amount is a
 * violation and both entry points reject it ({@link IllegalArgumentException}).
 * A restrict head without a positive limit is a broken plan definition and
 * is rejected by {@link #validatePlanComponents} (the V20 CHECK pins the
 * same rule at the DB).</p>
 *
 * <p><b>Two clamp postures, deliberately different.</b> Write-time
 * ({@link #validateAllocations}, used by the allocation service) is strict:
 * over-limit on any head — restrict or not — is rejected 400, because an
 * employee submission must never be silently clamped into a different
 * choice than the one they made. Compute-time ({@link #compute}, the
 * deferred computeRun hook) clamps a plain over-limit allocation to the
 * limit (a plan limit lowered after the allocation was stored must not
 * overpay the exempt amount), merges duplicate allocation rows by summing
 * ({@link ArrearsCalculator} merge precedent), but still rejects
 * restrict-override violations and allocations for components that are not
 * in the plan — the assembler fails those loudly (400), exactly like a
 * template line referencing a missing component, rather than paying a
 * wrong amount quietly.</p>
 *
 * <p><b>Exempt/taxable rule (precise).</b> A line's effective amount is
 * tax-exempt iff its salary component's {@code category} is
 * {@code REIMBURSEMENT} (case-insensitive), capped at the head's limit by
 * the clamp above. {@code category} governs; the component's
 * {@code isTaxable} flag is carried onto the {@link Line} for payslip
 * metadata but does <b>not</b> widen or narrow FBP exemption: an
 * {@code EARNING} head stays taxable here even when {@code isTaxable} is
 * false (its relief, if any — e.g. old-regime HRA exemption in
 * {@link PayrollEngineTds} — is the engine's existing computation, not
 * FBP's), and a {@code REIMBURSEMENT} head is exempt even when mis-flagged
 * {@code isTaxable = true} (a config-hygiene wart the service does not
 * invent a fix for; tenant admins should flag reimbursement components
 * non-taxable). {@code BENEFIT} and every other category are taxable for
 * FBP purposes. Verified current engine state: {@code REIMBURSEMENT} lines
 * are a no-op in {@link PayrollEngineEarnings} (they never enter gross),
 * and {@code isTaxable} is carried but never read by the engine — so today
 * the exemption mainly matters as the amount the deferred wiring must keep
 * out of the TDS gross annualisation (see the hook note on
 * {@link #compute}).</p>
 *
 * <p><b>Residual-to-other-allowance.</b>
 * {@code residual = max(0, basket − totalEffective)} on full-month amounts
 * (0 when the basket is unknown/null or allocations exceed it);
 * {@code proratedResidual = round(residual × paidDays/workingDays)} is the
 * amount the wiring adds to the employee's residual (other-allowance)
 * template line <i>before</i> the engine prorates — never added after
 * proration. The {@link Line} list covers every plan head in plan order
 * (unallocated heads read 0) so the assembler can override template lines
 * exhaustively.</p>
 *
 * <p><b>Deferred computeRun hook (documented, not wired here).</b> In
 * {@code PayrollRunComputeAssembler.prepareEmployee}, after
 * {@code SalaryComponents.componentLinesFromTemplate(...)} has evaluated the
 * employee's template lines and before {@code input.withComponents(...)} /
 * loan allocation: load the employee's FY allocations + the active plan's
 * heads, build these records, and call {@link #compute} with the
 * already-resolved per-employee {@code workingDays}/{@code paidDays}.
 * Override each evaluated {@code PayrollComponentLine} whose component is a
 * plan head with {@code Line.effectiveMonthly} — the <b>full-month</b>
 * amount, because {@code PayrollComponentLine.amount} is full-month and
 * the engine prorates it (substituting {@code proratedMonthly} would
 * prorate twice). Match template lines by component key (unique per tenant
 * among live components) unless/until {@code TemplateComponentLineLike}
 * grows a component-id field. Add {@code residualMonthly} (full-month) to
 * the designated residual line before handing lines to the engine. Feed
 * {@code totalProratedExemptMonthly} to TDS as a new exempt-annual input
 * (none exists on {@code TaxProfileInput}/{@code ComputeTdsInput} today);
 * whether REIMBURSEMENT heads are then paid inside gross-as-EARNING or
 * outside-gross-but-in-net is the integrator's engine decision — this
 * calculator deliberately outputs both exempt and taxable totals so either
 * route can consume it. Basket source is likewise the integrator's call
 * (structure CTC or the template's BALANCE_OF_CTC line); {@code null}
 * residual-0 is this calculator's safe answer until then.</p>
 */
public final class FbpCalculator {

    /** Salary-component category whose FBP allocations are tax-exempt (up to the head limit). */
    public static final String CATEGORY_REIMBURSEMENT = "REIMBURSEMENT";

    private FbpCalculator() {
    }

    /**
     * One plan head as the calculator sees it: the salary component's id/key
     * and tax flags snapshot at assembly time, plus the plan's limit
     * ({@code null} = uncapped) and restrict-override flag.
     */
    public record PlanComponent(
            String componentId,
            String componentKey,
            String category,
            boolean taxable,
            BigDecimal monthlyLimit,
            boolean restrictOverride) {
    }

    /** One employee choice: the full-month amount chosen for a plan head. */
    public record Allocation(String componentId, BigDecimal monthlyAmount) {
    }

    /**
     * One computed head line. {@code allocatedMonthly} is the employee's raw
     * choice (duplicates merged), {@code effectiveMonthly} the clamped
     * full-month amount the payslip line must carry, {@code proratedMonthly}
     * what the engine will produce from it this period;
     * {@code exempt} follows the category rule in the class javadoc.
     */
    public record Line(
            String componentId,
            String componentKey,
            String category,
            boolean taxable,
            boolean exempt,
            BigDecimal allocatedMonthly,
            BigDecimal effectiveMonthly,
            BigDecimal proratedMonthly) {
    }

    /**
     * Basket totals. Full-month amounts are exact (unrounded sums of the
     * clamped choices); prorated amounts are sums of per-line whole-rupee
     * roundings, matching the engine. {@code basketMonthly} echoes the
     * clamped input basket (0 when unknown).
     */
    public record Result(
            List<Line> lines,
            BigDecimal totalAllocatedMonthly,
            BigDecimal totalEffectiveMonthly,
            BigDecimal totalProratedMonthly,
            BigDecimal totalExemptMonthly,
            BigDecimal totalProratedExemptMonthly,
            BigDecimal totalTaxableMonthly,
            BigDecimal totalProratedTaxableMonthly,
            BigDecimal basketMonthly,
            BigDecimal residualMonthly,
            BigDecimal proratedResidualMonthly) {

        public Result {
            lines = lines == null ? List.of() : List.copyOf(lines);
        }
    }

    /** The exemption rule, isolated so services/tests share one definition. */
    public static boolean isExempt(String category) {
        return category != null && CATEGORY_REIMBURSEMENT.equalsIgnoreCase(category.trim());
    }

    /**
     * Computes effective/prorated amounts for one employee period.
     * Plain over-limit choices clamp to the head limit; restrict-override
     * violations, unknown components, negative amounts and invalid day
     * ranges throw {@link IllegalArgumentException} (fail loud — see class
     * javadoc for the two postures).
     */
    public static Result compute(List<PlanComponent> plan, List<Allocation> allocations,
                                 int workingDays, BigDecimal paidDays, BigDecimal basketMonthly) {
        List<PlanComponent> heads = plan == null ? List.of() : plan;
        validatePlanComponents(heads);
        BigDecimal ratio = ratioFor(workingDays, paidDays);
        Map<String, BigDecimal> allocatedByComponent = mergedAllocations(allocations);

        Map<String, PlanComponent> planById = new LinkedHashMap<>();
        for (PlanComponent head : heads) {
            planById.put(head.componentId(), head);
        }
        for (String componentId : allocatedByComponent.keySet()) {
            if (!planById.containsKey(componentId)) {
                throw new IllegalArgumentException("FBP allocation references component " + componentId
                        + " which is not part of the plan; refusing to compute an orphan allocation.");
            }
        }

        List<Line> lines = new ArrayList<>(heads.size());
        BigDecimal totalAllocated = BigDecimal.ZERO;
        BigDecimal totalEffective = BigDecimal.ZERO;
        BigDecimal totalProrated = BigDecimal.ZERO;
        BigDecimal totalExempt = BigDecimal.ZERO;
        BigDecimal totalProratedExempt = BigDecimal.ZERO;
        BigDecimal totalTaxable = BigDecimal.ZERO;
        BigDecimal totalProratedTaxable = BigDecimal.ZERO;
        for (PlanComponent head : heads) {
            BigDecimal allocated = allocatedByComponent.getOrDefault(head.componentId(), BigDecimal.ZERO);
            if (head.restrictOverride()) {
                requireRestrictChoice(head, allocated);
            }
            BigDecimal effective = head.monthlyLimit() == null
                    ? allocated
                    : allocated.min(head.monthlyLimit());
            BigDecimal prorated = PayrollEngineShared.round(effective.multiply(ratio));
            boolean exempt = isExempt(head.category());
            lines.add(new Line(head.componentId(), head.componentKey(), head.category(),
                    head.taxable(), exempt, allocated, effective, prorated));
            totalAllocated = totalAllocated.add(allocated);
            totalEffective = totalEffective.add(effective);
            totalProrated = totalProrated.add(prorated);
            if (exempt) {
                totalExempt = totalExempt.add(effective);
                totalProratedExempt = totalProratedExempt.add(prorated);
            } else {
                totalTaxable = totalTaxable.add(effective);
                totalProratedTaxable = totalProratedTaxable.add(prorated);
            }
        }

        BigDecimal basket = basketMonthly == null ? BigDecimal.ZERO : PayrollEngineShared.nonNeg(basketMonthly);
        BigDecimal residual = basketMonthly == null
                ? BigDecimal.ZERO
                : PayrollEngineShared.maxZero(basket.subtract(totalEffective));
        BigDecimal proratedResidual = PayrollEngineShared.round(residual.multiply(ratio));
        return new Result(lines, totalAllocated, totalEffective, totalProrated,
                totalExempt, totalProratedExempt, totalTaxable, totalProratedTaxable,
                basket, residual, proratedResidual);
    }

    /**
     * Strict write-time validation of one choice against one head (the
     * service maps the exception to 400): amount present and non-negative,
     * within the head limit, and — for restrict heads — exactly 0 or the
     * full limit.
     */
    public static void validateAllocation(PlanComponent head, Allocation allocation) {
        require(head != null, "FBP plan component must not be null.");
        require(allocation != null, "FBP allocation must not be null.");
        require(allocation.componentId() != null && !allocation.componentId().isBlank(),
                "FBP allocation component is required.");
        BigDecimal amount = allocation.monthlyAmount();
        require(amount != null,
                "FBP allocation amount is required for component " + label(head) + ".");
        require(amount.signum() >= 0,
                "FBP allocation amount cannot be negative for component " + label(head) + ".");
        if (head.restrictOverride()) {
            requireRestrictChoice(head, amount);
            return;
        }
        if (head.monthlyLimit() != null && amount.compareTo(head.monthlyLimit()) > 0) {
            throw new IllegalArgumentException("FBP allocation " + amount + " exceeds the monthly limit "
                    + head.monthlyLimit() + " for component " + label(head) + ".");
        }
    }

    /**
     * Strict write-time validation of a whole choice set against a plan:
     * every allocated component must be a plan head, no component allocated
     * twice, and each choice must pass {@link #validateAllocation}.
     */
    public static void validateAllocations(List<PlanComponent> plan, List<Allocation> allocations) {
        List<PlanComponent> heads = plan == null ? List.of() : plan;
        validatePlanComponents(heads);
        Map<String, PlanComponent> planById = new LinkedHashMap<>();
        for (PlanComponent head : heads) {
            planById.put(head.componentId(), head);
        }
        if (allocations == null) {
            return;
        }
        Map<String, BigDecimal> seen = new LinkedHashMap<>();
        for (Allocation allocation : allocations) {
            if (allocation == null) {
                continue;
            }
            require(allocation.componentId() != null && !allocation.componentId().isBlank(),
                    "FBP allocation component is required.");
            PlanComponent head = planById.get(allocation.componentId());
            require(head != null, "FBP allocation references component " + allocation.componentId()
                    + " which is not part of the plan.");
            require(seen.putIfAbsent(allocation.componentId(), BigDecimal.ONE) == null,
                    "Duplicate FBP allocation for component " + label(head) + ".");
            validateAllocation(head, allocation);
        }
    }

    /**
     * Plan-definition validation shared by both entry points: component ids
     * present and unique, limits non-negative, restrict-override only with a
     * positive limit (there must be a max to take).
     */
    public static void validatePlanComponents(List<PlanComponent> plan) {
        if (plan == null) {
            return;
        }
        Map<String, PlanComponent> seen = new LinkedHashMap<>();
        for (PlanComponent head : plan) {
            if (head == null) {
                continue;
            }
            require(head.componentId() != null && !head.componentId().isBlank(),
                    "FBP plan component id is required.");
            require(head.monthlyLimit() == null || head.monthlyLimit().signum() >= 0,
                    "FBP monthly limit cannot be negative for component " + label(head) + ".");
            if (head.restrictOverride()) {
                require(head.monthlyLimit() != null && head.monthlyLimit().signum() > 0,
                        "FBP restrict-override component " + label(head)
                                + " requires a positive monthly limit (the amount to take in full).");
            }
            require(seen.putIfAbsent(head.componentId(), head) == null,
                    "Duplicate FBP plan component " + label(head) + ".");
        }
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private static void requireRestrictChoice(PlanComponent head, BigDecimal amount) {
        boolean zero = amount.compareTo(BigDecimal.ZERO) == 0;
        boolean full = head.monthlyLimit() != null && amount.compareTo(head.monthlyLimit()) == 0;
        if (!zero && !full) {
            throw new IllegalArgumentException("FBP restrict-override component " + label(head)
                    + " allows only 0 or the full limit " + head.monthlyLimit()
                    + " but the allocation is " + amount + ".");
        }
    }

    /** Sums duplicate allocation rows per component (compute posture); rejects null/negative amounts. */
    private static Map<String, BigDecimal> mergedAllocations(List<Allocation> allocations) {
        Map<String, BigDecimal> merged = new LinkedHashMap<>();
        if (allocations == null) {
            return merged;
        }
        for (Allocation allocation : allocations) {
            if (allocation == null) {
                continue;
            }
            require(allocation.componentId() != null && !allocation.componentId().isBlank(),
                    "FBP allocation component is required.");
            require(allocation.monthlyAmount() != null,
                    "FBP allocation amount is required for component " + allocation.componentId() + ".");
            require(allocation.monthlyAmount().signum() >= 0,
                    "FBP allocation amount cannot be negative for component " + allocation.componentId() + ".");
            merged.merge(allocation.componentId(), allocation.monthlyAmount(), BigDecimal::add);
        }
        return merged;
    }

    private static BigDecimal ratioFor(int workingDays, BigDecimal paidDays) {
        require(workingDays >= 1, "Working days must be >= 1 for FBP proration but was " + workingDays + ".");
        require(paidDays != null, "Paid days must not be null for FBP proration.");
        require(paidDays.signum() >= 0 && paidDays.compareTo(BigDecimal.valueOf(workingDays)) <= 0,
                "Paid days must be between 0 and the working days (" + workingDays + ") but was " + paidDays + ".");
        return paidDays.divide(BigDecimal.valueOf(workingDays), MathContext.DECIMAL128);
    }

    private static String label(PlanComponent head) {
        String key = head.componentKey();
        return key != null && !key.isBlank() ? key + " (" + head.componentId() + ")" : String.valueOf(head.componentId());
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
