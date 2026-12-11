package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Implementation of {@link PayslipService} — port of the payslip read paths.
 *
 * <p>Rules mirrored: the caller only sees their own employee's payslips unless
 * an HR scope passes an explicit employee id, a run id narrows the set to that
 * run, and rows are newest first. The permission check itself belongs to the
 * route layer (the controller already models {@code scope}); this service
 * applies the data scope, not the permission.
 *
 * <p>Audit H-3: the {@code employeeId} parameter on every read here is the
 * controller-authorized effective scope — non-null restricts to that
 * employee, {@code null} is the authorized workspace scope for
 * {@code payroll:read_all} holders (computed by PayslipController from
 * permissions, never from blank linkage). The {@code scope} parameter is
 * retained for signature compatibility and no longer widens anything.
 *
 * <p>Arrears badge (Wave BK follow-up): every list/single read stamps
 * {@link PayslipResponse#hasArrears()} from ONE batch arrears query per call
 * ({@code findByTenantIdAndPayoutRunIdIn} over the distinct payout runs of
 * the returned page), matched on (run, employee) — lines are per
 * employee+run, so a run-level hit for another employee never flags this
 * payslip. A null arrears repository (legacy constructor) reads as no
 * arrears, never an extra query.
 */
@Service
@Transactional(readOnly = true)
public class PayslipServiceImpl implements PayslipService {

    /** Component key of the per-period statutory summary row (arrears assembler). */
    private static final String STATUTORY_KEY = "__STATUTORY__";

    private final PayslipRepository repository;
    private final PayrollArrearsLineRepository arrearsRepository;

    @Autowired
    public PayslipServiceImpl(PayslipRepository repository,
                              PayrollArrearsLineRepository arrearsRepository) {
        this.repository = repository;
        this.arrearsRepository = arrearsRepository;
    }

    /**
     * Legacy constructor (arrears reads return empty): keeps pre-F5 call
     * sites compiling, mirroring the arrears assembler's null-repository
     * precedent. Spring uses the {@code @Autowired} constructor above.
     */
    public PayslipServiceImpl(PayslipRepository repository) {
        this(repository, null);
    }

    @Override
    public PageResponse<PayslipResponse> listPayslipsForActor(String tenantId, String employeeId,
                                                              String runId, String scope,
                                                              Integer page, Integer pageSize) {
        String tenant = PayrollMapper.tenant(tenantId);
        int pageNumber = PayrollMapper.page(page);
        int size = PayrollMapper.pageSize(pageSize);
        // Controller-authorized effective scope (see class Javadoc); the
        // former tautology here decided nothing — scope is not re-checked.
        String employee = employeeId;

        if (runId != null && !runId.isBlank()) {
            List<Payslip> rows = repository.findByTenantIdAndPayrollRunId(tenant, runId).stream()
                    .filter(payslip -> employee == null || employee.isBlank()
                            || employee.equals(payslip.getEmployeeId()))
                    .toList();
            return slice(tenant, rows, pageNumber, size);
        }
        Pageable pageable = PageRequest.of(pageNumber - 1, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Payslip> found = employee == null || employee.isBlank()
                ? repository.findByTenantIdOrderByCreatedAtDesc(tenant, pageable)
                : repository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(tenant, employee, pageable);
        return new PageResponse<>(toResponses(tenant, found.getContent()),
                pageNumber, size, found.getTotalElements());
    }

    @Override
    public PayslipResponse getPayslipForActor(String tenantId, String employeeId, String payslipId) {
        String tenant = PayrollMapper.tenant(tenantId);
        Payslip payslip = findPayslipForActor(tenant, employeeId, payslipId);
        return toResponses(tenant, List.of(payslip)).get(0);
    }

    /**
     * Wave F5 arrears read: the payslip resolves its payout run + employee,
     * then the run's tenant-scoped arrears lines are narrowed to that
     * employee (one run query, in-memory filter — no per-row reads). Rows
     * are ordered by past period, component rows before the period's
     * {@code __STATUTORY__} row. A null arrears repository (legacy
     * constructor) reads as "no arrears", never an error.
     */
    @Override
    public PayslipArrearsResponse getPayslipArrearsForActor(String tenantId, String employeeId, String payslipId) {
        String tenant = PayrollMapper.tenant(tenantId);
        Payslip payslip = findPayslipForActor(tenant, employeeId, payslipId);
        if (arrearsRepository == null || payslip.getPayrollRunId() == null) {
            return new PayslipArrearsResponse(payslip.getId(), payslip.getPayrollRunId(),
                    payslip.getEmployeeId(), false, List.of());
        }
        List<PayrollArrearsLine> rows = arrearsRepository.findByTenantIdAndPayoutRunId(
                tenant, payslip.getPayrollRunId());
        List<PayslipArrearsLineResponse> lines = (rows == null ? List.<PayrollArrearsLine>of() : rows).stream()
                .filter(line -> line != null && Objects.equals(payslip.getEmployeeId(), line.getEmployeeId()))
                .sorted(Comparator
                        .comparing(PayrollArrearsLine::getPeriodYear,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(PayrollArrearsLine::getPeriodMonth,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(line -> STATUTORY_KEY.equals(line.getComponentKey()) ? 1 : 0)
                        .thenComparing(PayrollArrearsLine::getComponentKey,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .map(PayrollMapper::arrearsLine)
                .toList();
        return new PayslipArrearsResponse(payslip.getId(), payslip.getPayrollRunId(),
                payslip.getEmployeeId(), !lines.isEmpty(), lines);
    }

    private Payslip findPayslipForActor(String tenant, String employeeId, String payslipId) {
        Payslip payslip = repository.findByTenantIdAndId(tenant, payslipId)
                .orElseThrow(() -> PayrollMapper.notFound("Payslip"));
        if (employeeId != null && !employeeId.isBlank() && !employeeId.equals(payslip.getEmployeeId())) {
            // Scoped callers cannot read somebody else's payslip by id.
            throw PayrollMapper.notFound("Payslip");
        }
        return payslip;
    }

    private PageResponse<PayslipResponse> slice(String tenant, List<Payslip> rows, int pageNumber, int size) {
        int from = Math.min((pageNumber - 1) * size, rows.size());
        int to = Math.min(from + size, rows.size());
        // Batch presence is computed for the returned page only (one query).
        List<PayslipResponse> items = toResponses(tenant, rows.subList(from, to));
        return new PageResponse<>(items, pageNumber, size, (long) rows.size());
    }

    /** Maps payslips stamping the batch arrears flag (see class Javadoc). */
    private List<PayslipResponse> toResponses(String tenant, List<Payslip> payslips) {
        if (payslips == null || payslips.isEmpty()) {
            return List.of();
        }
        Set<String> arrearsKeys = arrearsKeys(tenant, payslips);
        return payslips.stream()
                .map(payslip -> PayrollMapper.payslip(payslip,
                        arrearsKeys.contains(arrearsKey(payslip.getPayrollRunId(), payslip.getEmployeeId()))))
                .toList();
    }

    /**
     * ONE batch query for the distinct payout runs on the page, collapsed to
     * (payoutRunId, employeeId) keys. No query at all when the arrears
     * repository is absent (legacy constructor) or the page carries no run
     * ids — the flag simply reads false.
     */
    private Set<String> arrearsKeys(String tenant, List<Payslip> payslips) {
        if (arrearsRepository == null) {
            return Set.of();
        }
        List<String> runIds = payslips.stream()
                .map(Payslip::getPayrollRunId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (runIds.isEmpty()) {
            return Set.of();
        }
        List<PayrollArrearsLine> lines = arrearsRepository.findByTenantIdAndPayoutRunIdIn(tenant, runIds);
        if (lines == null || lines.isEmpty()) {
            return Set.of();
        }
        Set<String> keys = new HashSet<>();
        for (PayrollArrearsLine line : lines) {
            if (line != null && line.getPayoutRunId() != null && line.getEmployeeId() != null) {
                keys.add(arrearsKey(line.getPayoutRunId(), line.getEmployeeId()));
            }
        }
        return keys;
    }

    private static String arrearsKey(String payoutRunId, String employeeId) {
        return payoutRunId + "\n" + employeeId;
    }
}
