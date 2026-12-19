package com.workzenhr.modules.expenses.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.modules.expenses.infrastructure.ExpenseClaimRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Implementation of {@link ExpenseClaimService} — port of TS
 * {@code expense-claim-list / -create / -action.service.server.ts}.
 *
 * <p>Mirrored TS rules: list {@code scope=all} needs {@code expenses:read_all}
 * or {@code expenses:approve} (approve-only callers never see others' DRAFTs;
 * an explicit DRAFT filter yields an empty result); personal stats always
 * reflect the caller, workspace ({@code all*}) stats are only populated for
 * read-all/approve callers, rows ordered {@code createdAt} descending.
 * Get-by-id: owner, any {@code expenses:read_all} holder, or an approver for
 * submitted-onwards claims (404 is checked before 403). Create: caller's
 * employee profile required, {@code expenseDate} in {@code [today-90d, today]}
 * (future dates and dates older than 90 days are rejected), {@code submit=false}
 * creates DRAFT otherwise SUBMITTED, category defaults to {@code OTHER},
 * amount positive / at most 1,000,000 / at most 2 decimal places.
 *
 * <p>Action state machine: {@code DRAFT -> SUBMITTED -> APPROVED/REJECTED ->
 * REIMBURSED} (TS). As an extension required by master prompt §3.8C
 * ("rejection/resubmission"), a REJECTED claim may also be resubmitted by its
 * owner (90-day window re-validated, prior decision fields cleared) — TS only
 * allows DRAFT submit. Approve/reject require SUBMITTED, reimburse requires
 * APPROVED, submit is owner-only and re-validates the 90-day window, and the
 * self-approval block forbids deciding your own claim. Every transition is the
 * repository's status-guarded {@code transitionStatus} write; a zero row count
 * (concurrent decision won) is a CONFLICT. There is no TS field-edit operation
 * ({@code ExpenseClaimActionRequest} carries only action + reviewNote), so no
 * draft field editing is invented here. Delete is owner-only, DRAFT-only, via
 * the guarded {@code softDeleteDraft} write.
 *
 * <p>Validation/state guards live in {@link ExpenseClaimGuards}, decision
 * side effects (claimant notification + audit) in
 * {@link ExpenseClaimSideEffects}, and entity/DTO mapping in
 * {@link ExpenseClaimMapper} — all plain non-transactional helpers. This
 * facade keeps the transaction, the guarded repository transitions, and the
 * orchestration/order of checks.
 *
 * <p>Error codes: NOT_FOUND (404) and CONFLICT (409, invalid transition /
 * non-draft delete) use the shared {@link ErrorCodes}; the remaining TS codes
 * are preserved verbatim as module-specific codes (INVALID_EXPENSE_DATE 422,
 * SELF_APPROVAL 403, NO_EMPLOYEE_PROFILE 400) with FORBIDDEN / VALIDATION_FAILED
 * from {@link ErrorCodes}.
 *
 * <p>Deferred (cross-module, documented — not faked): employeeName/employeeCode
 * resolution (employees module join — DTO fields stay null, never fabricated).
 * Route-level permission and maintenance gates stay in the HTTP layer,
 * exactly as in TS.
 */
@Service
@Transactional(readOnly = true)
public class ExpenseClaimServiceImpl implements ExpenseClaimService {

    private static final String PERM_READ_ALL = "expenses:read_all";
    private static final String PERM_APPROVE = "expenses:approve";

    private static final Set<String> STATUSES = Set.of(
            ExpenseClaim.STATUS_DRAFT, ExpenseClaim.STATUS_SUBMITTED, ExpenseClaim.STATUS_APPROVED,
            ExpenseClaim.STATUS_REJECTED, ExpenseClaim.STATUS_REIMBURSED);
    private static final List<String> SUBMITTED_ONWARDS = List.of(
            ExpenseClaim.STATUS_SUBMITTED, ExpenseClaim.STATUS_APPROVED,
            ExpenseClaim.STATUS_REJECTED, ExpenseClaim.STATUS_REIMBURSED);

    private final ExpenseClaimRepository expenseClaimRepository;
    private final ExpenseClaimSideEffects sideEffects;
    private final ObjectProvider<ApprovalChainPort> approvalChainPortProvider; // null/empty = no chains
    private final ObjectProvider<EmployeeDirectoryPort> employeeDirectory; // null = no department criteria
    /** Optional employees-module profile facts: enriches employeeName/employeeCode on DTOs. */
    private EmployeeProfilePort employeeProfilePort;
    /** Optional policy gate (issue #115): null in legacy/unit-test setups = no receipt gate. */
    private ExpensePolicyService expensePolicyService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEmployeeProfilePort(EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setExpensePolicyService(ExpensePolicyService expensePolicyService) {
        this.expensePolicyService = expensePolicyService;
    }

    /** One employee's profile facts for DTO enrichment; null when unknown/port absent. */
    private EmployeeProfilePort.EmployeeProfile profileById(String tenantId, String employeeId) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeId == null || employeeId.isBlank()) {
            return null;
        }
        try {
            return employeeProfilePort.profileById(tenantId, employeeId).orElse(null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Batched profile facts for a page; empty map when unknown/port absent. */
    private java.util.Map<String, EmployeeProfilePort.EmployeeProfile> profilesById(
            String tenantId, java.util.List<String> employeeIds) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeIds == null || employeeIds.isEmpty()) {
            return java.util.Map.of();
        }
        try {
            java.util.Map<String, EmployeeProfilePort.EmployeeProfile> found =
                    employeeProfilePort.profilesById(tenantId, employeeIds);
            return found == null ? java.util.Map.of() : found;
        } catch (RuntimeException ignored) {
            return java.util.Map.of();
        }
    }

    /** Legacy/unit-test constructor: no notification or audit sinks. */
    public ExpenseClaimServiceImpl(ExpenseClaimRepository expenseClaimRepository) {
        this(expenseClaimRepository, null, null, null, null);
    }

    /** Notification/audit sinks without approval chains (pre-engine callers). */
    public ExpenseClaimServiceImpl(ExpenseClaimRepository expenseClaimRepository,
                                   EmployeeNotificationPort employeeNotificationPort,
                                   TenantAuditPort tenantAuditPort) {
        this(expenseClaimRepository, employeeNotificationPort, tenantAuditPort, null, null);
    }

    @Autowired
    public ExpenseClaimServiceImpl(ExpenseClaimRepository expenseClaimRepository,
                                   EmployeeNotificationPort employeeNotificationPort,
                                   TenantAuditPort tenantAuditPort,
                                   ObjectProvider<ApprovalChainPort> approvalChainPortProvider,
                                   ObjectProvider<EmployeeDirectoryPort> employeeDirectory) {
        this.expenseClaimRepository = expenseClaimRepository;
        this.sideEffects = new ExpenseClaimSideEffects(employeeNotificationPort, tenantAuditPort);
        this.approvalChainPortProvider = approvalChainPortProvider;
        this.employeeDirectory = employeeDirectory;
    }

    // ------------------------------------------------------------------
    // List
    // ------------------------------------------------------------------

    @Override
    public ExpenseClaimListResponse listExpenseClaims(ExpenseActorContext ctx, ExpenseListQuery query) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        boolean canReadAll = ExpenseClaimGuards.hasPermission(ctx, PERM_READ_ALL);
        boolean canApprove = ExpenseClaimGuards.hasPermission(ctx, PERM_APPROVE);
        boolean canReadAllScope = canReadAll || canApprove;

        int page = query == null || query.page() == null || query.page() < 1 ? 1 : query.page();
        int pageSize = query == null || query.pageSize() == null || query.pageSize() < 1 ? 20 : query.pageSize();
        if (pageSize > 100) {
            pageSize = 100;
        }
        String status = query == null ? null : ExpenseClaimGuards.blankToNull(query.status());
        if (status != null && !STATUSES.contains(status)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Unknown expense claim status: " + status);
        }
        // Issue #115 filter chip: only the workspace list can be narrowed to
        // another employee; "mine" is always the caller.
        String employeeFilter = query == null ? null : ExpenseClaimGuards.blankToNull(query.employeeId());
        // TS: "all" needs read_all OR approve; anyone else falls back to mine.
        boolean allScope = query != null && "all".equals(query.scope()) && canReadAllScope;

        PageRequest pageable = PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        String employeeId = ctx.employeeId();

        Page<ExpenseClaim> result;
        if (!allScope) {
            // Mine: a caller without an employee profile has no claims.
            if (employeeId == null || employeeId.isBlank()) {
                result = new PageImpl<>(List.of(), pageable, 0);
            } else if (status != null) {
                result = expenseClaimRepository
                        .findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNull(tenantId, employeeId, status, pageable);
            } else {
                result = expenseClaimRepository
                        .findByTenantIdAndEmployeeIdAndDeletedAtIsNull(tenantId, employeeId, pageable);
            }
        } else if (!canReadAll) {
            // Approve-only queue: others' DRAFTs stay private.
            if (ExpenseClaim.STATUS_DRAFT.equals(status)) {
                result = new PageImpl<>(List.of(), pageable, 0);
            } else if (employeeFilter != null) {
                result = status != null
                        ? expenseClaimRepository.findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNull(
                                tenantId, employeeFilter, status, pageable)
                        : expenseClaimRepository.findByTenantIdAndEmployeeIdAndStatusNotAndDeletedAtIsNull(
                                tenantId, employeeFilter, ExpenseClaim.STATUS_DRAFT, pageable);
            } else if (status != null) {
                result = expenseClaimRepository
                        .findByTenantIdAndStatusAndDeletedAtIsNull(tenantId, status, pageable);
            } else {
                result = expenseClaimRepository
                        .findByTenantIdAndStatusNotAndDeletedAtIsNull(tenantId, ExpenseClaim.STATUS_DRAFT, pageable);
            }
        } else if (employeeFilter != null) {
            result = status != null
                    ? expenseClaimRepository.findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNull(
                            tenantId, employeeFilter, status, pageable)
                    : expenseClaimRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNull(
                            tenantId, employeeFilter, pageable);
        } else if (status != null) {
            result = expenseClaimRepository
                    .findByTenantIdAndStatusAndDeletedAtIsNull(tenantId, status, pageable);
        } else {
            result = expenseClaimRepository.findByTenantIdAndDeletedAtIsNull(tenantId, pageable);
        }

        List<ExpenseClaimDTO> rows = new ArrayList<>();
        if (result != null && result.getContent() != null) {
            java.util.List<String> pageEmployeeIds = new ArrayList<>();
            for (ExpenseClaim claim : result.getContent()) {
                if (claim != null && claim.getEmployeeId() != null) {
                    pageEmployeeIds.add(claim.getEmployeeId());
                }
            }
            java.util.Map<String, EmployeeProfilePort.EmployeeProfile> profiles =
                    profilesById(tenantId, pageEmployeeIds);
            for (ExpenseClaim claim : result.getContent()) {
                if (claim != null) {
                    rows.add(ExpenseClaimMapper.toDTO(claim,
                            claim.getEmployeeId() == null ? null : profiles.get(claim.getEmployeeId())));
                }
            }
        }
        long total = result == null ? 0 : result.getTotalElements();

        // Personal stats always reflect the caller.
        long myPending = 0;
        BigDecimal myPendingAmount = BigDecimal.ZERO;
        BigDecimal myApprovedAmount = BigDecimal.ZERO;
        BigDecimal myReimbursedAmount = BigDecimal.ZERO;
        if (employeeId != null && !employeeId.isBlank()) {
            myPending = expenseClaimRepository
                    .countByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNull(
                            tenantId, employeeId, ExpenseClaim.STATUS_SUBMITTED);
            myPendingAmount = ExpenseClaimGuards.valueOrZero(expenseClaimRepository
                    .sumAmountByTenantIdAndEmployeeIdAndStatus(tenantId, employeeId, ExpenseClaim.STATUS_SUBMITTED));
            myApprovedAmount = ExpenseClaimGuards.valueOrZero(expenseClaimRepository
                    .sumAmountByTenantIdAndEmployeeIdAndStatus(tenantId, employeeId, ExpenseClaim.STATUS_APPROVED));
            myReimbursedAmount = ExpenseClaimGuards.valueOrZero(expenseClaimRepository
                    .sumAmountByTenantIdAndEmployeeIdAndStatus(tenantId, employeeId, ExpenseClaim.STATUS_REIMBURSED));
        }

        // Workspace stats only for read-all/approve callers (all* stay null otherwise).
        Long allPending = null;
        BigDecimal allPendingAmount = null;
        BigDecimal allApprovedAmount = null;
        Long allSubmittedCount = null;
        BigDecimal allReimbursedAmount = null;
        if (canReadAllScope) {
            allPending = expenseClaimRepository
                    .countByTenantIdAndStatusAndDeletedAtIsNull(tenantId, ExpenseClaim.STATUS_SUBMITTED);
            allPendingAmount = ExpenseClaimGuards.valueOrZero(expenseClaimRepository
                    .sumAmountByTenantIdAndStatus(tenantId, ExpenseClaim.STATUS_SUBMITTED));
            allApprovedAmount = ExpenseClaimGuards.valueOrZero(expenseClaimRepository
                    .sumAmountByTenantIdAndStatus(tenantId, ExpenseClaim.STATUS_APPROVED));
            // Everything that has entered the workflow (drafts were never submitted).
            allSubmittedCount = expenseClaimRepository
                    .countByTenantIdAndStatusInAndDeletedAtIsNull(tenantId, SUBMITTED_ONWARDS);
            allReimbursedAmount = ExpenseClaimGuards.valueOrZero(expenseClaimRepository
                    .sumAmountByTenantIdAndStatus(tenantId, ExpenseClaim.STATUS_REIMBURSED));
        }

        ExpenseStats stats = new ExpenseStats(
                myPending, myPendingAmount, myApprovedAmount, myReimbursedAmount,
                allPending, allPendingAmount, allApprovedAmount, allSubmittedCount, allReimbursedAmount);
        return new ExpenseClaimListResponse(rows, total, page, pageSize, stats);
    }

    // ------------------------------------------------------------------
    // Get by id
    // ------------------------------------------------------------------

    @Override
    public ExpenseClaimDTO getExpenseClaim(ExpenseActorContext ctx, String id) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        ExpenseClaim claim = findClaim(id, tenantId);
        ExpenseClaimGuards.assertCanReadClaim(ctx, claim, PERM_READ_ALL, PERM_APPROVE);
        return ExpenseClaimMapper.toDTO(claim, profileById(tenantId, claim.getEmployeeId()));
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public ExpenseClaimDTO createExpenseClaim(ExpenseActorContext ctx, CreateExpenseClaimRequest body) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        ExpenseClaimGuards.requireEmployeeProfile(ctx);
        if (body == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Expense claim details are required.");
        }
        ExpenseClaimGuards.ValidatedCreate validated = ExpenseClaimGuards.validateCreateRequest(body,
                com.workzenhr.platform.tenant.TenantDates.today(tenantId));

        ExpenseClaim claim = ExpenseClaimMapper.newClaim(
                tenantId, ctx.employeeId(), body, validated.title(), validated.category());

        // Issue #115: a create straight into SUBMITTED has no receipt yet, so
        // the policy's receipt-mandatory rule is enforced here exactly as on
        // the submit action. Over-limit amounts only warn in the UI.
        if (ExpenseClaim.STATUS_SUBMITTED.equals(claim.getStatus())) {
            assertReceiptGate(ctx, claim);
            claim.setSubmittedAt(Instant.now());
        }

        ExpenseClaim saved = expenseClaimRepository.save(claim);
        ExpenseClaim persisted = saved != null ? saved : claim;
        // Creating straight into SUBMITTED (the create form's "submit now")
        // routes through the same chain as the separate submit action.
        if (ExpenseClaim.STATUS_SUBMITTED.equals(persisted.getStatus())) {
            startApprovalChainIfConfigured(ctx, tenantId, persisted);
        }
        return ExpenseClaimMapper.toDTO(persisted, profileById(tenantId, persisted.getEmployeeId()));
    }

    // ------------------------------------------------------------------
    // Actions (patch)
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public ExpenseClaimDTO applyExpenseClaimAction(
            ExpenseActorContext ctx, String id, ExpenseClaimActionRequest body) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        String action = ExpenseClaimGuards.requireAction(body);

        ExpenseClaim claim = findClaim(id, tenantId);
        ExpenseClaimGuards.assertNotSelfApproval(ctx, action, claim);
        ExpenseClaimGuards.TransitionPlan plan = ExpenseClaimGuards.planTransition(ctx, action, claim, body);

        // Issue #115: the receipt-mandatory policy is checked at submit (entry),
        // not at approval. Payroll hand-off fields are validated up front so a
        // bad month never leaves a half-applied reimbursement.
        if ("submit".equals(action)) {
            assertReceiptGate(ctx, claim);
        }
        boolean includeInPayroll = "reimburse".equals(action) && Boolean.TRUE.equals(body.includeInPayroll());
        String payrollMonth = includeInPayroll ? ExpenseClaimGuards.requirePayrollMonth(body.payrollMonth()) : null;

        // Approval chain: an approver decision is recorded on the current step
        // first. A non-final approval keeps the claim SUBMITTED and reports the
        // level still owed; only the engine's final APPROVED (or any REJECTED)
        // performs the status transition below.
        if ("approve".equals(action) || "reject".equals(action)) {
            ApprovalChainPort chainPort = approvalChainPort();
            if (chainPort != null && chainPort.hasChain(tenantId, ENTITY_TYPE, claim.getId())) {
                ApprovalChainPort.DecisionResult chain = chainPort.decide(
                        new ApprovalChainPort.DecisionRequest(tenantId, ENTITY_TYPE, claim.getId(),
                                ctx.actorUserId(), ctx.actorEmail(), ctx.actorRole(), action,
                                body == null ? null : body.reviewNote()));
                if (chain.outcome() == ApprovalChainPort.Outcome.CONTINUE) {
                    return ExpenseClaimMapper.toDTO(claim, true, chain.nextLevel(),
                            profileById(tenantId, claim.getEmployeeId()));
                }
            }
        }

        int transitioned = expenseClaimRepository.transitionStatus(
                claim.getId(), tenantId, plan.expectedStatus(), plan.newStatus(),
                plan.approverEmail(), plan.reviewNote(), plan.decidedAt(), plan.reimbursedAt());
        if (transitioned != 1) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "The claim changed state meanwhile; refresh and retry.");
        }

        // The guarded bulk update is authoritative (and clearAutomatically
        // detaches the entity); reflect it locally so the response DTO matches.
        claim.setStatus(plan.newStatus());
        claim.setApproverEmail(plan.approverEmail());
        claim.setReviewNote(plan.reviewNote());
        claim.setDecidedAt(plan.decidedAt());
        claim.setReimbursedAt(plan.reimbursedAt());

        // Issue #115: the guarded transition does not carry the workflow entry
        // timestamp or the payroll hand-off; they are separate guarded writes
        // in the same transaction (zero rows = concurrent change, roll back).
        if ("submit".equals(action)) {
            Instant submittedAt = Instant.now();
            if (expenseClaimRepository.markSubmitted(claim.getId(), tenantId, submittedAt) != 1) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "The claim changed state meanwhile; refresh and retry.");
            }
            claim.setSubmittedAt(submittedAt);
        }
        if ("reimburse".equals(action)) {
            if (expenseClaimRepository.updatePayrollInclusion(
                    claim.getId(), tenantId, includeInPayroll, payrollMonth) != 1) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "The claim changed state meanwhile; refresh and retry.");
            }
            claim.setIncludeInPayroll(includeInPayroll);
            claim.setPayrollMonth(payrollMonth);
        }

        if (!"submit".equals(action)) {
            // The claimant learns the outcome of every approver/reimburse decision.
            sideEffects.notifyClaimant(ctx, claim, plan.newStatus(), plan.reviewNote());
        } else {
            // Submitting routes the claim through the tenant's EXPENSE approval
            // chain when one is configured (no chain = unchanged behaviour).
            startApprovalChainIfConfigured(ctx, tenantId, claim);
        }
        sideEffects.audit(ctx, "expense.claim." + action, claim);
        return ExpenseClaimMapper.toDTO(claim, profileById(tenantId, claim.getEmployeeId()));
    }

    // ------------------------------------------------------------------
    // Delete
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public void deleteExpenseClaim(ExpenseActorContext ctx, String id) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        ExpenseClaim claim = findClaim(id, tenantId);
        ExpenseClaimGuards.assertCanDelete(ctx, claim);
        int deleted = expenseClaimRepository.softDeleteDraft(
                claim.getId(), tenantId, claim.getEmployeeId(), Instant.now());
        if (deleted != 1) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only draft claims can be deleted.");
        }
    }

    private static final String ENTITY_TYPE = "EXPENSE_CLAIM";

    private ApprovalChainPort approvalChainPort() {
        return approvalChainPortProvider == null ? null : approvalChainPortProvider.getIfAvailable();
    }

    /** Starts the configured EXPENSE chain for a submitted claim (no workflow = no-op). */
    private void startApprovalChainIfConfigured(ExpenseActorContext ctx, String tenantId, ExpenseClaim claim) {
        ApprovalChainPort port = approvalChainPort();
        if (port == null || claim.getId() == null) {
            return;
        }
        EmployeeDirectoryPort directory = employeeDirectory == null ? null : employeeDirectory.getIfAvailable();
        String departmentId = directory == null || claim.getEmployeeId() == null
                ? null
                : directory.departmentIdOf(tenantId, claim.getEmployeeId()).orElse(null);
        port.start(new ApprovalChainPort.StartRequest(tenantId, "EXPENSE", ENTITY_TYPE,
                claim.getId(), claim.getEmployeeId(), null, null, departmentId));
    }

    // ------------------------------------------------------------------
    // Helpers kept in the facade
    // ------------------------------------------------------------------

    /** Receipt-mandatory policy gate; a no-op when no policy service is wired (unit tests). */
    private void assertReceiptGate(ExpenseActorContext ctx, ExpenseClaim claim) {
        if (expensePolicyService != null) {
            expensePolicyService.assertReceiptGate(ctx, claim.getCategory(),
                    claim.getReceiptKey() != null && !claim.getReceiptKey().isBlank());
        }
    }

    private ExpenseClaim findClaim(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Expense claim not found.");
        }
        return expenseClaimRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Expense claim not found."));
    }

    /** Kept for package callers; delegates to {@link ExpenseClaimMapper#toDTO}. */
    static ExpenseClaimDTO toDTO(ExpenseClaim c) {
        return ExpenseClaimMapper.toDTO(c);
    }
}
