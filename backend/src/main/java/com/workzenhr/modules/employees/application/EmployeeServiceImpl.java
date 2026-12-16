package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeEventRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeHistoryRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.modules.employees.infrastructure.OfficeLocationRepository;
import com.workzenhr.platform.tenant.EssLeavePort;
import com.workzenhr.platform.tenant.EmployeeDocumentHistoryPort;
import com.workzenhr.platform.tenant.EmployeeSalaryHistoryPort;
import com.workzenhr.platform.tenant.TenantSeatUsagePort;
import com.workzenhr.platform.tenant.WebhookOutboxPort;
import com.workzenhr.platform.tenant.WorkflowTriggerPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Objects;

/**
 * Employee directory/detail/create/patch/options (TS employee-query/-create/
 * -update services). Tenant always comes from {@link EmployeeActorContext}.
 *
 * <p>Patch semantics: Java records cannot distinguish absent from explicit
 * null, so null means "no change" for every field (documented on
 * {@link EmployeePatchRequest}); explicit-clear (TS null) is not supported
 * until presence tracking exists. Auth-owned side effects (login creation,
 * session revocation, rank hierarchy) are TODO(auth) and never faked.
 * Detail cross-module sections (salary structures/payroll, documents,
 * leave balances) come from optional foundation ports wired in this service;
 * an absent port or failed lookup yields an empty list (never fabricated).
 *
 * <p>Thin facade: transactional orchestration, guards and saves (seat
 * assertion, login side effects, events, history persistence) stay here;
 * pure/read-only work is delegated to package-private helpers instantiated
 * directly (not Spring beans, so no new transaction boundary is created).
 */
@Service
@Transactional
public class EmployeeServiceImpl implements EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final EmployeeEventRepository eventRepository;
    private final TenantSeatUsagePort seatUsagePort;
    private final TenantUserRepository tenantUserRepository;
    private final PasswordHasher passwordHasher;
    /** Read-side assembly/guards; non-transactional helpers, they join the caller's tx. */
    private final EmployeeDetailSupport detailSupport;
    private final EmployeeReferenceSupport referenceSupport;
    /** Optional (V15): effective-dated history capture (null in legacy unit tests skips writes). */
    private final EmployeeHistoryRepository historyRepository;
    /** Webhook producer (Wave BK): null provider in legacy constructions = no enqueue. */
    private final ObjectProvider<WebhookOutboxPort> webhookOutboxPortProvider;
    /** Workflow producer (Wave R5 hook): null provider in legacy constructions = no fire. */
    private final ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider;
    /** Optional payroll-owned salary history for the detail response (null = none). */
    private EmployeeSalaryHistoryPort salaryHistoryPort;
    /** Optional documents-owned document list for the detail response (null = none). */
    private EmployeeDocumentHistoryPort documentHistoryPort;

    @Autowired(required = false)
    public void setSalaryHistoryPort(EmployeeSalaryHistoryPort salaryHistoryPort) {
        this.salaryHistoryPort = salaryHistoryPort;
    }

    @Autowired(required = false)
    public void setDocumentHistoryPort(EmployeeDocumentHistoryPort documentHistoryPort) {
        this.documentHistoryPort = documentHistoryPort;
    }

    public EmployeeServiceImpl(EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository,
                               DesignationRepository designationRepository,
                               EmployeeEventRepository eventRepository) {
        this(employeeRepository, departmentRepository, designationRepository, eventRepository, null, null, null);
    }

    public EmployeeServiceImpl(EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository,
                               DesignationRepository designationRepository,
                               EmployeeEventRepository eventRepository,
                               TenantSeatUsagePort seatUsagePort) {
        this(employeeRepository, departmentRepository, designationRepository, eventRepository, seatUsagePort, null, null);
    }

    /**
     * @param tenantUserRepository auth-owned login table (used only by
     *                             {@code createLogin}); null in tests disables login creation
     * @param passwordHasher       auth-owned BCrypt hasher
     */
    /** Legacy 8-arg construction (no V15 history/location repositories). */
    public EmployeeServiceImpl(EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository,
                               DesignationRepository designationRepository,
                               EmployeeEventRepository eventRepository,
                               TenantSeatUsagePort seatUsagePort,
                               TenantUserRepository tenantUserRepository,
                               PasswordHasher passwordHasher,
                               ObjectProvider<EssLeavePort> essLeavePort) {
        this(employeeRepository, departmentRepository, designationRepository, eventRepository,
                seatUsagePort, tenantUserRepository, passwordHasher, essLeavePort, null, null, null, null);
    }

    /** Legacy 12-arg construction (no custom-field service): detail carries {@code customFields == null}. */
    public EmployeeServiceImpl(EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository,
                               DesignationRepository designationRepository,
                               EmployeeEventRepository eventRepository,
                               TenantSeatUsagePort seatUsagePort,
                               TenantUserRepository tenantUserRepository,
                               PasswordHasher passwordHasher,
                               ObjectProvider<EssLeavePort> essLeavePort,
                               EmployeeHistoryRepository historyRepository,
                               OfficeLocationRepository officeLocationRepository,
                               ObjectProvider<WebhookOutboxPort> webhookOutboxPortProvider,
                               ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider) {
        this(employeeRepository, departmentRepository, designationRepository, eventRepository,
                seatUsagePort, tenantUserRepository, passwordHasher, essLeavePort,
                historyRepository, officeLocationRepository, webhookOutboxPortProvider,
                workflowTriggerPortProvider, null);
    }

    @Autowired
    public EmployeeServiceImpl(EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository,
                               DesignationRepository designationRepository,
                               EmployeeEventRepository eventRepository,
                               TenantSeatUsagePort seatUsagePort,
                               TenantUserRepository tenantUserRepository,
                               PasswordHasher passwordHasher,
                               ObjectProvider<EssLeavePort> essLeavePort,
                               EmployeeHistoryRepository historyRepository,
                               OfficeLocationRepository officeLocationRepository,
                               ObjectProvider<WebhookOutboxPort> webhookOutboxPortProvider,
                               ObjectProvider<WorkflowTriggerPort> workflowTriggerPortProvider,
                               CustomFieldService customFieldService) {
        this.employeeRepository = employeeRepository;
        this.eventRepository = eventRepository;
        this.seatUsagePort = seatUsagePort;
        this.tenantUserRepository = tenantUserRepository;
        this.passwordHasher = passwordHasher;
        this.historyRepository = historyRepository;
        this.webhookOutboxPortProvider = webhookOutboxPortProvider;
        this.workflowTriggerPortProvider = workflowTriggerPortProvider;
        EssLeavePort leavePort = essLeavePort == null ? null : essLeavePort.getIfAvailable();
        this.detailSupport = new EmployeeDetailSupport(employeeRepository, departmentRepository,
                designationRepository, eventRepository, leavePort, customFieldService);
        this.referenceSupport = new EmployeeReferenceSupport(employeeRepository, departmentRepository,
                designationRepository, officeLocationRepository);
    }

    /** Legacy 7-arg construction (no leave-port lookup). */
    public EmployeeServiceImpl(EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository,
                               DesignationRepository designationRepository,
                               EmployeeEventRepository eventRepository,
                               TenantSeatUsagePort seatUsagePort,
                               TenantUserRepository tenantUserRepository,
                               PasswordHasher passwordHasher) {
        this(employeeRepository, departmentRepository, designationRepository, eventRepository,
                seatUsagePort, tenantUserRepository, passwordHasher, (ObjectProvider<EssLeavePort>) null);
    }

    @Override
    @Transactional(readOnly = true)
    public EmployeeListResponse listEmployees(EmployeeActorContext ctx, EmployeeListQuery query) {
        return detailSupport.listEmployees(EmployeeMappingSupport.tenantId(ctx), ctx, query);
    }

    @Override
    @Transactional(readOnly = true)
    public EmployeeDetailResponse getEmployeeDetail(EmployeeActorContext ctx, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee employee = referenceSupport.requireEmployee(tenantId, id);
        boolean withSalary = EmployeeMappingSupport.hasSalaryPermission(ctx);
        boolean canSeeSalaryEvents = withSalary || Objects.equals(ctx.employeeId(), id);
        return detailSupport.detail(tenantId, withSalary, employee, id, canSeeSalaryEvents,
                ctx, salaryHistoryPort, documentHistoryPort);
    }

    @Override
    public EmployeeDTO createEmployee(EmployeeActorContext ctx, EmployeeCreateRequest request) {
        return createInternal(ctx, request, null, null, null);
    }

    /**
     * Shared create path for {@link #createEmployee} and {@link #rehireEmployee}
     * (V15): identical validation, seat enforcement and login creation.
     * {@code previousEmploymentId} links a rehire record to its EXITED source;
     * {@code excludeEmailFromEmployeeId} lets a rehire reuse the source email
     * (duplicate check ignores the source row only); {@code hireEventSuffix}
     * annotates the HIRED event detail for rehires.
     */
    private EmployeeDTO createInternal(EmployeeActorContext ctx, EmployeeCreateRequest request,
                                       String previousEmploymentId, String excludeEmailFromEmployeeId,
                                       String hireEventSuffix) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("Employee details are required.");
        }
        EmployeeCreateSupport.Validated validated = EmployeeCreateSupport.validateBasics(ctx, request);
        String email = validated.email();
        String employmentType = validated.employmentType();

        boolean createLogin = Boolean.TRUE.equals(request.createLogin());
        String loginRole = null;
        if (createLogin) {
            if (tenantUserRepository == null || passwordHasher == null) {
                throw new BusinessException("Login creation is not available in this deployment.");
            }
            if (email == null || email.isBlank()) {
                throw new BusinessException("An email address is required to create a login.");
            }
            EmployeeLoginRules.requireLoginPassword(request.loginPassword());
            loginRole = EmployeeLoginRules.resolveLoginRole(request.loginRole());
            // TS canActOnRole: create logins only for roles strictly below the actor's
            // (OWNER exempt) — docs/engineering/SECURITY.md §4.4.
            EmployeeLoginRules.requireCanCreateLoginForRole(ctx, loginRole);
            if (tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(tenantId, email).isPresent()) {
                throw new BusinessException("A login with this email already exists in this workspace.");
            }
        }

        referenceSupport.requireDepartmentIfPresent(tenantId, request.departmentId());
        referenceSupport.requireDesignationIfPresent(tenantId, request.designationId());
        referenceSupport.requireManagerIfPresent(tenantId, request.managerId());
        referenceSupport.requireLocationIfPresent(tenantId, request.locationId());

        if (email != null) {
            boolean duplicateEmail = excludeEmailFromEmployeeId != null
                    ? employeeRepository.existsByTenantIdAndEmailIgnoreCaseAndIdNotAndDeletedAtIsNull(
                            tenantId, email, excludeEmailFromEmployeeId)
                    : employeeRepository.existsByTenantIdAndEmailIgnoreCaseAndDeletedAtIsNull(tenantId, email);
            if (duplicateEmail) {
                throw new BusinessException("An employee with this email already exists.");
            }
        }
        String employeeCode = EmployeeMappingSupport.nextEmployeeCode(
                employeeRepository.findAllEmployeeCodesByTenantId(tenantId));
        if (employeeRepository.existsByTenantIdAndEmployeeCode(tenantId, employeeCode)) {
            throw new BusinessException("Duplicate email or employee code.");
        }

        String startStatus = EmployeeCreateSupport.effectiveStartStatus(request);

        // Seat enforcement (Wave BI): non-EXITED creates consume a billable
        // seat. EXITED creates never consume one. Runs inside this class-level
        // @Transactional so the billing adapter's advisory lock serializes
        // concurrent creates per tenant. Null port (direct-construction in
        // unit tests) skips the check, documented fail-open in tests only.
        if (seatUsagePort != null && !"EXITED".equals(startStatus)) {
            seatUsagePort.assertSeatAvailableInTx(tenantId, 1);
        }

        Employee employee = EmployeeCreateSupport.newEmployee(tenantId, employeeCode, email,
                employmentType, startStatus, previousEmploymentId, request);

        Employee saved = employeeRepository.save(employee);
        Employee result = saved != null ? saved : employee;

        // Auth-owned login, created in this same transaction so a failed
        // login insert (e.g. duplicate (tenant_id, email)) rolls the employee
        // back too. Email is column-unique per tenant in the live-row sense
        // the repository checks above; the DB unique is full-table.
        Boolean hasLogin = Boolean.FALSE;
        if (createLogin) {
            tenantUserRepository.save(EmployeeLoginRules.newTenantUser(
                    passwordHasher, tenantId, email, loginRole, request.loginPassword(), result.getId()));
            hasLogin = Boolean.TRUE;
        }

        String designationTitle = detailSupport.designationTitle(tenantId, result.getDesignationId());
        saveEvent(tenantId, result.getId(), "HIRED",
                "Joined on " + result.getJoiningDate() + " as " + (designationTitle == null ? "employee" : designationTitle) + "."
                        + (hireEventSuffix == null ? "" : hireEventSuffix),
                ctx.actorEmail());

        String createdPayload = "{\"employeeId\":\"" + result.getId() + "\",\"employeeCode\":\"" + result.getEmployeeCode()
                + "\",\"employmentStatus\":\"" + result.getEmploymentStatus()
                + "\",\"joiningDate\":\"" + String.valueOf(result.getJoiningDate()) + "\"}";
        enqueueWebhook(tenantId, "employee.created", createdPayload);
        fireWorkflow(tenantId, "employee.created",
                "{\"employeeId\":\"" + result.getId() + "\",\"email\":\""
                        + (result.getEmail() == null ? "" : result.getEmail())
                        + "\",\"departmentId\":\"" + (result.getDepartmentId() == null ? "" : result.getDepartmentId())
                        + "\",\"joiningDate\":\"" + String.valueOf(result.getJoiningDate()) + "\"}");

        boolean withSalary = EmployeeMappingSupport.hasSalaryPermission(ctx);
        return detailSupport.toDTO(result, tenantId, withSalary, detailSupport.departmentNames(tenantId), detailSupport.designationTitles(tenantId),
                new HashMap<>(), hasLogin);
    }

    /** Webhook producer (transactional outbox): absent provider/port = no-op; port validation propagates per its contract. */
    private void enqueueWebhook(String tenantId, String eventType, String payloadJson) {
        if (webhookOutboxPortProvider == null) {
            return;
        }
        WebhookOutboxPort port = webhookOutboxPortProvider.getIfAvailable();
        if (port != null) {
            port.enqueue(tenantId, eventType, payloadJson);
        }
    }

    /** Workflow producer (Wave R5 hook, integrator wiring): absent provider/port = no-op; the port never throws for rule problems. */
    private void fireWorkflow(String tenantId, String eventType, String payloadJson) {
        if (workflowTriggerPortProvider == null) {
            return;
        }
        WorkflowTriggerPort port = workflowTriggerPortProvider.getIfAvailable();
        if (port != null) {
            port.fire(tenantId, eventType, payloadJson);
        }
    }

    @Override
    public EmployeeDTO patchEmployee(EmployeeActorContext ctx, String id, EmployeePatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        Employee employee = referenceSupport.requireEmployee(tenantId, id);
        boolean self = Objects.equals(ctx.employeeId(), employee.getId());

        EmployeePatchSupport.validateBasics(request);

        boolean salaryChanging = request.salaryMonthly() != null
                && !EmployeePatchSupport.sameAmount(request.salaryMonthly(), employee.getSalaryMonthly());
        if (salaryChanging) {
            if (self) {
                throw new BusinessException("You cannot change your own salary.");
            }
            if (!ctx.hasPermission("employees:read_salary")) {
                throw new BusinessException("Changing a salary requires the salary permission.");
            }
        }
        if (request.bankAccountNumber() != null
                && !Objects.equals(request.bankAccountNumber(), employee.getBankAccountNumber())
                && !ctx.hasPermission("employees:read_salary")) {
            throw new BusinessException("Changing a bank account number requires the salary permission.");
        }

        boolean statusChanging = request.employmentStatus() != null
                && !request.employmentStatus().equals(employee.getEmploymentStatus());
        if (statusChanging && self) {
            throw new BusinessException("You cannot change your own employment status here.");
        }
        // Auth-owned side effects of a status flip, applied in this same
        // transaction: the OWNER-exit guard (self-exit for non-OWNERS is fine),
        // the login-rank guard, and login disable + session revocation on EXIT.
        // The lifecycle endpoint shares these rules; this path is the quick edit.
        if (statusChanging) {
            boolean toExited = "EXITED".equals(request.employmentStatus());
            boolean fromExited = "EXITED".equals(employee.getEmploymentStatus());
            Optional<TenantUser> targetLogin = tenantUserRepository == null
                    ? Optional.empty()
                    : Optional.ofNullable(tenantUserRepository.findByEmployeeIdAndDeletedAtIsNull(employee.getId()))
                            .flatMap(opt -> opt)
                            .filter(u -> tenantId.equals(u.getTenantId()));
            if (toExited && targetLogin.map(TenantUser::getRole).filter("OWNER"::equals).isPresent()
                    && !"OWNER".equals(ctx.actorRole())) {
                throw new BusinessException("FORBIDDEN", 403, "Only an owner can exit another owner.");
            }
            targetLogin.ifPresent(login -> {
                int actorRank = EmployeeLoginRules.loginRoleRank(ctx.actorRole());
                if (actorRank != Integer.MAX_VALUE && EmployeeLoginRules.loginRoleRank(login.getRole()) >= actorRank) {
                    throw new BusinessException("FORBIDDEN", 403,
                            "You cannot act on a login with a role equal to or above your own.");
                }
                // Exit disables; a reinstate from EXITED re-enables. Any other
                // status edit leaves a deliberately disabled login untouched.
                if (toExited && !"DISABLED".equals(login.getStatus())) {
                    login.setStatus("DISABLED");
                    login.setUpdatedAt(LocalDateTime.now());
                    tenantUserRepository.save(login);
                } else if (!toExited && fromExited && !"ACTIVE".equals(login.getStatus())) {
                    login.setStatus("ACTIVE");
                    login.setUpdatedAt(LocalDateTime.now());
                    tenantUserRepository.save(login);
                }
            });
        }

        String email = EmployeeMappingSupport.normalizeEmail(request.email());
        if (email != null) {
            if (!EmployeeMappingSupport.isValidEmail(email)) {
                throw new BusinessException("Invalid email address.");
            }
            if (employeeRepository.existsByTenantIdAndEmailIgnoreCaseAndIdNotAndDeletedAtIsNull(tenantId, email, employee.getId())) {
                throw new BusinessException("An employee with this email already exists.");
            }
        }

        referenceSupport.requireDepartmentIfPresent(tenantId, request.departmentId());
        referenceSupport.requireDesignationIfPresent(tenantId, request.designationId());
        referenceSupport.requireLocationIfPresent(tenantId, request.locationId());
        if (EmployeeMappingSupport.blankToNull(request.managerId()) != null) {
            if (request.managerId().equals(employee.getId())) {
                throw new BusinessException("An employee cannot report to themself.");
            }
            referenceSupport.requireManagerIfPresent(tenantId, request.managerId());
            referenceSupport.rejectManagerCycle(tenantId, employee.getId(), request.managerId());
        }

        EmployeeHistoryCapture.Snapshot snapshot = EmployeeHistoryCapture.snapshot(employee);
        BigDecimal oldSalary = employee.getSalaryMonthly();

        // Null means no change (see class Javadoc); non-null values are applied.
        EmployeePatchSupport.apply(employee, request, email);

        Employee saved = employeeRepository.save(employee);
        Employee result = saved != null ? saved : employee;

        if (statusChanging) {
            saveEvent(tenantId, result.getId(), "STATUS_CHANGE",
                    "Employment status changed from " + snapshot.employmentStatus() + " to " + result.getEmploymentStatus() + ".",
                    ctx.actorEmail());
            // Workflow producer (Wave U4): fire only on a REAL change —
            // statusChanging already compared the request against the
            // pre-patch status, and the snapshot/result comparison guards
            // the applied value. Same transaction as the patch + STATUS_
            // CHANGE event, so the queue row commits/rolls back with it.
            if (!Objects.equals(snapshot.employmentStatus(), result.getEmploymentStatus())) {
                String statusChangedPayload = "{\"employeeId\":\"" + result.getId() + "\",\"employeeCode\":\"" + result.getEmployeeCode()
                        + "\",\"oldStatus\":\"" + snapshot.employmentStatus()
                        + "\",\"newStatus\":\"" + result.getEmploymentStatus() + "\"}";
                fireWorkflow(tenantId, "employee.statusChanged", statusChangedPayload);
            }
        }
        boolean movedDept = !Objects.equals(snapshot.departmentId(), result.getDepartmentId());
        boolean movedDesig = !Objects.equals(snapshot.designationId(), result.getDesignationId());
        boolean movedManager = !Objects.equals(snapshot.managerId(), result.getManagerId());
        if (movedDept || movedDesig || movedManager) {
            List<String> bits = new ArrayList<>();
            if (movedDept) {
                bits.add("Department " + detailSupport.departmentName(tenantId, snapshot.departmentId()) + " -> " + detailSupport.departmentName(tenantId, result.getDepartmentId()));
            }
            if (movedDesig) {
                bits.add("Designation " + detailSupport.designationTitle(tenantId, snapshot.designationId()) + " -> " + detailSupport.designationTitle(tenantId, result.getDesignationId()));
            }
            if (movedManager) {
                bits.add("Manager " + detailSupport.employeeName(tenantId, snapshot.managerId()) + " -> " + detailSupport.employeeName(tenantId, result.getManagerId()));
            }
            saveEvent(tenantId, result.getId(), "PROMOTION", String.join("; ", bits), ctx.actorEmail());
        }
        if (salaryChanging) {
            saveEvent(tenantId, result.getId(), "SALARY_REVISION",
                    "Monthly salary revised from " + EmployeePatchSupport.amountText(oldSalary) + " to " + EmployeePatchSupport.amountText(result.getSalaryMonthly()) + ".",
                    ctx.actorEmail());
        }
        // V15 effective-dated history capture (same transaction as the patch):
        // one row per changed tracked field, raw old/new values.
        LocalDate effectiveFrom = LocalDate.now(ZoneOffset.UTC);
        List<EmployeeHistoryCapture.FieldChange> historyChanges =
                EmployeeHistoryCapture.changes(snapshot, result);
        if (historyRepository != null) {
            for (EmployeeHistoryCapture.FieldChange change : historyChanges) {
                historyRepository.save(EmployeeHistoryCapture.toRow(
                        change, tenantId, result.getId(), effectiveFrom, ctx.actorEmail()));
            }
        }
        // Workflow producer (Wave V4): employee.updated only when a tracked
        // field changed AND the status did not — a real status flip already
        // fired employee.statusChanged above, so this never double-fires,
        // and a patch with no tracked change (historyChanges empty) fires
        // nothing. Reuses the snapshot diff computed for history capture
        // above (no recompute); absent provider/port = no-op via
        // fireWorkflow. Same transaction as the patch, so the queue row
        // commits/rolls back with it.
        if (!historyChanges.isEmpty()
                && Objects.equals(snapshot.employmentStatus(), result.getEmploymentStatus())) {
            StringBuilder fields = new StringBuilder();
            for (EmployeeHistoryCapture.FieldChange change : historyChanges) {
                if (fields.length() > 0) {
                    fields.append(',');
                }
                fields.append('"').append(change.fieldName()).append('"');
            }
            String updatedPayload = "{\"employeeId\":\"" + result.getId() + "\",\"employeeCode\":\"" + result.getEmployeeCode()
                    + "\",\"changedFields\":[" + fields + "]}";
            fireWorkflow(tenantId, "employee.updated", updatedPayload);
        }

        boolean withSalary = EmployeeMappingSupport.hasSalaryPermission(ctx);
        return detailSupport.toDTO(result, tenantId, withSalary, detailSupport.departmentNames(tenantId), detailSupport.designationTitles(tenantId), new HashMap<>(), null);
    }

    @Override
    @Transactional(readOnly = true)
    public EmployeeOptionsResponse listEmployeeOptions(EmployeeActorContext ctx, EmployeeOptionsQuery query) {
        return detailSupport.options(EmployeeMappingSupport.tenantId(ctx), query);
    }

    /**
     * Rehire (V15): a NEW employment record for the same person as an EXITED
     * source record. Identity/statutory fields copy from the source;
     * joiningDate is required and department/designation/manager/location/
     * type/email/probation/login override the copy when present. The source
     * record stays EXITED and untouched — restore semantics do not change.
     * Salary and bank account number copy only under
     * {@code employees:read_salary} (the create path's gate); last-4 helpers
     * and PAN/statutory ids copy as on create. Seat enforcement, login
     * creation and the HIRED event reuse the shared create path.
     */
    @Override
    public EmployeeDTO rehireEmployee(EmployeeActorContext ctx, String sourceEmployeeId, RehireRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("Rehire details are required.");
        }
        Employee source = referenceSupport.requireEmployee(tenantId, sourceEmployeeId);
        if (!"EXITED".equals(source.getEmploymentStatus())) {
            throw new BusinessException("Only an exited employee can be rehired as a new employment record.");
        }
        EmployeeCreateSupport.requireNonBlank(request.joiningDate(), "Joining date is required.");
        EmployeeMappingSupport.requireRealDateIfPresent(request.joiningDate(), "Joining date");
        boolean withSalary = EmployeeMappingSupport.hasSalaryPermission(ctx);
        EmployeeCreateRequest copy = EmployeeRehireBuilder.buildCreateRequest(source, request, withSalary);
        return createInternal(ctx, copy, source.getId(), source.getId(), EmployeeRehireBuilder.hireEventSuffix(source));
    }

    @Override
    @Transactional(readOnly = true)
    public List<EmployeeHistoryDTO> listEmployeeHistory(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        referenceSupport.requireEmployee(tenantId, employeeId);
        if (historyRepository == null) {
            return List.of();
        }
        return EmployeeHistoryCapture.toDTOs(
                historyRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(tenantId, employeeId));
    }

    // ---- helpers ----

    private void saveEvent(String tenantId, String employeeId, String type, String detail, String actorEmail) {
        eventRepository.save(EmployeeMappingSupport.newEvent(tenantId, employeeId, type, detail, actorEmail));
    }
}
