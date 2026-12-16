package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.application.ExitPreviewDto;
import com.workzenhr.modules.lifecycle.application.SettlementCalculator;
import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.platform.tenant.AssetCustodyPort;
import com.workzenhr.platform.tenant.AttendanceLopPort;
import com.workzenhr.platform.tenant.EmployeeExitPort;
import com.workzenhr.platform.tenant.ExitEmployeeFacts;
import com.workzenhr.platform.tenant.ExitPayrollPort;
import com.workzenhr.platform.tenant.ExitSettlementFactPort;
import com.workzenhr.platform.tenant.ExpenseSettlementPort;
import com.workzenhr.platform.tenant.LeaveEncashmentPort;
import com.workzenhr.platform.tenant.LoanAdvancePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Lifecycle-owned adapter for {@link ExitSettlementFactPort} (bulk
 * FINAL_SETTLEMENT facts). Scope: exits still in flight
 * ({@code INITIATED}/{@code IN_PROGRESS}) whose last working date falls in
 * the requested month — one fact per employee, ordered by LWD then employee.
 * {@code SETTLED} records are excluded (their F&amp;F was finalised through
 * the lifecycle settle flow, which creates no payslip; paying them again
 * from a bulk run would double-pay — the PAY-N04 guard in
 * {@code ExitServiceImpl.settleExit} blocks the converse direction once a
 * settlement payslip exists in an APPROVED/PAID run), and {@code CANCELLED}
 * records never reach payroll.
 *
 * <p><b>Math source (mirror, never fabricate):</b> the gathering below copies
 * {@code ExitServiceImpl.computeNumbers} step for step — salary base from
 * {@link ExitPayrollPort} (latest structure effective on the LWD) with the
 * {@link ExitEmployeeFacts#salaryMonthly()} fallback, attendance LOP days in
 * the final month (null = unavailable), encashable leave days and the
 * unreturned-asset count — then delegates to
 * {@link SettlementCalculator#compute} + {@link SettlementCalculator#previewFromNumbers},
 * the exact live-preview path. Manual lines the preview cannot source
 * (notice pay, gratuity, reimbursement, advances, other credits,
 * recoveries, statutory deductions) therefore read {@code ZERO} with their
 * named unavailable reasons carried onto the fact; HR-supplied manual lines
 * remain a settle-time / bulk-import concern (deferred).</p>
 *
 * <p><b>Identity:</b> the preview net already deducts the LOP amount
 * ({@code lopDays × salaryBase ÷ days-in-LWD-month}). The fact contract has
 * no LOP-amount field, so that amount is folded into {@code recoveries}
 * ({@code recoveriesFact = previewRecoveries + (earned + encashment +
 * notice + gratuity + otherCredits − previewNet)}); {@code lopDays} keeps
 * the days themselves. With reimbursement/advances at zero in this path,
 * {@code gross − deductions == netPayable} then holds by construction
 * (pinned in {@code ExitSettlementFactPortAdapterTest}).</p>
 *
 * <p><b>Unknown salary base:</b> where the preview refuses (422), the bulk
 * fact is all-zero amounts plus a named salary-base reason (and the preview
 * reasons), so the employee stays visible on the run instead of silently
 * vanishing; the payroll payslip snapshot carries the reasons.</p>
 */
@Component
@Transactional(readOnly = true)
public class ExitSettlementFactPortAdapter implements ExitSettlementFactPort {

    /** Bulk-only reason for the preview-unavailable (no salary base) facts. */
    static final String REASON_SALARY_BASE =
            "salaryBase: no salary structure or employee salary known (settlement preview unavailable); amounts zero pending HR review";

    private static final List<String> LIVE_STATUSES = List.of("INITIATED", "IN_PROGRESS");

    private final ExitRecordRepository exitRecordRepository;
    private final EmployeeExitPort employeeExitPort;
    private final ExitPayrollPort exitPayrollPort;
    private final LeaveEncashmentPort leaveEncashmentPort;
    private final AssetCustodyPort assetCustodyPort;
    private final AttendanceLopPort lopPort;
    // Optional F&F auto-line sources (absent = named unavailable reason, as before).
    private ExpenseSettlementPort expenseSettlementPort;
    private LoanAdvancePort loanAdvancePort;

    @Autowired
    public ExitSettlementFactPortAdapter(ExitRecordRepository exitRecordRepository,
                                         EmployeeExitPort employeeExitPort,
                                         ExitPayrollPort exitPayrollPort,
                                         LeaveEncashmentPort leaveEncashmentPort,
                                         AssetCustodyPort assetCustodyPort,
                                         ObjectProvider<AttendanceLopPort> lopPortProvider) {
        this(exitRecordRepository, employeeExitPort, exitPayrollPort, leaveEncashmentPort,
                assetCustodyPort,
                lopPortProvider == null ? null : lopPortProvider.getIfAvailable());
    }

    /** Direct-ports constructor (unit tests; null ports mirror the preview fallbacks). */
    public ExitSettlementFactPortAdapter(ExitRecordRepository exitRecordRepository,
                                         EmployeeExitPort employeeExitPort,
                                         ExitPayrollPort exitPayrollPort,
                                         LeaveEncashmentPort leaveEncashmentPort,
                                         AssetCustodyPort assetCustodyPort,
                                         AttendanceLopPort lopPort) {
        this.exitRecordRepository = exitRecordRepository;
        this.employeeExitPort = employeeExitPort;
        this.exitPayrollPort = exitPayrollPort;
        this.leaveEncashmentPort = leaveEncashmentPort;
        this.assetCustodyPort = assetCustodyPort;
        this.lopPort = lopPort;
    }

    @Autowired(required = false)
    public void setExpenseSettlementPort(ExpenseSettlementPort expenseSettlementPort) {
        this.expenseSettlementPort = expenseSettlementPort;
    }

    @Autowired(required = false)
    public void setLoanAdvancePort(LoanAdvancePort loanAdvancePort) {
        this.loanAdvancePort = loanAdvancePort;
    }

    @Override
    public List<ExitSettlementFact> listFacts(String tenantId, int year, int month) {
        if (tenantId == null || tenantId.isBlank() || month < 1 || month > 12) {
            return List.of();
        }
        LocalDate from = LocalDate.of(year, month, 1);
        LocalDate to = from.plusMonths(1).minusDays(1);
        List<ExitRecord> records = exitRecordRepository
                .findByTenantIdAndStatusInAndLastWorkingDateBetweenOrderByLastWorkingDateAscEmployeeIdAsc(
                        tenantId, LIVE_STATUSES, from.toString(), to.toString());
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        List<ExitSettlementFact> facts = new ArrayList<>();
        Set<String> seenEmployees = new LinkedHashSet<>();
        for (ExitRecord record : records) {
            if (record == null || record.getEmployeeId() == null) {
                continue;
            }
            // Defensive scope re-check (the query already filters; a parsed
            // LWD outside the month, a non-live status, or a second in-flight
            // exit for the same employee never becomes a fact).
            if (!LIVE_STATUSES.contains(record.getStatus())) {
                continue;
            }
            LocalDate lwd = SettlementCalculator.parseLastWorkingDate(record.getLastWorkingDate());
            if (lwd == null || lwd.getYear() != year || lwd.getMonthValue() != month) {
                continue;
            }
            if (!seenEmployees.add(record.getEmployeeId())) {
                continue;
            }
            facts.add(factFor(tenantId, record, lwd));
        }
        return List.copyOf(facts);
    }

    private ExitSettlementFact factFor(String tenantId, ExitRecord record, LocalDate lwd) {
        String employeeId = record.getEmployeeId();
        ExitEmployeeFacts facts = employeeExitPort == null ? null
                : employeeExitPort.findEmployee(tenantId, employeeId).orElse(null);
        String lastWorkingDate = record.getLastWorkingDate();
        // Same salary-base source as ExitServiceImpl.computeNumbers.
        BigDecimal salaryBase = exitPayrollPort == null ? null
                : exitPayrollPort.salaryBase(tenantId, employeeId, lastWorkingDate).orElse(null);
        if (salaryBase == null && facts != null) {
            salaryBase = facts.salaryMonthly();
        }
        // LOP gathered even when the salary base is missing so the zero fact
        // still carries honest days (the amount stays zero either way).
        BigDecimal lopDays = lopDaysFor(tenantId, employeeId, lwd);
        if (salaryBase == null) {
            List<String> unavailable = new ArrayList<>();
            unavailable.add(REASON_SALARY_BASE);
            if (lopDays == null) {
                unavailable.add(SettlementCalculator.REASON_LOP);
            }
            unavailable.add(SettlementCalculator.REASON_NOTICE_PAY);
            unavailable.add(SettlementCalculator.REASON_GRATUITY);
            if (expenseSettlementPort == null) {
                unavailable.add(SettlementCalculator.REASON_REIMBURSEMENT);
            }
            if (loanAdvancePort == null) {
                unavailable.add(SettlementCalculator.REASON_ADVANCES);
            }
            return new ExitSettlementFact(employeeId,
                    facts == null ? null : facts.employeeCode(), lastWorkingDate,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    lopDays == null ? BigDecimal.ZERO : lopDays,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    SettlementCalculator.joinReasons(unavailable));
        }
        BigDecimal encashedDays = leaveEncashmentPort == null ? BigDecimal.ZERO
                : leaveEncashmentPort.encashableDays(tenantId, employeeId, lastWorkingDate);
        if (encashedDays == null) {
            encashedDays = BigDecimal.ZERO;
        }
        long unreturned = assetCustodyPort == null ? 0
                : assetCustodyPort.unreturnedAssignmentCount(tenantId, employeeId);
        SettlementCalculator.ExitNumbers numbers = SettlementCalculator.compute(
                salaryBase, lwd, encashedDays, lopDays, unreturned);
        // Auto-resolved F&F lines: reimbursement folds into otherCredits (gross),
        // recoverable advances fold into recoveries (deduction). Null = source
        // absent/failing → preview keeps the line ZERO with its named reason.
        BigDecimal autoReimbursement = autoReimbursement(tenantId, employeeId);
        BigDecimal autoAdvances = autoAdvances(tenantId, employeeId);
        ExitPreviewDto preview = SettlementCalculator.previewFromNumbers(
                numbers, autoReimbursement, autoAdvances);
        BigDecimal earned = zeroIfNull(preview.earnedTillLwd());
        BigDecimal encashment = zeroIfNull(preview.leaveEncashment());
        BigDecimal noticePay = zeroIfNull(preview.noticePayAmount());
        BigDecimal gratuity = zeroIfNull(preview.gratuityAmount());
        BigDecimal reimbursement = zeroIfNull(preview.reimbursementTotal());
        BigDecimal otherCredits = zeroIfNull(preview.otherCredits()).add(reimbursement);
        BigDecimal statutory = zeroIfNull(preview.statutoryDeductions());
        BigDecimal net = zeroIfNull(preview.netPayable()).setScale(0, RoundingMode.HALF_UP);
        // Fold the LOP + advance deductions already inside the preview net into
        // recoveries so gross - deductions == net holds on the fact fields.
        BigDecimal recoveries = earned.add(encashment).add(otherCredits).add(noticePay)
                .add(gratuity).subtract(statutory).subtract(net);
        if (recoveries.signum() < 0) {
            recoveries = BigDecimal.ZERO;
        }
        recoveries = recoveries.setScale(0, RoundingMode.HALF_UP);
        return new ExitSettlementFact(employeeId,
                facts == null ? null : facts.employeeCode(), lastWorkingDate,
                earned, encashment, noticePay, gratuity,
                zeroIfNull(preview.lopDays()), otherCredits, recoveries, statutory, net,
                preview.unavailableReasons());
    }

    /** Mirror of {@code ExitServiceImpl.lopDaysFor}: null = unavailable (port absent/failing). */
    private BigDecimal lopDaysFor(String tenantId, String employeeId, LocalDate lwd) {
        if (lopPort == null || lwd == null) {
            return null;
        }
        try {
            return SettlementCalculator.lopDays(
                    lopPort.lopDaysByEmployee(tenantId, lwd.withDayOfMonth(1), lwd), employeeId);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private BigDecimal autoReimbursement(String tenantId, String employeeId) {
        if (expenseSettlementPort == null) {
            return null;
        }
        try {
            return expenseSettlementPort.outstandingReimbursement(tenantId, employeeId);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private BigDecimal autoAdvances(String tenantId, String employeeId) {
        if (loanAdvancePort == null) {
            return null;
        }
        try {
            return loanAdvancePort.outstandingAdvances(tenantId, employeeId);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
