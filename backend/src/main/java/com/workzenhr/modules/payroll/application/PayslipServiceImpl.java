package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import com.workzenhr.modules.payroll.infrastructure.PayrollArrearsLineRepository;
import com.workzenhr.modules.payroll.infrastructure.PayrollRunRepository;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
 *
 * <p>Enrichment (Task 13, audit §7b H1): {@code toResponses} also stamps
 * employee name/code and the run's period/status from ONE
 * {@code profilesById} batch (distinct employee ids of the page) and ONE
 * tenant-scoped {@code findByTenantIdAndIdIn} batch (distinct run ids) per
 * call. A null profile port / run repository (legacy constructors) reads as
 * empty maps — the mapper's name fallback (employee id) and nulls apply.
 */
@Service
@Transactional(readOnly = true)
public class PayslipServiceImpl implements PayslipService {

    /** Component key of the per-period statutory summary row (arrears assembler). */
    private static final String STATUTORY_KEY = "__STATUTORY__";

    private final PayslipRepository repository;
    private final PayrollArrearsLineRepository arrearsRepository;
    private final PayrollRunRepository runRepository;
    private final EmployeePayrollProfilePort profilePort;

    @Autowired
    public PayslipServiceImpl(PayslipRepository repository,
                              PayrollArrearsLineRepository arrearsRepository,
                              PayrollRunRepository runRepository,
                              EmployeePayrollProfilePort profilePort) {
        this.repository = repository;
        this.arrearsRepository = arrearsRepository;
        this.runRepository = runRepository;
        this.profilePort = profilePort;
    }

    /**
     * Legacy constructor (arrears reads return empty): keeps pre-F5 call
     * sites compiling, mirroring the arrears assembler's null-repository
     * precedent. Spring uses the {@code @Autowired} constructor above.
     * Task 13: also delegates null run repository/profile port, so
     * enrichment degrades to the mapper fallbacks.
     */
    public PayslipServiceImpl(PayslipRepository repository,
                              PayrollArrearsLineRepository arrearsRepository) {
        this(repository, arrearsRepository, null, null);
    }

    /** Legacy constructor (arrears reads return empty). See the 2-arg legacy ctor. */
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
            // Task 15 (audit §9): DB pagination for the run-scoped branch
            // instead of loading the whole run and slicing in memory. Sort is
            // createdAt DESC with id ASC tiebreak (createdAt is stamped per
            // row in the compute loop; ties are otherwise unstable). The
            // paged entity fetch (<=100 rows) still carries the snapshot,
            // which the FE consumes, so no projection is applied here.
            // Enrichment (toResponses batches) operates on the page only.
            Pageable pageable = PageRequest.of(pageNumber - 1, size,
                    Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
            Page<Payslip> found = employee == null || employee.isBlank()
                    ? repository.findByTenantIdAndPayrollRunId(tenant, runId, pageable)
                    : repository.findByTenantIdAndPayrollRunIdAndEmployeeId(tenant, runId, employee, pageable);
            return new PageResponse<>(toResponses(tenant, found.getContent()),
                    pageNumber, size, found.getTotalElements());
        }
        // Final fix wave: same sort as the run branch above — createdAt DESC
        // with id ASC tiebreak — via the no-OrderBy Pageable finders, so ties
        // on createdAt cannot flip across page boundaries.
        Pageable pageable = PageRequest.of(pageNumber - 1, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
        Page<Payslip> found = employee == null || employee.isBlank()
                ? repository.findByTenantId(tenant, pageable)
                : repository.findByTenantIdAndEmployeeId(tenant, employee, pageable);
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

    /** Maps payslips stamping the batch arrears flag and Task 13 enrichment (see class Javadoc). */
    private List<PayslipResponse> toResponses(String tenant, List<Payslip> payslips) {
        if (payslips == null || payslips.isEmpty()) {
            return List.of();
        }
        Set<String> arrearsKeys = arrearsKeys(tenant, payslips);
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = profilesById(tenant, payslips);
        Map<String, PayrollRun> runs = runsById(tenant, payslips);
        return payslips.stream()
                .map(payslip -> PayrollMapper.payslip(payslip,
                        arrearsKeys.contains(arrearsKey(payslip.getPayrollRunId(), payslip.getEmployeeId())),
                        profiles.get(payslip.getEmployeeId()), runs.get(payslip.getPayrollRunId())))
                .toList();
    }

    /**
     * ONE batch profile lookup for the distinct employees on the page. No
     * call at all when the profile port is absent (legacy constructor) or
     * the page carries no employee ids — the mapper fallback applies.
     */
    private Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profilesById(
            String tenant, List<Payslip> payslips) {
        if (profilePort == null) {
            return Map.of();
        }
        List<String> employeeIds = payslips.stream()
                .map(Payslip::getEmployeeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles =
                profilePort.profilesById(tenant, employeeIds);
        return profiles == null ? Map.of() : profiles;
    }

    /**
     * ONE tenant-scoped batch run lookup for the distinct runs on the page
     * (never {@code findAllById} — tenant isolation is load-bearing). No
     * call at all when the run repository is absent (legacy constructor).
     */
    private Map<String, PayrollRun> runsById(String tenant, List<Payslip> payslips) {
        if (runRepository == null) {
            return Map.of();
        }
        List<String> runIds = payslips.stream()
                .map(Payslip::getPayrollRunId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (runIds.isEmpty()) {
            return Map.of();
        }
        List<PayrollRun> runs = runRepository.findByTenantIdAndIdIn(tenant, runIds);
        if (runs == null || runs.isEmpty()) {
            return Map.of();
        }
        Map<String, PayrollRun> byId = new HashMap<>();
        for (PayrollRun run : runs) {
            if (run != null && run.getId() != null) {
                byId.put(run.getId(), run);
            }
        }
        return byId;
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
