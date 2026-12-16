package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.calculators.LoanCalculator;
import com.workzenhr.modules.payroll.calculators.LoanScheduleInput;
import com.workzenhr.modules.payroll.calculators.LoanScheduleRow;
import com.workzenhr.modules.payroll.domain.EmployeeLoan;
import com.workzenhr.modules.payroll.domain.LoanInstallment;
import com.workzenhr.modules.payroll.infrastructure.EmployeeLoanRepository;
import com.workzenhr.modules.payroll.infrastructure.LoanInstallmentRepository;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Implementation of {@link LoanService} — port of the employee loan service.
 *
 * <p>Rules mirrored: a loan starts PENDING with {@code outstandingPrincipal ==
 * principal} and an EMI from {@link LoanCalculator#computeEmi} when the request
 * omits one; approving it materialises the amortisation schedule from
 * {@link LoanCalculator#buildLoanSchedule} (one PENDING installment per month
 * from the start date, EMI override honoured; refused when the generated
 * schedule is empty); cancelling closes it without a schedule; settling reduces
 * the outstanding principal, retires PENDING installments oldest-first against
 * the settled amount, and closes the loan once nothing is left. Recovered
 * amount/counts are derived from the installments
 * (RECOVERED/PENDING), never stored twice.
 *
 * <p>Task 13 (audit §7b H3): every response is enriched with the employee's
 * name/code from ONE {@code profilesById} batch per call (page-distinct for
 * lists, single-id for detail/create/approve/cancel/settle). The detail
 * wrapper {@code {loan, installments}} is unchanged — the FE unwraps it at
 * its fetch boundary.
 */
@Service
@Transactional(readOnly = true)
public class LoanServiceImpl implements LoanService {

    private static final String PENDING = "PENDING";
    private static final String APPROVED = "APPROVED";
    private static final String CANCELLED = "CANCELLED";
    private static final String CLOSED = "CLOSED";

    private final EmployeeLoanRepository loanRepository;
    private final LoanInstallmentRepository installmentRepository;
    private final EmployeePayrollProfilePort profilePort;

    @Autowired
    public LoanServiceImpl(EmployeeLoanRepository loanRepository,
                           LoanInstallmentRepository installmentRepository,
                           EmployeePayrollProfilePort profilePort) {
        this.loanRepository = loanRepository;
        this.installmentRepository = installmentRepository;
        this.profilePort = profilePort;
    }

    /**
     * Legacy constructor (Task 13): no profile port — enrichment degrades to
     * null name/code. Kept so pre-existing test constructions compile;
     * Spring uses the {@code @Autowired} constructor above.
     */
    public LoanServiceImpl(EmployeeLoanRepository loanRepository,
                           LoanInstallmentRepository installmentRepository) {
        this(loanRepository, installmentRepository, null);
    }

    @Override
    public PageResponse<EmployeeLoanResponse> listEmployeeLoans(String tenantId, String status,
                                                                String employeeId, Integer page, Integer pageSize) {
        String tenant = PayrollMapper.tenant(tenantId);
        int pageNumber = PayrollMapper.page(page);
        Pageable pageable = PageRequest.of(pageNumber - 1, PayrollMapper.pageSize(pageSize));
        Page<EmployeeLoan> found;
        if (employeeId != null && !employeeId.isBlank()) {
            found = loanRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(tenant, employeeId, pageable);
        } else if (status != null && !status.isBlank()) {
            found = loanRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(tenant, status, pageable);
        } else {
            found = loanRepository.findByTenantIdOrderByCreatedAtDesc(tenant, pageable);
        }
        // Task 13 (audit §7b H3): ONE batch profile lookup over the page's
        // distinct employees stamps employeeName/employeeCode (null-safe).
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = profilesById(tenant,
                found.getContent().stream().map(EmployeeLoan::getEmployeeId)
                        .filter(Objects::nonNull).distinct().toList());
        List<EmployeeLoanResponse> items = found.getContent().stream()
                .map(loan -> PayrollMapper.loan(loan, installments(tenant, loan.getId()),
                        profiles.get(loan.getEmployeeId())))
                .toList();
        return new PageResponse<>(items, pageNumber, pageable.getPageSize(), found.getTotalElements());
    }

    @Override
    public EmployeeLoanDetailResponse getEmployeeLoan(String tenantId, String loanId) {
        String tenant = PayrollMapper.tenant(tenantId);
        EmployeeLoan loan = find(tenant, loanId);
        List<LoanInstallment> installments = installments(tenant, loanId);
        return new EmployeeLoanDetailResponse(
                PayrollMapper.loan(loan, installments, profileFor(tenant, loan.getEmployeeId())),
                installments.stream().map(PayrollMapper::installment).toList());
    }

    @Override
    @Transactional
    public EmployeeLoanResponse createEmployeeLoan(String tenantId, String actorEmail,
                                                   String callerEmployeeId, LoanCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        // Ownership: a non-null caller employee is the self-service actor and
        // may only file for themselves; a null caller is a privileged caller
        // (payroll:approve, decided in the controller) who may name anyone.
        String employeeId = resolveTargetEmployee(callerEmployeeId,
                PayrollMapper.trimToNull(request.employeeId()));
        if (employeeId == null) {
            throw PayrollMapper.invalid("Employee is required.");
        }
        if (request.principal() == null || request.principal().signum() <= 0) {
            throw PayrollMapper.invalid("Principal must be greater than zero.");
        }
        int tenure = request.tenureMonths() == null ? 0 : request.tenureMonths();
        if (tenure < 1) {
            throw PayrollMapper.invalid("Tenure must be at least one month.");
        }
        BigDecimal emi = request.emiAmount() != null
                ? request.emiAmount()
                : LoanCalculator.computeEmi(request.principal(), request.interestRate(), tenure);

        EmployeeLoan loan = new EmployeeLoan();
        loan.setTenantId(tenant);
        loan.setEmployeeId(employeeId);
        loan.setKind(PayrollMapper.trimToNull(request.kind()) == null ? "ADVANCE" : request.kind());
        loan.setPrincipal(request.principal());
        loan.setInterestRate(request.interestRate());
        loan.setEmiAmount(emi);
        loan.setTenureMonths(tenure);
        loan.setStartDate(request.startDate() == null ? com.workzenhr.platform.tenant.TenantDates.today(tenant) : request.startDate());
        loan.setOutstandingPrincipal(request.principal());
        loan.setStatus(PENDING);
        loan.setReason(PayrollMapper.trimToNull(request.reason()));
        loan.setCreatedByEmail(PayrollMapper.trimToNull(actorEmail));
        EmployeeLoan saved = loanRepository.save(loan);
        return PayrollMapper.loan(saved, List.of(), profileFor(tenant, saved.getEmployeeId()));
    }

    @Override
    @Transactional
    public EmployeeLoanResponse approveEmployeeLoan(String tenantId, String actorEmail, String loanId) {
        String tenant = PayrollMapper.tenant(tenantId);
        EmployeeLoan loan = find(tenant, loanId);
        if (!PENDING.equals(loan.getStatus())) {
            throw PayrollMapper.conflict("Only a pending loan can be approved.");
        }
        LocalDate start = loan.getStartDate() == null ? com.workzenhr.platform.tenant.TenantDates.today(tenant) : loan.getStartDate();
        List<LoanScheduleRow> schedule = LoanCalculator.buildLoanSchedule(new LoanScheduleInput(
                loan.getPrincipal(), loan.getInterestRate(),
                loan.getTenureMonths() == null ? 1 : loan.getTenureMonths(),
                start.getYear(), start.getMonthValue(), loan.getEmiAmount()));
        // Task 9: an EMI that cannot cover the first month's interest (or any
        // other invalid term) yields an empty schedule — refuse approval before
        // stamping APPROVED or persisting anything, instead of leaving an
        // APPROVED loan with a balance nobody can ever recover.
        if (schedule.isEmpty()) {
            throw PayrollMapper.invalid("Loan schedule could not be generated for this loan "
                    + "(the EMI does not cover the first month's interest); "
                    + "correct the EMI, interest rate or tenure and try again.");
        }
        loan.setStatus(APPROVED);
        loan.setApprovedByEmail(PayrollMapper.trimToNull(actorEmail));
        loan.setApprovedAt(LocalDateTime.now());
        loanRepository.save(loan);
        for (LoanScheduleRow row : schedule) {
            LoanInstallment installment = new LoanInstallment();
            installment.setTenantId(tenant);
            installment.setLoanId(loan.getId());
            installment.setPeriodMonth(row.periodMonth());
            installment.setPeriodYear(row.periodYear());
            installment.setPrincipalPortion(row.principalPortion());
            installment.setInterestPortion(row.interestPortion());
            installment.setAmount(row.amount());
            installment.setStatus(PENDING);
            installmentRepository.save(installment);
        }
        return PayrollMapper.loan(loan, installments(tenant, loan.getId()),
                profileFor(tenant, loan.getEmployeeId()));
    }

    @Override
    @Transactional
    public EmployeeLoanResponse cancelEmployeeLoan(String tenantId, String actorEmail,
                                                   String callerEmployeeId, String loanId) {
        String tenant = PayrollMapper.tenant(tenantId);
        EmployeeLoan loan = find(tenant, loanId);
        requireOwnership(loan, callerEmployeeId);
        if (CLOSED.equals(loan.getStatus()) || CANCELLED.equals(loan.getStatus())) {
            throw PayrollMapper.conflict("This loan is already closed.");
        }
        loan.setStatus(CANCELLED);
        loan.setClosedAt(LocalDateTime.now());
        loanRepository.save(loan);
        return PayrollMapper.loan(loan, installments(tenant, loan.getId()),
                profileFor(tenant, loan.getEmployeeId()));
    }

    @Override
    @Transactional
    public EmployeeLoanResponse settleEmployeeLoan(String tenantId, String actorEmail, String loanId,
                                                   LoanSettleRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        EmployeeLoan loan = find(tenant, loanId);
        if (!APPROVED.equals(loan.getStatus())) {
            throw PayrollMapper.conflict("Only an approved loan can be settled.");
        }
        BigDecimal recovered = PayrollMapper.zeroIfNull(request.recoveredAmount());
        if (recovered.signum() < 0) {
            throw PayrollMapper.invalid("Recovered amount cannot be negative.");
        }
        retirePendingInstallments(tenant, loan.getId(), recovered);
        BigDecimal outstanding = PayrollMapper.zeroIfNull(loan.getOutstandingPrincipal()).subtract(recovered);
        if (outstanding.signum() <= 0) {
            loan.setOutstandingPrincipal(BigDecimal.ZERO);
            loan.setStatus(CLOSED);
            loan.setClosedAt(LocalDateTime.now());
        } else {
            loan.setOutstandingPrincipal(outstanding);
        }
        loanRepository.save(loan);
        return PayrollMapper.loan(loan, installments(tenant, loan.getId()),
                profileFor(tenant, loan.getEmployeeId()));
    }

    /**
     * Task 9: a settle amount is applied to PENDING installments oldest-first,
     * against principal only (the settle amount already reduces
     * outstandingPrincipal 1:1 above, and payroll likewise deducts
     * principalPortion from outstanding). Installments whose principal the
     * amount fully covers are deleted; a partial remainder reduces the next
     * installment's principalPortion (and its amount by the same sum, interest
     * portion untouched). This keeps the load-bearing invariant
     * "sum(PENDING principalPortions) == outstandingPrincipal" true after a
     * settle, so payroll cannot later recover money the employee already paid
     * directly. Rows are deleted rather than marked RECOVERED: RECOVERED is the
     * payroll-recovery terminal status (payrollRunId/recoveredAt are set then,
     * and PayrollMapper sums RECOVERED amounts into recoveredAmount, which a
     * direct settle must not inflate with interest never collected this way) —
     * the module deletes superseded derived financial rows the same way
     * (payslips on recalculate, arrears/contractor lines on recalculate/reverse).
     * A settle covering the whole outstanding therefore retires every PENDING
     * row and the subsequent close leaves no PENDING rows on a CLOSED loan.
     */
    private void retirePendingInstallments(String tenant, String loanId, BigDecimal recovered) {
        if (recovered.signum() <= 0) {
            return;
        }
        BigDecimal remaining = recovered;
        List<LoanInstallment> fullyCovered = new ArrayList<>();
        for (LoanInstallment installment : installments(tenant, loanId)) {
            if (remaining.signum() <= 0) {
                break;
            }
            if (!PENDING.equals(installment.getStatus())) {
                continue;
            }
            BigDecimal principalPortion = PayrollMapper.zeroIfNull(installment.getPrincipalPortion());
            if (remaining.compareTo(principalPortion) >= 0) {
                fullyCovered.add(installment);
                remaining = remaining.subtract(principalPortion);
            } else {
                installment.setPrincipalPortion(principalPortion.subtract(remaining));
                installment.setAmount(PayrollMapper.zeroIfNull(installment.getAmount()).subtract(remaining));
                installmentRepository.save(installment);
                remaining = BigDecimal.ZERO;
            }
        }
        if (!fullyCovered.isEmpty()) {
            installmentRepository.deleteAll(fullyCovered);
        }
    }

    private EmployeeLoan find(String tenantId, String loanId) {
        return loanRepository.findByTenantIdAndId(tenantId, loanId)
                .orElseThrow(() -> PayrollMapper.notFound("Loan"));
    }

    /**
     * Target employee for a create: a self-service caller is pinned to their
     * own employee id and may not name anyone else (403, not silently
     * rewritten — a forged id is an authorization attempt, not a typo). A
     * privileged caller ({@code callerEmployeeId == null}) must supply one.
     */
    static String resolveTargetEmployee(String callerEmployeeId, String requestedEmployeeId) {
        String caller = PayrollMapper.trimToNull(callerEmployeeId);
        if (caller == null) {
            return requestedEmployeeId;
        }
        if (requestedEmployeeId != null && !requestedEmployeeId.equals(caller)) {
            throw PayrollMapper.forbidden("You can only file loans for your own employee profile.");
        }
        return caller;
    }

    /** A self-service caller may only cancel loans that belong to them. */
    static void requireOwnership(EmployeeLoan loan, String callerEmployeeId) {
        String caller = PayrollMapper.trimToNull(callerEmployeeId);
        if (caller != null && !caller.equals(loan.getEmployeeId())) {
            throw PayrollMapper.forbidden("You can only cancel your own loans.");
        }
    }

    private List<LoanInstallment> installments(String tenantId, String loanId) {
        return installmentRepository.findByTenantIdAndLoanIdOrderByPeriodYearAscPeriodMonthAsc(tenantId, loanId);
    }

    /**
     * Task 13 enrichment funnel: ONE {@code profilesById} call for the given
     * ids (the list path passes the page's distinct employees; single-loan
     * paths pass just that loan's employee). A null port (legacy wiring) or
     * null/empty ids degrade to an empty map — name/code stay null.
     */
    private Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profilesById(
            String tenant, Collection<String> employeeIds) {
        if (profilePort == null || employeeIds == null || employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles =
                profilePort.profilesById(tenant, employeeIds);
        return profiles == null ? Map.of() : profiles;
    }

    private EmployeePayrollProfilePort.EmployeePayrollProfile profileFor(String tenant, String employeeId) {
        if (employeeId == null) {
            return null;
        }
        return profilesById(tenant, List.of(employeeId)).get(employeeId);
    }
}
