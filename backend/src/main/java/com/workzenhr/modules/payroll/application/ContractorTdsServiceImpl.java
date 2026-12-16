package com.workzenhr.modules.payroll.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.payroll.calculators.Contractor26qExport;
import com.workzenhr.modules.payroll.calculators.FinancialYear;
import com.workzenhr.modules.payroll.domain.ContractorTdsChallan;
import com.workzenhr.modules.payroll.domain.PayrollContractor;
import com.workzenhr.modules.payroll.domain.PayrollContractorPayslip;
import com.workzenhr.modules.payroll.infrastructure.ContractorTdsChallanRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollContractorPayslipRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contractor 26Q challan register + quarterly summary (V30).
 *
 * <p>Rules mirror the salary challan register
 * ({@code TdsChallanServiceImpl}): a challan serial is unique per
 * tenant/FY/quarter among live rows (service 409 + V30 partial unique
 * index backstop), amounts cannot be negative, deletes are soft. The
 * FY/quarter identity is immutable after creation (patch touches only
 * bsr/date/amount/interest/method).</p>
 *
 * <p><b>FY mapping:</b> Indian financial year (Apr–Mar). A payslip's
 * calendar {@code period_year}/{@code period_month} belongs to FY quarter
 * Q1 Apr–Jun, Q2 Jul–Sep, Q3 Oct–Dec (all in the FY-start calendar year)
 * or Q4 Jan–Mar (FY-start + 1) — computed by the existing
 * {@link FinancialYear} calculator ({@code financialYearOf} +
 * {@code currentQuarter}), reused rather than re-derived. Deducted TDS is
 * summed over ALL generated contractor payslips in the quarter (contractor
 * payslips carry no run-status gate in this slice — unlike the salary
 * return, which counts APPROVED/PAID runs only; documented divergence).
 * Deposited = challan principal only; interest is reported separately.
 * Round-3/V3 adds {@link #build26qTextForActor}: a WorkZenHR-shaped text
 * export ({@code Contractor26qExport}) over the same payslip population and
 * challan register — a documented FVU-shaped layout that is explicitly NOT
 * a verified FVU/NSDL file (no validation, no e-filing upload; the salary
 * {@code TdsReturnService} states the same for its side). The export's
 * header totals reconcile to this summary per quarter.</p>
 */
@Service
@Transactional(readOnly = true)
public class ContractorTdsServiceImpl implements ContractorTdsService {

    private static final Pattern FY_LABEL = Pattern.compile("^(\\d{4})-(\\d{2})$");

    private final ContractorTdsChallanRepository challanRepository;
    private final PayrollContractorPayslipRepository payslipRepository;
    /** Contractor-master join for the 26Q export (name/PAN/section); null only on the legacy test constructor. */
    private final PayrollContractorRepository contractorRepository;

    @Autowired
    public ContractorTdsServiceImpl(ContractorTdsChallanRepository challanRepository,
                                    PayrollContractorPayslipRepository payslipRepository,
                                    PayrollContractorRepository contractorRepository) {
        this.challanRepository = challanRepository;
        this.payslipRepository = payslipRepository;
        this.contractorRepository = contractorRepository;
    }

    /** Legacy constructor (pre-V3 wiring/tests): the 26Q export then refuses 501 (no contractor join). */
    public ContractorTdsServiceImpl(ContractorTdsChallanRepository challanRepository,
                                    PayrollContractorPayslipRepository payslipRepository) {
        this(challanRepository, payslipRepository, null);
    }

    @Override
    @Transactional
    public ContractorTdsChallanResponse createChallanForActor(
            String tenantId, String actorEmail, ContractorTdsChallanCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        if (request == null) {
            throw ContractorMapper.invalid("Challan payload is required.");
        }
        String fyLabel = parseFyLabel(request.fyLabel());
        int quarter = requireQuarter(request.quarter());
        String serial = PayrollMapper.trimToNull(request.challanSerial());
        if (serial == null) {
            throw ContractorMapper.invalid("Challan serial is required.");
        }
        if (request.amount() == null) {
            throw ContractorMapper.invalid("Challan amount is required.");
        }
        requireNonNegative(request.amount(), "Challan amount");
        BigDecimal interest = request.interest() == null ? BigDecimal.ZERO : request.interest();
        requireNonNegative(interest, "Interest");
        if (challanRepository
                .findByTenantIdAndFyLabelAndQuarterAndChallanSerialAndDeletedAtIsNull(
                        tenant, fyLabel, quarter, serial)
                .isPresent()) {
            throw ContractorMapper.conflict("This challan serial is already recorded for that quarter.");
        }

        ContractorTdsChallan challan = new ContractorTdsChallan();
        challan.setTenantId(tenant);
        challan.setFyLabel(fyLabel);
        challan.setQuarter(quarter);
        challan.setChallanSerial(serial);
        challan.setBsrCode(PayrollMapper.trimToNull(request.bsrCode()));
        challan.setChallanDate(request.challanDate());
        challan.setAmount(request.amount());
        challan.setInterest(interest);
        challan.setPaymentMethod(PayrollMapper.trimToNull(request.paymentMethod()));
        challan.setCreatedBy(PayrollMapper.trimToNull(actorEmail));
        LocalDateTime now = LocalDateTime.now();
        challan.setCreatedAt(now);
        challan.setUpdatedAt(now);
        return ContractorMapper.contractorChallan(challanRepository.save(challan));
    }

    @Override
    public List<ContractorTdsChallanResponse> listChallansForActor(
            String tenantId, String fyLabel, Integer quarter) {
        String tenant = PayrollMapper.tenant(tenantId);
        String fy = PayrollMapper.trimToNull(fyLabel);
        List<ContractorTdsChallan> rows;
        if (fy == null) {
            if (quarter != null) {
                throw ContractorMapper.invalid("Quarter requires a financial year.");
            }
            rows = challanRepository
                    .findByTenantIdAndDeletedAtIsNullOrderByFyLabelDescQuarterDescChallanDateAsc(tenant);
        } else {
            String label = parseFyLabel(fy);
            rows = quarter == null
                    ? challanRepository
                            .findByTenantIdAndFyLabelAndDeletedAtIsNullOrderByQuarterAscChallanDateAsc(
                                    tenant, label)
                    : challanRepository.findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(
                            tenant, label, requireQuarter(quarter));
        }
        return rows.stream().map(ContractorMapper::contractorChallan).toList();
    }

    @Override
    @Transactional
    public ContractorTdsChallanResponse patchChallanForActor(
            String tenantId, String actorEmail, String challanId, ContractorTdsChallanPatchRequest request) {
        if (request == null) {
            throw ContractorMapper.invalid("Challan payload is required.");
        }
        ContractorTdsChallan challan = find(tenantId, challanId);
        if (request.bsrCode() != null) {
            challan.setBsrCode(PayrollMapper.trimToNull(request.bsrCode()));
        }
        if (request.challanDate() != null) {
            challan.setChallanDate(request.challanDate());
        }
        if (request.amount() != null) {
            requireNonNegative(request.amount(), "Challan amount");
            challan.setAmount(request.amount());
        }
        if (request.interest() != null) {
            requireNonNegative(request.interest(), "Interest");
            challan.setInterest(request.interest());
        }
        if (request.paymentMethod() != null) {
            challan.setPaymentMethod(PayrollMapper.trimToNull(request.paymentMethod()));
        }
        challan.setUpdatedAt(LocalDateTime.now());
        return ContractorMapper.contractorChallan(challanRepository.save(challan));
    }

    @Override
    @Transactional
    public ContractorTdsChallanResponse deleteChallanForActor(
            String tenantId, String actorEmail, String challanId) {
        ContractorTdsChallan challan = find(tenantId, challanId);
        LocalDateTime now = LocalDateTime.now();
        challan.setDeletedAt(now);
        challan.setUpdatedAt(now);
        return ContractorMapper.contractorChallan(challanRepository.save(challan));
    }

    @Override
    public ContractorTdsSummaryResponse getSummaryForActor(String tenantId, String fyLabel) {
        String tenant = PayrollMapper.tenant(tenantId);
        String label = parseFyLabel(fyLabel);
        int startYear = fyStartYear(label);

        List<ContractorTdsSummaryResponse.QuarterSummary> quarters = new ArrayList<>(4);
        BigDecimal totalDeducted = BigDecimal.ZERO;
        BigDecimal totalDeposited = BigDecimal.ZERO;
        BigDecimal totalInterest = BigDecimal.ZERO;
        BigDecimal totalUnmatched = BigDecimal.ZERO;
        for (int quarter = 1; quarter <= 4; quarter++) {
            int year = quarter == 4 ? startYear + 1 : startYear;
            List<Integer> months = monthsOfQuarter(quarter);
            assertQuarterMapping(label, year, months, quarter);
            BigDecimal deducted = BigDecimal.ZERO;
            for (PayrollContractorPayslip payslip : payslipRepository
                    .findByTenantIdAndPeriodYearAndPeriodMonthIn(tenant, year, months)) {
                deducted = deducted.add(PayrollMapper.zeroIfNull(payslip.getTds()));
            }
            BigDecimal deposited = BigDecimal.ZERO;
            BigDecimal interest = BigDecimal.ZERO;
            List<ContractorTdsChallan> challans = challanRepository
                    .findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(tenant, label, quarter);
            for (ContractorTdsChallan challan : challans) {
                deposited = deposited.add(PayrollMapper.zeroIfNull(challan.getAmount()));
                interest = interest.add(PayrollMapper.zeroIfNull(challan.getInterest()));
            }
            // Unmatched = principal deposited above what was deducted in the
            // same quarter (0 when deposited <= deducted — then the shortfall
            // shows as a positive difference instead).
            BigDecimal unmatched = deposited.compareTo(deducted) > 0
                    ? deposited.subtract(deducted) : BigDecimal.ZERO;
            quarters.add(new ContractorTdsSummaryResponse.QuarterSummary(
                    quarter, deducted, deposited, interest,
                    deducted.subtract(deposited), challans.size(), unmatched));
            totalDeducted = totalDeducted.add(deducted);
            totalDeposited = totalDeposited.add(deposited);
            totalInterest = totalInterest.add(interest);
            totalUnmatched = totalUnmatched.add(unmatched);
        }
        return new ContractorTdsSummaryResponse(
                label, List.copyOf(quarters),
                totalDeducted, totalDeposited, totalInterest,
                totalDeducted.subtract(totalDeposited), totalUnmatched);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Population mirrors the summary exactly (every generated payslip in
     * the calendar bucket of the FY quarter — including zero-TDS rows —
     * plus the quarter's live challans), so the export header totals equal
     * the summary's per-quarter figures. Contractor identity (name/PAN/
     * section) is joined tenant-scoped from the master; a payslip whose
     * contractor row resolves to nothing still exports its money with blank
     * identity fields rather than silently dropping TDS from a filing
     * workpaper. Rates/names are the snapshots on the payslip/master as
     * stored today — no FVU validation is attempted (see
     * {@code Contractor26qExport} javadoc).</p>
     */
    @Override
    public String build26qTextForActor(String tenantId, String fyLabel, Integer quarter) {
        String tenant = PayrollMapper.tenant(tenantId);
        String label = parseFyLabel(fyLabel);
        int resolvedQuarter = requireQuarter(quarter);
        if (contractorRepository == null) {
            throw notWired("Contractor 26Q export");
        }
        int startYear = fyStartYear(label);
        int year = resolvedQuarter == 4 ? startYear + 1 : startYear;
        List<Integer> months = monthsOfQuarter(resolvedQuarter);
        assertQuarterMapping(label, year, months, resolvedQuarter);

        List<PayrollContractorPayslip> payslips = payslipRepository
                .findByTenantIdAndPeriodYearAndPeriodMonthIn(tenant, year, months);
        Map<String, PayrollContractor> contractorsById = new HashMap<>();
        List<Contractor26qExport.DeducteeRow> deductees = new ArrayList<>(payslips.size());
        for (PayrollContractorPayslip payslip : payslips) {
            PayrollContractor contractor = resolveContractor(tenant, payslip.getContractorId(), contractorsById);
            deductees.add(new Contractor26qExport.DeducteeRow(
                    contractor == null ? null : contractor.getName(),
                    contractor == null ? null : contractor.getPan(),
                    contractor == null ? null : contractor.getTdsSection(),
                    payslip.getGross(), payslip.getTds(), payslip.getTdsRateApplied(),
                    payslip.getPeriodYear(), payslip.getPeriodMonth()));
        }

        List<Contractor26qExport.ChallanRow> challans = new ArrayList<>();
        for (ContractorTdsChallan challan : challanRepository
                .findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(tenant, label, resolvedQuarter)) {
            challans.add(new Contractor26qExport.ChallanRow(
                    challan.getBsrCode(), challan.getChallanSerial(), challan.getChallanDate(),
                    challan.getAmount(), challan.getInterest()));
        }
        return Contractor26qExport.build(label, resolvedQuarter, deductees, challans);
    }

    /** Memoised tenant-scoped contractor lookup for the export join (missing id → null facts, money kept). */
    private PayrollContractor resolveContractor(String tenant, String contractorId,
                                                  Map<String, PayrollContractor> cache) {
        if (contractorId == null) {
            return null;
        }
        if (!cache.containsKey(contractorId)) {
            cache.put(contractorId, contractorRepository
                    .findByTenantIdAndId(tenant, contractorId).orElse(null));
        }
        return cache.get(contractorId);
    }

    /** Legacy-wiring refusal (501) for the export when the contractor bean was not injected. */
    private static BusinessException notWired(String feature) {
        return new BusinessException(ErrorCodes.INTERNAL_ERROR, 501,
                feature + " is not wired in this deployment.");
    }

    /**
     * Cross-checks a calendar→FY bucket against the shared {@link FinancialYear}
     * calculator (the mapping the summary/export promise): every queried month
     * must belong to this FY label + quarter.
     */
    private static void assertQuarterMapping(String label, int year, List<Integer> months, int quarter) {
        for (int month : months) {
            if (!label.equals(FinancialYear.financialYearOf(year, month))
                    || FinancialYear.currentQuarter(LocalDate.of(year, month, 1)) != quarter) {
                throw new IllegalStateException(
                        "FY quarter mapping inconsistent for " + year + "-" + month);
            }
        }
    }

    private ContractorTdsChallan find(String tenantId, String challanId) {
        return challanRepository.findByTenantIdAndIdAndDeletedAtIsNull(
                        PayrollMapper.tenant(tenantId), challanId)
                .orElseThrow(() -> PayrollMapper.notFound("Contractor TDS challan"));
    }

    /** Validates + normalizes an FY label ({@code 2026-27}); end year must follow start. */
    static String parseFyLabel(String raw) {
        String value = PayrollMapper.trimToNull(raw);
        if (value == null) {
            throw ContractorMapper.invalid("Financial year is required (e.g. 2026-27).");
        }
        var matcher = FY_LABEL.matcher(value);
        if (!matcher.matches()) {
            throw ContractorMapper.invalid("Financial year must look like 2026-27.");
        }
        int start = Integer.parseInt(matcher.group(1));
        String expectedEnd = String.format(Locale.ROOT, "%02d", (start + 1) % 100);
        if (!expectedEnd.equals(matcher.group(2))) {
            throw ContractorMapper.invalid(
                    "Financial year end must be the year after the start (e.g. 2026-27).");
        }
        return value;
    }

    /** FY-start calendar year of a validated label ({@code 2026-27} → 2026). */
    static int fyStartYear(String fyLabel) {
        return Integer.parseInt(parseFyLabel(fyLabel).substring(0, 4));
    }

    /** Calendar months of an FY quarter (before the Q4 year shift). */
    static List<Integer> monthsOfQuarter(int quarter) {
        return switch (quarter) {
            case 1 -> List.of(4, 5, 6);
            case 2 -> List.of(7, 8, 9);
            case 3 -> List.of(10, 11, 12);
            case 4 -> List.of(1, 2, 3);
            default -> throw ContractorMapper.invalid("Quarter must be 1..4.");
        };
    }

    private static int requireQuarter(Integer quarter) {
        if (quarter == null || quarter < 1 || quarter > 4) {
            throw ContractorMapper.invalid("Quarter must be 1..4.");
        }
        return quarter;
    }

    private static void requireNonNegative(BigDecimal value, String label) {
        if (value != null && value.signum() < 0) {
            throw ContractorMapper.invalid(label + " cannot be negative.");
        }
    }
}
