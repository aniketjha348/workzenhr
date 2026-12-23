package com.workzenhr.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.application.AttendanceCorrectionDTO;
import com.workzenhr.modules.attendance.application.AttendanceCorrectionService;
import com.workzenhr.modules.attendance.application.CorrectionActorContext;
import com.workzenhr.modules.attendance.application.CorrectionCreateRequest;
import com.workzenhr.modules.attendance.application.CorrectionListQuery;
import com.workzenhr.modules.attendance.application.CorrectionReviewRequest;
import com.workzenhr.modules.attendance.application.WfhActionRequest;
import com.workzenhr.modules.attendance.application.WfhActorContext;
import com.workzenhr.modules.attendance.application.WfhCreateRequest;
import com.workzenhr.modules.attendance.application.WfhDecisionResponse;
import com.workzenhr.modules.attendance.application.WfhListResponse;
import com.workzenhr.modules.attendance.application.WfhPolicyResponse;
import com.workzenhr.modules.attendance.application.WfhPolicyUpdateRequest;
import com.workzenhr.modules.attendance.application.WfhQuery;
import com.workzenhr.modules.attendance.application.WfhRequestResponse;
import com.workzenhr.modules.attendance.application.WfhService;
import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import com.workzenhr.modules.attendance.domain.WfhStatus;
import com.workzenhr.modules.auth.application.TenantPermissions;
import com.workzenhr.modules.communications.application.AckResponse;
import com.workzenhr.modules.communications.application.AnnouncementActorContext;
import com.workzenhr.modules.communications.application.AnnouncementCreateResponse;
import com.workzenhr.modules.communications.application.AnnouncementDTO;
import com.workzenhr.modules.communications.application.AnnouncementListResponse;
import com.workzenhr.modules.communications.application.AnnouncementService;
import com.workzenhr.modules.communications.application.CreateAnnouncementRequest;
import com.workzenhr.modules.communications.application.CreatePollRequest;
import com.workzenhr.modules.communications.application.PatchAnnouncementRequest;
import com.workzenhr.modules.communications.application.PatchPollRequest;
import com.workzenhr.modules.communications.application.PollActorContext;
import com.workzenhr.modules.communications.application.PollListResponse;
import com.workzenhr.modules.communications.application.PollResponse;
import com.workzenhr.modules.communications.application.PollService;
import com.workzenhr.modules.communications.application.VotePollRequest;
import com.workzenhr.modules.expenses.application.CreateExpenseClaimRequest;
import com.workzenhr.modules.expenses.application.ExpenseActorContext;
import com.workzenhr.modules.expenses.application.ExpenseClaimActionRequest;
import com.workzenhr.modules.expenses.application.ExpenseClaimDTO;
import com.workzenhr.modules.expenses.application.ExpenseClaimListResponse;
import com.workzenhr.modules.expenses.application.ExpenseClaimService;
import com.workzenhr.modules.expenses.application.ExpenseListQuery;
import com.workzenhr.modules.leave.application.CreateLeaveRequestRequest;
import com.workzenhr.modules.leave.application.CreateLeaveRequestResponse;
import com.workzenhr.modules.leave.application.LeaveActorContext;
import com.workzenhr.modules.leave.application.LeaveRequestActionRequest;
import com.workzenhr.modules.leave.application.LeaveRequestDTO;
import com.workzenhr.modules.leave.application.LeaveRequestDecisionResponse;
import com.workzenhr.modules.leave.application.LeaveRequestListQuery;
import com.workzenhr.modules.leave.application.LeaveRequestListResponse;
import com.workzenhr.modules.leave.application.LeaveRequestService;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * QA-01 acceptance slice: complete HR workflows driven through the real
 * services, repositories and transactions against a Flyway-migrated
 * PostgreSQL, with the tenant role matrix applied through
 * {@link TenantPermissions} (the same resolution a session uses).
 *
 * <p>Covered journeys:
 * <ul>
 *   <li>leave request &rarr; balance reservation &rarr; two-level approval
 *       chain &rarr; ledger/attendance/notification; rejection and cancellation
 *       release the reservation; role matrix and cross-tenant decisions;</li>
 *   <li>expense claim draft/submit &rarr; approval &rarr; reimbursement with
 *       role contexts, self-approval block, list scopes and cross-tenant reads
 *       and writes;</li>
 *   <li>WFH policy &rarr; request &rarr; monthly cap &rarr; cancellation
 *       release &rarr; approval &rarr; notifications, custom-role approval and
 *       cross-tenant decision;</li>
 *   <li>missed punch &rarr; correction request &rarr; approval applies the punch
 *       (rejection leaves it untouched), with self-review and cross-tenant
 *       blocks;</li>
 *   <li>announcements and polls for ALL vs DEPARTMENT audiences: visibility,
 *       acknowledgement/vote idempotency (vote is an upsert), cross-department
 *       denial and tenant isolation.</li>
 * </ul>
 *
 * <p>Opt-in via {@code WORKZENHR_VERIFY_DB_URL} (same contract as the other
 * integration tests); skipped in the default DB-free suite:
 *
 * <pre>{@code
 * docker run -d --rm --name workzenhr-it-db \
 *   -e POSTGRES_PASSWORD=verify -e POSTGRES_DB=workzenhr -p 5547:5432 postgres:16-alpine
 * export WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5547/workzenhr
 * export WORKZENHR_VERIFY_DB_USERNAME=postgres
 * export WORKZENHR_VERIFY_DB_PASSWORD=verify
 * }</pre>
 *
 * <p>Every run uses fresh tenant ids so the suite is residue-tolerant on a
 * reused database; append-only rows (leave ledger, tenant audit) are left in
 * place exactly like the lifecycle integration suite.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class HrWorkflowAcceptanceIntegrationTest {

    private static final String URL = System.getenv("WORKZENHR_VERIFY_DB_URL");
    private static final String USER = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_USERNAME", "postgres");
    private static final String PASSWORD = System.getenv().getOrDefault(
            "WORKZENHR_VERIFY_DB_PASSWORD", "");

    private static final String ZONE = "Asia/Kolkata";
    private static final String ENTITY_LEAVE = "LEAVE_REQUEST";

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> USER);
        registry.add("spring.datasource.password", () -> PASSWORD);
    }

    @Autowired private JdbcTemplate jdbc;
    @Autowired private LeaveRequestService leaveRequestService;
    @Autowired private ExpenseClaimService expenseClaimService;
    @Autowired private WfhService wfhService;
    @Autowired private AttendanceCorrectionService attendanceCorrectionService;
    @Autowired private AnnouncementService announcementService;
    @Autowired private PollService pollService;

    /** Run-scoped ids: append-only tables keep rows, so every run is isolated by id. */
    private String run;
    private String tenant;
    private String tenantB;
    private String deptEng;
    private String deptSales;
    private String empAlice;
    private String empBob;
    private String empCarol;
    private String empHr;
    private String empOwner;
    private String empManager;
    private String userAlice;
    private String userBob;
    private String userCarol;
    private String userHr;
    private String userOwner;
    private String userManager;
    private String leaveType;
    private String empB;
    private String userBHr;

    @BeforeEach
    void seed() {
        run = UUID.randomUUID().toString().substring(0, 8);
        tenant = "t-qa-" + run;
        tenantB = "t-qab-" + run;
        deptEng = "dep-eng-" + run;
        deptSales = "dep-sales-" + run;
        empAlice = "emp-alice-" + run;
        empBob = "emp-bob-" + run;
        empCarol = "emp-carol-" + run;
        empHr = "emp-hr-" + run;
        empOwner = "emp-owner-" + run;
        empManager = "emp-manager-" + run;
        userAlice = "u-alice-" + run;
        userBob = "u-bob-" + run;
        userCarol = "u-carol-" + run;
        userHr = "u-hr-" + run;
        userOwner = "u-owner-" + run;
        userManager = "u-manager-" + run;
        leaveType = "lt-pl-" + run;
        empB = "emp-b-" + run;
        userBHr = "u-b-hr-" + run;

        seedTenant(tenant, "qa-a-" + run);
        seedTenant(tenantB, "qa-b-" + run);
        seedDepartment(tenant, deptEng, "Engineering");
        seedDepartment(tenant, deptSales, "Sales");
        seedEmployee(tenant, empAlice, "EMP-A-" + run, "Alice", "Nair", "alice@qa.test", deptEng);
        seedEmployee(tenant, empBob, "EMP-B-" + run, "Bob", "Verma", "bob@qa.test", deptSales);
        seedEmployee(tenant, empCarol, "EMP-C-" + run, "Carol", "Dias", "carol@qa.test", null);
        seedEmployee(tenant, empHr, "EMP-HR-" + run, "Hema", "Rao", "hr@qa.test", deptEng);
        seedEmployee(tenant, empOwner, "EMP-OW-" + run, "Om", "Shah", "owner@qa.test", deptEng);
        seedEmployee(tenant, empManager, "EMP-DM-" + run, "Dev", "Mehta", "manager@qa.test", deptEng);
        seedEmployee(tenantB, empB, "EMP-BB-" + run, "Bea", "Khan", "bea@qb.test", null);
        seedUser(tenant, userAlice, "alice@qa.test", "EMPLOYEE", empAlice);
        seedUser(tenant, userBob, "bob@qa.test", "EMPLOYEE", empBob);
        seedUser(tenant, userCarol, "carol@qa.test", "EMPLOYEE", empCarol);
        seedUser(tenant, userHr, "hr@qa.test", "HR_ADMIN", empHr);
        seedUser(tenant, userOwner, "owner@qa.test", "OWNER", empOwner);
        seedUser(tenant, userManager, "manager@qa.test", "DEPT_MANAGER", empManager);
        seedUser(tenantB, userBHr, "hr@qb.test", "HR_ADMIN", empB);

        jdbc.update("""
                insert into leave_type (id, tenant_id, name, code, annual_quota, accrual_model,
                    accrual_amount, carry_forward, color_key, is_paid, requires_approval,
                    created_at, updated_at)
                values (?, ?, 'Paid Leave', 'PL', 12, 'UPFRONT', 0, false, 'emerald', true, true,
                    now(), now())
                """, leaveType, tenant);
    }

    @AfterEach
    void cleanUp() {
        if (tenant == null) {
            return;
        }
        // leave_request / leave_type / employee / tenant stay: the append-only
        // leave ledger and tenant audit log reference them (same residue rule
        // as LifecycleFlowIntegrationTest).
        for (String tenantId : List.of(tenant, tenantB)) {
            jdbc.update("delete from notifications where tenant_id = ?", tenantId);
            jdbc.update("delete from announcement_acks where tenant_id = ?", tenantId);
            jdbc.update("delete from poll_votes where tenant_id = ?", tenantId);
            jdbc.update("delete from poll_options where tenant_id = ?", tenantId);
            jdbc.update("delete from polls where tenant_id = ?", tenantId);
            jdbc.update("delete from announcements where tenant_id = ?", tenantId);
            jdbc.update("delete from wfh_request where tenant_id = ?", tenantId);
            jdbc.update("delete from wfh_policy where tenant_id = ?", tenantId);
            jdbc.update("delete from expense_claim where tenant_id = ?", tenantId);
            jdbc.update("delete from leave_balance where tenant_id = ?", tenantId);
            jdbc.update("delete from leave_request_segment where tenant_id = ?", tenantId);
            jdbc.update("delete from attendance_correction where tenant_id = ?", tenantId);
            jdbc.update("delete from attendance_record where tenant_id = ?", tenantId);
            jdbc.update("delete from approval_step where tenant_id = ?", tenantId);
            jdbc.update("delete from approval_workflow where tenant_id = ?", tenantId);
            jdbc.update("delete from session where tenant_id = ?", tenantId);
            jdbc.update("delete from tenant_user where tenant_id = ?", tenantId);
        }
    }

    // ------------------------------------------------------------------ leave

    @Test
    void leaveJourneyReservesApprovesThroughTwoLevelsMarksAttendanceAndReleasesOnRejectAndCancel() {
        seedLeaveWorkflow();

        // --- 1. request -> reservation -> two-level approval -----------------
        LocalDate[] first = leaveWeek(0);
        CreateLeaveRequestResponse created = leaveRequestService.createLeaveRequest(
                leaveActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, empAlice),
                empAlice,
                new CreateLeaveRequestRequest(leaveType, first[0].toString(), first[1].toString(),
                        "Family function"));
        LeaveRequestDTO request = created.request();
        assertThat(request.status()).isEqualTo("PENDING");
        assertThat(request.days()).isEqualByComparingTo("5");
        assertThat(leaveBalance(empAlice, "pending")).isEqualByComparingTo("5");
        assertThat(leaveBalance(empAlice, "used")).isEqualByComparingTo("0");
        assertThat(ledgerCount(empAlice, "REQUESTED", "PENDING")).isEqualTo(1);
        assertThat(approvalSteps(request.id(), "PENDING")).isEqualTo(2);
        assertThat(approvalSteps(request.id(), null)).isEqualTo(2);

        // Level one approves its step only: the request stays PENDING and the
        // next level is reported so the inbox can show who is still owed.
        LeaveRequestDecisionResponse levelOne = leaveRequestService.decideLeaveRequest(
                leaveActor(tenant, "HR_ADMIN", "hr@qa.test", userHr, empHr),
                request.id(), new LeaveRequestActionRequest("approve", "Looks fine"));
        assertThat(levelOne.pendingApproval()).isTrue();
        assertThat(levelOne.nextLevel()).isEqualTo(2);
        assertThat(levelOne.request().status()).isEqualTo("PENDING");
        assertThat(requestStatus(request.id())).isEqualTo("PENDING");

        // Level two finalises: pending -> used, APPROVED ledger pair,
        // ON_LEAVE attendance rows and the decision notification.
        LeaveRequestDecisionResponse levelTwo = leaveRequestService.decideLeaveRequest(
                leaveActor(tenant, "OWNER", "owner@qa.test", userOwner, empOwner),
                request.id(), new LeaveRequestActionRequest("approve", "Approved"));
        assertThat(levelTwo.request().status()).isEqualTo("APPROVED");
        assertThat(leaveBalance(empAlice, "pending")).isEqualByComparingTo("0");
        assertThat(leaveBalance(empAlice, "used")).isEqualByComparingTo("5");
        assertThat(ledgerCount(empAlice, "APPROVED", "PENDING")).isEqualTo(1);
        assertThat(ledgerCount(empAlice, "APPROVED", "USED")).isEqualTo(1);
        assertThat(attendanceOnLeaveCount(empAlice)).isEqualTo(5);
        assertThat(notificationCount(userAlice)).isEqualTo(1);

        // --- 2. rejection releases the reservation --------------------------
        LocalDate[] second = leaveWeek(1);
        LeaveRequestDTO rejected = createLeave(empAlice, second, "Second request");
        leaveRequestService.decideLeaveRequest(
                leaveActor(tenant, "HR_ADMIN", "hr@qa.test", userHr, empHr),
                rejected.id(), new LeaveRequestActionRequest("reject", "Team at capacity"));
        assertThat(requestStatus(rejected.id())).isEqualTo("REJECTED");
        assertThat(leaveBalance(empAlice, "pending")).isEqualByComparingTo("0");
        assertThat(leaveBalance(empAlice, "used")).isEqualByComparingTo("5");
        assertThat(ledgerCount(empAlice, "REJECTED", "PENDING")).isEqualTo(1);
        assertThat(notificationCount(userAlice)).isEqualTo(2);
        assertThat(approvalSteps(rejected.id(), "PENDING")).isZero();

        // --- 3. cancellation releases the reservation -----------------------
        LocalDate[] third = leaveWeek(2);
        LeaveRequestDTO cancelled = createLeave(empAlice, third, "Third request");
        leaveRequestService.decideLeaveRequest(
                leaveActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, empAlice),
                cancelled.id(), new LeaveRequestActionRequest("cancel", null));
        assertThat(requestStatus(cancelled.id())).isEqualTo("CANCELLED");
        assertThat(leaveBalance(empAlice, "pending")).isEqualByComparingTo("0");
        assertThat(ledgerCount(empAlice, "CANCELLED", "PENDING")).isEqualTo(1);
        assertThat(approvalSteps(cancelled.id(), "PENDING")).isZero();

        // --- 4. role matrix + cross-tenant on the same request -------------
        LocalDate[] fourth = leaveWeek(3);
        LeaveRequestDTO pending = createLeave(empAlice, fourth, "Role matrix");

        // The requester may never approve their own request.
        assertBusinessError(() -> leaveRequestService.decideLeaveRequest(
                        leaveActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, empAlice),
                        pending.id(), new LeaveRequestActionRequest("approve", "me")),
                "cannot approve or reject your own");
        // A plain employee has no leave:approve.
        assertBusinessError(() -> leaveRequestService.decideLeaveRequest(
                        leaveActor(tenant, "EMPLOYEE", "bob@qa.test", userBob, empBob),
                        pending.id(), new LeaveRequestActionRequest("approve", "ok")),
                "permission to approve");
        // DEPT_MANAGER holds leave:approve but the direct path still requires
        // an HR/OWNER role (the chain path is the manager route).
        assertBusinessError(() -> leaveRequestService.decideLeaveRequest(
                        leaveActor(tenant, "DEPT_MANAGER", "manager@qa.test", userManager, empManager),
                        pending.id(), new LeaveRequestActionRequest("approve", "ok")),
                "permission to approve");
        // HR_EXECUTIVE has an explicit operational set (no payroll approval,
        // no settings), but the direct leave-decision path still requires an
        // HR_ADMIN/OWNER role, so it is refused here like DEPT_MANAGER.
        assertThat(TenantPermissions.resolve("HR_EXECUTIVE"))
                .isNotEqualTo(TenantPermissions.resolve("EMPLOYEE"))
                .contains("leave:approve")
                .doesNotContain("payroll:approve", "settings:manage");
        assertBusinessError(() -> leaveRequestService.decideLeaveRequest(
                        leaveActor(tenant, "HR_EXECUTIVE", "exec@qa.test", "u-exec-" + run, empHr),
                        pending.id(), new LeaveRequestActionRequest("approve", "ok")),
                "permission to approve");
        // A CUSTOM role granted leave:approve still fails the HR/OWNER gate.
        assertBusinessError(() -> leaveRequestService.decideLeaveRequest(
                        customLeaveActor(tenant, "custom@qa.test", "u-custom-" + run, empBob,
                                List.of("leave:approve")),
                        pending.id(), new LeaveRequestActionRequest("approve", "ok")),
                "permission to approve");
        // Tenant B's HR admin cannot even see tenant A's request.
        assertBusinessError(() -> leaveRequestService.decideLeaveRequest(
                        leaveActor(tenantB, "HR_ADMIN", "hr@qb.test", userBHr, empB),
                        pending.id(), new LeaveRequestActionRequest("approve", "ok")),
                "Leave request not found");

        // List scopes: all/team need leave:read_all; the employee only has mine.
        assertBusinessError(() -> leaveRequestService.listLeaveRequests(
                        leaveActor(tenant, "EMPLOYEE", "bob@qa.test", userBob, empBob), null,
                        new LeaveRequestListQuery("all", null, 1, 15)),
                "permission to view other employees");
        LeaveRequestListResponse hrAll = leaveRequestService.listLeaveRequests(
                leaveActor(tenant, "HR_ADMIN", "hr@qa.test", userHr, empHr), null,
                new LeaveRequestListQuery("all", null, 1, 15));
        assertThat(hrAll.total()).isGreaterThanOrEqualTo(4);
        LeaveRequestListResponse mine = leaveRequestService.listLeaveRequests(
                leaveActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, empAlice), null,
                new LeaveRequestListQuery("mine", null, 1, 15));
        assertThat(mine.total()).isEqualTo(4);

        // The leftover request is cleaned through the requester's own cancel.
        leaveRequestService.decideLeaveRequest(
                leaveActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, empAlice),
                pending.id(), new LeaveRequestActionRequest("cancel", null));
    }

    // ---------------------------------------------------------------- expenses

    @Test
    void expenseJourneyMovesSubmittedClaimThroughApprovalAndReimbursementWithRolesAndTenantIsolation() {
        String today = LocalDate.now(ZoneId.of(ZONE)).toString();
        ExpenseActorContext alice = expenseActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, empAlice);
        ExpenseActorContext bob = expenseActor(tenant, "EMPLOYEE", "bob@qa.test", userBob, empBob);
        ExpenseActorContext manager = expenseActor(tenant, "DEPT_MANAGER", "manager@qa.test", userManager, empManager);
        ExpenseActorContext hr = expenseActor(tenant, "HR_ADMIN", "hr@qa.test", userHr, empHr);
        ExpenseActorContext owner = expenseActor(tenant, "OWNER", "owner@qa.test", userOwner, empOwner);
        ExpenseActorContext tenantBHr = expenseActor(tenantB, "HR_ADMIN", "hr@qb.test", userBHr, empB);

        ExpenseClaimDTO claim = expenseClaimService.createExpenseClaim(alice,
                new CreateExpenseClaimRequest("Client travel", "TRAVEL", today,
                        new BigDecimal("1250.50"), "Train fare", "receipt.pdf", true));
        assertThat(claim.status()).isEqualTo("SUBMITTED");
        assertThat(claim.approverEmail()).isNull();

        // Ownership: the owner and read-all/approver roles can read, a peer cannot.
        assertThat(expenseClaimService.getExpenseClaim(alice, claim.id()).id()).isEqualTo(claim.id());
        assertThat(expenseClaimService.getExpenseClaim(owner, claim.id()).id()).isEqualTo(claim.id());
        assertBusinessError(() -> expenseClaimService.getExpenseClaim(bob, claim.id()),
                "access to this expense claim");

        // Segregation of duties: no self approval, and no decision without
        // expenses:approve.
        assertBusinessCode(() -> expenseClaimService.applyExpenseClaimAction(
                alice, claim.id(), new ExpenseClaimActionRequest("approve", null)), "SELF_APPROVAL");
        assertBusinessError(() -> expenseClaimService.applyExpenseClaimAction(
                bob, claim.id(), new ExpenseClaimActionRequest("approve", null)),
                "permission to decide expense claims");

        ExpenseClaimDTO approved = expenseClaimService.applyExpenseClaimAction(
                manager, claim.id(), new ExpenseClaimActionRequest("approve", "Receipts match"));
        assertThat(approved.status()).isEqualTo("APPROVED");
        assertThat(approved.approverEmail()).isEqualTo("manager@qa.test");
        assertThat(approved.decidedAt()).isNotNull();

        // Reimbursement needs the approver permission (the owner is also
        // blocked by the self-approval rule).
        assertBusinessError(() -> expenseClaimService.applyExpenseClaimAction(
                bob, claim.id(), new ExpenseClaimActionRequest("reimburse", null)),
                "permission to decide expense claims");
        ExpenseClaimDTO reimbursed = expenseClaimService.applyExpenseClaimAction(
                hr, claim.id(), new ExpenseClaimActionRequest("reimburse", null));
        assertThat(reimbursed.status()).isEqualTo("REIMBURSED");
        assertThat(reimbursed.reimbursedAt()).isNotNull();

        // Cross-tenant reads and writes are 404, never a foreign mutation.
        assertBusinessStatus(() -> expenseClaimService.getExpenseClaim(tenantBHr, claim.id()), 404);
        assertBusinessStatus(() -> expenseClaimService.applyExpenseClaimAction(
                tenantBHr, claim.id(), new ExpenseClaimActionRequest("approve", null)), 404);
        assertThat(jdbc.queryForObject("select status from expense_claim where id = ?",
                String.class, claim.id())).isEqualTo("REIMBURSED");

        // List scopes: read-all sees the workspace, a peer's "all" falls back to
        // their own rows, and stats reflect the caller.
        ExpenseClaimListResponse hrAll = expenseClaimService.listExpenseClaims(
                hr, new ExpenseListQuery("all", null, 1, 20));
        assertThat(hrAll.total()).isEqualTo(1);
        assertThat(hrAll.stats().allReimbursedAmount()).isEqualByComparingTo("1250.50");
        ExpenseClaimListResponse bobAll = expenseClaimService.listExpenseClaims(
                bob, new ExpenseListQuery("all", null, 1, 20));
        assertThat(bobAll.total()).isZero();
        ExpenseClaimListResponse aliceMine = expenseClaimService.listExpenseClaims(
                alice, new ExpenseListQuery("mine", null, 1, 20));
        assertThat(aliceMine.total()).isEqualTo(1);
        assertThat(aliceMine.stats().myReimbursedAmount()).isEqualByComparingTo("1250.50");

        // Draft lifecycle: only the owner submits, and submitted claims cannot
        // be deleted.
        ExpenseClaimDTO draft = expenseClaimService.createExpenseClaim(alice,
                new CreateExpenseClaimRequest("Taxi", "LOCAL_TRAVEL", today,
                        new BigDecimal("180.00"), null, null, false));
        assertThat(draft.status()).isEqualTo("DRAFT");
        assertBusinessError(() -> expenseClaimService.applyExpenseClaimAction(
                bob, draft.id(), new ExpenseClaimActionRequest("submit", null)),
                "only submit your own");
        expenseClaimService.applyExpenseClaimAction(
                alice, draft.id(), new ExpenseClaimActionRequest("submit", null));
        assertBusinessStatus(() -> expenseClaimService.deleteExpenseClaim(alice, draft.id()), 409);
    }

    // -------------------------------------------------------------------- WFH

    @Test
    void wfhJourneyAppliesMonthlyPolicyThroughApprovalAndTenantIsolation() {
        WfhActorContext hr = wfhActor(tenant, "HR_ADMIN", "hr@qa.test", userHr, empHr);
        WfhActorContext alice = wfhActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, empAlice);
        WfhActorContext bob = wfhActor(tenant, "EMPLOYEE", "bob@qa.test", userBob, empBob);
        WfhActorContext manager = wfhActor(tenant, "DEPT_MANAGER", "manager@qa.test", userManager, empManager);
        WfhActorContext custom = wfhActor(tenant, "CUSTOM", "custom@qa.test", "u-custom-" + run, empCarol,
                List.of("attendance:approve_wfh"));
        WfhActorContext tenantBHr = wfhActor(tenantB, "HR_ADMIN", "hr@qb.test", userBHr, empB);

        WfhPolicyResponse policy = wfhService.updatePolicy(hr,
                new WfhPolicyUpdateRequest(true, 2, 2, 0, true, true));
        assertThat(policy.policy().enabled()).isTrue();
        assertThat(policy.policy().maxDaysPerMonth()).isEqualTo(2);

        LocalDate monday = wfhMonday();
        WfhRequestResponse first = wfhService.createRequest(alice,
                new WfhCreateRequest(monday, monday.plusDays(1), false, "Home internet install"));
        assertThat(first.request().status()).isEqualTo(WfhStatus.PENDING);
        assertThat(first.request().days()).isEqualByComparingTo("2");
        assertThat(notificationCount(userAlice)).isEqualTo(1);

        // The monthly cap counts PENDING reservations, not just approvals.
        assertThatThrownBy(() -> wfhService.createRequest(alice,
                new WfhCreateRequest(monday.plusDays(2), monday.plusDays(2), false, "Doctor")))
                .hasMessageContaining("per month");

        // Cancellation releases the month's reservation.
        WfhDecisionResponse cancelled = wfhService.decideRequest(alice, first.request().id(),
                new WfhActionRequest("cancel", null));
        assertThat(cancelled.request().status()).isEqualTo(WfhStatus.CANCELLED);

        WfhRequestResponse second = wfhService.createRequest(alice,
                new WfhCreateRequest(monday.plusDays(2), monday.plusDays(3), false, "Family"));
        assertThat(second.request().days()).isEqualByComparingTo("2");

        // Self approval is blocked; a plain employee cannot review.
        assertThatThrownBy(() -> wfhService.decideRequest(alice, second.request().id(),
                new WfhActionRequest("approve", null)))
                .hasMessageContaining("cannot approve or reject your own");
        assertBusinessError(() -> wfhService.decideRequest(bob, second.request().id(),
                new WfhActionRequest("approve", null)), "permission to review work from home");

        WfhDecisionResponse approved = wfhService.decideRequest(manager, second.request().id(),
                new WfhActionRequest("approve", "Fine"));
        assertThat(approved.request().status()).isEqualTo(WfhStatus.APPROVED);
        assertThat(approved.request().approverEmail()).isEqualTo("manager@qa.test");
        assertThat(notificationCount(userAlice)).isEqualTo(3);

        // APPROVED days also count against the month.
        assertThatThrownBy(() -> wfhService.createRequest(alice,
                new WfhCreateRequest(monday.plusDays(4), monday.plusDays(4), true, "Half day")))
                .hasMessageContaining("per month");

        // The cap is per employee: a colleague can still request.
        WfhRequestResponse bobWeek = wfhService.createRequest(bob,
                new WfhCreateRequest(monday.plusDays(2), monday.plusDays(3), false, "Home"));
        assertThat(bobWeek.request().status()).isEqualTo(WfhStatus.PENDING);

        // A CUSTOM role holding attendance:approve_wfh can decide directly.
        WfhDecisionResponse customApproved = wfhService.decideRequest(custom, bobWeek.request().id(),
                new WfhActionRequest("approve", null));
        assertThat(customApproved.request().status()).isEqualTo(WfhStatus.APPROVED);

        // Cross-tenant decision is a 404 and never mutates the foreign row.
        assertBusinessStatus(() -> wfhService.decideRequest(tenantBHr, bobWeek.request().id(),
                new WfhActionRequest("approve", null)), 404);
        assertThat(jdbc.queryForObject("select status from wfh_request where id = ?",
                String.class, bobWeek.request().id())).isEqualTo("APPROVED");

        // Listing: all-scope needs read_all/approve; the employee only sees mine.
        WfhListResponse hrAll = wfhService.listRequests(hr, new WfhQuery("all", null, 1, 20));
        // alice: cancelled + approved; bob: approved.
        assertThat(hrAll.total()).isEqualTo(3);
        assertBusinessError(() -> wfhService.listRequests(bob, new WfhQuery("all", null, 1, 20)),
                "permission to view all work from home");
        assertThat(wfhService.listRequests(bob, new WfhQuery("mine", null, 1, 20)).total()).isEqualTo(1);

        // A disabled policy blocks new requests.
        wfhService.updatePolicy(hr, new WfhPolicyUpdateRequest(false, null, null, null, null, null));
        LocalDate nextMonday = monday.plusWeeks(1);
        assertThatThrownBy(() -> wfhService.createRequest(alice,
                new WfhCreateRequest(nextMonday, nextMonday, false, "Next week")))
                .hasMessageContaining("disabled");
    }

    // -------------------------------------------------- attendance corrections

    @Test
    void missedPunchCorrectionJourneyAppliesThroughApprovalAndStaysTenantScoped() {
        LocalDate day = LocalDate.now(ZoneId.of(ZONE)).minusDays(1);
        String missedRecord = "ar-missed-" + run;
        String rejectedRecord = "ar-rejected-" + run;
        seedAttendanceRecord(missedRecord, empAlice, day, day.atTime(9, 30), null, "LATE");
        seedAttendanceRecord(rejectedRecord, empCarol, day, day.atTime(10, 0), null, "LATE");

        CorrectionActorContext alice = correctionActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, empAlice);
        CorrectionActorContext carol = correctionActor(tenant, "EMPLOYEE", "carol@qa.test", userCarol, empCarol);
        CorrectionActorContext bob = correctionActor(tenant, "EMPLOYEE", "bob@qa.test", userBob, empBob);
        CorrectionActorContext hr = correctionActor(tenant, "HR_ADMIN", "hr@qa.test", userHr, empHr);
        CorrectionActorContext tenantBHr =
                correctionActor(tenantB, "HR_ADMIN", "hr@qb.test", userBHr, empB);

        AttendanceCorrectionDTO correction = attendanceCorrectionService.createCorrection(alice,
                new CorrectionCreateRequest(missedRecord, null, day.atTime(18, 30),
                        "Forgot to punch out", "https://evidence.test/shot.png"));
        assertThat(correction.status()).isEqualTo(CorrectionStatus.PENDING);
        assertThat(correction.evidenceUrl()).isEqualTo("https://evidence.test/shot.png");
        assertThat(jdbc.queryForObject("select correction_status from attendance_record where id = ?",
                String.class, missedRecord)).isEqualTo("PENDING");

        // One pending correction per record, and only the record's owner may ask.
        assertBusinessError(() -> attendanceCorrectionService.createCorrection(alice,
                new CorrectionCreateRequest(missedRecord, null, day.atTime(19, 0), "Again")),
                "already awaiting review");
        assertBusinessError(() -> attendanceCorrectionService.createCorrection(bob,
                new CorrectionCreateRequest(missedRecord, null, day.atTime(19, 0), "Not mine")),
                "Attendance record not found");

        // Tenant B cannot see or review tenant A's correction.
        assertBusinessError(() -> attendanceCorrectionService.reviewCorrection(tenantBHr,
                correction.id(), new CorrectionReviewRequest("approve", null)),
                "Correction request not found");

        // Nobody decides their own correction.
        assertBusinessError(() -> attendanceCorrectionService.reviewCorrection(alice,
                correction.id(), new CorrectionReviewRequest("approve", null)),
                "cannot approve or reject your own");

        // Approval applies the corrected punch and recomputes the record.
        AttendanceCorrectionDTO approved = attendanceCorrectionService.reviewCorrection(hr,
                correction.id(), new CorrectionReviewRequest("approve", "Verified"));
        assertThat(approved.status()).isEqualTo(CorrectionStatus.APPROVED);
        assertThat(jdbc.queryForObject("select check_out from attendance_record where id = ?",
                LocalDateTime.class, missedRecord)).isEqualTo(day.atTime(18, 30));
        assertThat(jdbc.queryForObject("select correction_status from attendance_record where id = ?",
                String.class, missedRecord)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("select worked_minutes from attendance_record where id = ?",
                Integer.class, missedRecord)).isNotNull();

        // Rejection changes only the statuses: the punch stays missing.
        AttendanceCorrectionDTO rejectedRequest = attendanceCorrectionService.createCorrection(carol,
                new CorrectionCreateRequest(rejectedRecord, null, day.atTime(19, 0), "Missed punch"));
        AttendanceCorrectionDTO rejected = attendanceCorrectionService.reviewCorrection(hr,
                rejectedRequest.id(), new CorrectionReviewRequest("reject", "Please attach evidence"));
        assertThat(rejected.status()).isEqualTo(CorrectionStatus.REJECTED);
        assertThat(jdbc.queryForObject("select check_out from attendance_record where id = ?",
                LocalDateTime.class, rejectedRecord)).isNull();

        // List scope: read-all sees the tenant queue, a peer only their own rows.
        assertThat(attendanceCorrectionService.listCorrections(hr,
                new CorrectionListQuery(null, 1, 50)).total()).isEqualTo(2);
        assertThat(attendanceCorrectionService.listCorrections(bob,
                new CorrectionListQuery(null, 1, 50)).total()).isZero();
        assertThat(attendanceCorrectionService.listCorrections(alice,
                new CorrectionListQuery(null, 1, 50)).total()).isEqualTo(1);
    }

    // ------------------------------------------------------- announcements/polls

    @Test
    void announcementsAndPollsHonourAllVersusDepartmentAudiencesAndTenantIsolation() {
        AnnouncementActorContext hr = announcementActor(tenant, "HR_ADMIN", "hr@qa.test", userHr, deptEng);
        AnnouncementActorContext alice = announcementActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, deptEng);
        AnnouncementActorContext bob = announcementActor(tenant, "EMPLOYEE", "bob@qa.test", userBob, deptSales);
        AnnouncementActorContext carol = announcementActor(tenant, "EMPLOYEE", "carol@qa.test", userCarol, null);
        AnnouncementActorContext tenantBHr = announcementActor(tenantB, "HR_ADMIN", "hr@qb.test", userBHr, null);

        AnnouncementCreateResponse all = announcementService.createAnnouncement(hr,
                new CreateAnnouncementRequest("Town hall", "All hands on Monday", "ALL", deptEng,
                        "HIGH", false, null));
        assertThat(all.announcement().audience()).isEqualTo("ALL");
        // The ALL audience never carries a department, even when one is sent.
        assertThat(all.announcement().departmentId()).isNull();
        AnnouncementCreateResponse eng = announcementService.createAnnouncement(hr,
                new CreateAnnouncementRequest("Eng standup", "Engineers only", "DEPARTMENT", deptEng,
                        null, false, null));
        AnnouncementCreateResponse sales = announcementService.createAnnouncement(hr,
                new CreateAnnouncementRequest("Sales kickoff", "Sales only", "DEPARTMENT", deptSales,
                        null, false, null));

        // ALL reaches every department; DEPARTMENT only the matching one.
        assertThat(announcementIds(alice)).containsExactlyInAnyOrder(
                all.announcement().id(), eng.announcement().id());
        assertThat(announcementIds(bob)).containsExactlyInAnyOrder(
                all.announcement().id(), sales.announcement().id());
        assertThat(announcementIds(carol)).containsExactly(all.announcement().id());
        assertThat(announcementIds(tenantBHr)).isEmpty();

        // Acknowledgement is idempotent and visibility-checked.
        AckResponse ack = announcementService.ackAnnouncement(alice, eng.announcement().id());
        assertThat(ack.ackCount()).isEqualTo(1);
        assertThat(announcementService.ackAnnouncement(alice, eng.announcement().id()).ackCount())
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from announcement_acks where announcement_id = ?",
                Integer.class, eng.announcement().id())).isEqualTo(1);
        assertBusinessError(() -> announcementService.ackAnnouncement(bob, eng.announcement().id()),
                "not visible to you");

        // Pin/delete is author-or-announcements:write.
        assertBusinessError(() -> announcementService.patchAnnouncement(bob, eng.announcement().id(),
                new PatchAnnouncementRequest(true)), "Only the author");
        assertThat(announcementService.patchAnnouncement(hr, eng.announcement().id(),
                new PatchAnnouncementRequest(true)).announcement().pinned()).isTrue();
        announcementService.deleteAnnouncement(hr, all.announcement().id());
        assertThat(announcementIds(alice)).doesNotContain(all.announcement().id());

        // --- polls: the same audience rule --------------------------------
        PollActorContext hrPoll = pollActor(tenant, "HR_ADMIN", "hr@qa.test", userHr, deptEng);
        PollActorContext alicePoll = pollActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, deptEng);
        PollActorContext bobPoll = pollActor(tenant, "EMPLOYEE", "bob@qa.test", userBob, deptSales);
        PollActorContext tenantBHrPoll = pollActor(tenantB, "HR_ADMIN", "hr@qb.test", userBHr, null);

        PollResponse allPoll = pollService.createPoll(hrPoll, new CreatePollRequest(
                "Where should the offsite be?", null, List.of("Goa", "Jaipur"), "ALL", deptEng,
                false, null));
        PollResponse engPoll = pollService.createPoll(hrPoll, new CreatePollRequest(
                "Which stack for the hackathon?", null, List.of("Java", "TypeScript"), "DEPARTMENT",
                deptEng, false, null));

        assertThat(pollIds(alicePoll)).containsExactlyInAnyOrder(
                allPoll.poll().id(), engPoll.poll().id());
        assertThat(pollIds(bobPoll)).containsExactly(allPoll.poll().id());
        assertThat(pollIds(tenantBHrPoll)).isEmpty();

        String firstOption = engPoll.poll().options().get(0).id();
        String secondOption = engPoll.poll().options().get(1).id();
        PollResponse voted = pollService.votePoll(alicePoll, engPoll.poll().id(),
                new VotePollRequest(firstOption));
        assertThat(voted.poll().myVoteOptionId()).isEqualTo(firstOption);
        // Re-voting changes the vote (upsert), never a second row.
        PollResponse changed = pollService.votePoll(alicePoll, engPoll.poll().id(),
                new VotePollRequest(secondOption));
        assertThat(changed.poll().myVoteOptionId()).isEqualTo(secondOption);
        assertThat(changed.poll().totalVotes()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from poll_votes where poll_id = ? and user_id = ?",
                Integer.class, engPoll.poll().id(), userAlice)).isEqualTo(1);
        assertBusinessError(() -> pollService.votePoll(bobPoll, engPoll.poll().id(),
                new VotePollRequest(firstOption)), "not visible to you");

        // A closed poll refuses further votes.
        pollService.patchPoll(hrPoll, engPoll.poll().id(), new PatchPollRequest("close"));
        assertBusinessStatus(() -> pollService.votePoll(alicePoll, engPoll.poll().id(),
                new VotePollRequest(firstOption)), 409);

        // Duplicate options are rejected before persistence.
        assertThatThrownBy(() -> pollService.createPoll(hrPoll, new CreatePollRequest(
                "Pick one option please", null, List.of("Same", "same"), "ALL", null, false, null)))
                .hasMessageContaining("unique");
    }

    // ---------------------------------------------------------------- fixtures

    private void seedTenant(String tenantId, String slug) {
        jdbc.update("""
                insert into tenant (id, name, slug, status, owner_email, owner_name, brand_color,
                    timezone, weekly_off_days, leave_year_type, leave_year_start_month,
                    allow_cross_year_leave, domain_verified, created_at, updated_at)
                values (?, 'QA Acceptance Co', ?, 'ACTIVE', 'owner@qa.test', 'Owner', '#059669',
                    'Asia/Kolkata', array[0,6], 'CALENDAR', 1, true, false, now(), now())
                """, tenantId, slug);
    }

    private void seedDepartment(String tenantId, String id, String name) {
        jdbc.update("""
                insert into department (id, tenant_id, name, created_at, updated_at)
                values (?, ?, ?, now(), now())
                """, id, tenantId, name);
    }

    private void seedEmployee(String tenantId, String id, String code, String first, String last,
                              String email, String departmentId) {
        jdbc.update("""
                insert into employee (id, tenant_id, first_name, last_name, employee_code, email,
                    country, employment_status, employment_type, joining_date, department_id,
                    eps_eligible, pf_exempt)
                values (?, ?, ?, ?, ?, ?, 'IN', 'ACTIVE', 'FULL_TIME', '2026-01-01', ?, false, false)
                """, id, tenantId, first, last, code, email, departmentId);
    }

    private void seedUser(String tenantId, String id, String email, String role, String employeeId) {
        jdbc.update("""
                insert into tenant_user (id, tenant_id, email, password_hash, role, status,
                    employee_id, created_at, updated_at)
                values (?, ?, ?, 'x', ?, 'ACTIVE', ?, now(), now())
                """, id, tenantId, email, role, employeeId);
    }

    private void seedAttendanceRecord(String id, String employeeId, LocalDate date,
                                      LocalDateTime checkIn, LocalDateTime checkOut, String status) {
        jdbc.update("""
                insert into attendance_record (id, tenant_id, employee_id, date, check_in, check_out,
                    break_minutes, late_minutes, overtime_minutes, source, status, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 0, 0, 0, 'WEB', ?, now(), now())
                """, id, tenant, employeeId, date, checkIn, checkOut, status);
    }

    private void seedLeaveWorkflow() {
        jdbc.update("""
                insert into approval_workflow (id, tenant_id, module, name, levels, is_active,
                    created_at, updated_at)
                values (?, ?, 'LEAVE', 'QA two-level leave flow', ?, true, now(), now())
                """, "wf-qa-" + run, tenant,
                """
                [{"order":1,"approverType":"ROLE","approverRole":"HR_ADMIN"},
                 {"order":2,"approverType":"ROLE","approverRole":"OWNER"}]
                """);
    }

    // ------------------------------------------------------------- contexts

    private LeaveActorContext leaveActor(String tenantId, String role, String email,
                                         String userId, String employeeId) {
        return new LeaveActorContext(tenantId, email, role, userId, employeeId,
                TenantPermissions.resolve(role), List.of(0, 6), ZONE, "CALENDAR", 1, true);
    }

    private LeaveActorContext customLeaveActor(String tenantId, String email, String userId,
                                               String employeeId, List<String> grants) {
        return new LeaveActorContext(tenantId, email, "CUSTOM", userId, employeeId,
                TenantPermissions.resolve("CUSTOM", grants), List.of(0, 6), ZONE,
                "CALENDAR", 1, true);
    }

    private ExpenseActorContext expenseActor(String tenantId, String role, String email,
                                             String userId, String employeeId) {
        return new ExpenseActorContext(tenantId, email, role, userId, employeeId,
                TenantPermissions.resolve(role));
    }

    private WfhActorContext wfhActor(String tenantId, String role, String email,
                                     String userId, String employeeId) {
        return new WfhActorContext(tenantId, email, role, userId, employeeId,
                TenantPermissions.resolve(role));
    }

    private WfhActorContext wfhActor(String tenantId, String role, String email,
                                     String userId, String employeeId, List<String> grants) {
        return new WfhActorContext(tenantId, email, role, userId, employeeId,
                TenantPermissions.resolve(role, grants));
    }

    private AnnouncementActorContext announcementActor(String tenantId, String role, String email,
                                                       String userId, String departmentId) {
        return new AnnouncementActorContext(tenantId, email, role, userId, departmentId,
                TenantPermissions.resolve(role));
    }

    private PollActorContext pollActor(String tenantId, String role, String email,
                                       String userId, String departmentId) {
        return new PollActorContext(tenantId, email, role, userId, departmentId);
    }

    private CorrectionActorContext correctionActor(String tenantId, String role, String email,
                                                   String userId, String employeeId) {
        return new CorrectionActorContext(tenantId, email, role, userId, employeeId,
                TenantPermissions.resolve(role));
    }

    // -------------------------------------------------------------- helpers

    private LeaveRequestDTO createLeave(String employeeId, LocalDate[] range, String reason) {
        return leaveRequestService.createLeaveRequest(
                leaveActor(tenant, "EMPLOYEE", "alice@qa.test", userAlice, employeeId), employeeId,
                new CreateLeaveRequestRequest(leaveType, range[0].toString(), range[1].toString(),
                        reason)).request();
    }

    private String requestStatus(String id) {
        return jdbc.queryForObject("select status from leave_request where id = ?", String.class, id);
    }

    private BigDecimal leaveBalance(String employeeId, String column) {
        return jdbc.queryForObject("select coalesce(sum(" + column + "), 0) from leave_balance"
                + " where tenant_id = ? and employee_id = ?", BigDecimal.class, tenant, employeeId);
    }

    private int ledgerCount(String employeeId, String type, String bucket) {
        return jdbc.queryForObject("select count(*) from leave_ledger_entry where tenant_id = ?"
                        + " and employee_id = ? and type = ? and bucket = ?",
                Integer.class, tenant, employeeId, type, bucket);
    }

    private int attendanceOnLeaveCount(String employeeId) {
        return jdbc.queryForObject("select count(*) from attendance_record where tenant_id = ?"
                + " and employee_id = ? and status = 'ON_LEAVE'", Integer.class, tenant, employeeId);
    }

    private int notificationCount(String userId) {
        return jdbc.queryForObject("select count(*) from notifications where tenant_id = ?"
                + " and user_id = ?", Integer.class, tenant, userId);
    }

    private int approvalSteps(String entityId, String status) {
        String sql = "select count(*) from approval_step where tenant_id = ? and entity_type = ?"
                + " and entity_id = ?" + (status == null ? "" : " and status = ?");
        return status == null
                ? jdbc.queryForObject(sql, Integer.class, tenant, ENTITY_LEAVE, entityId)
                : jdbc.queryForObject(sql, Integer.class, tenant, ENTITY_LEAVE, entityId, status);
    }

    private List<String> announcementIds(AnnouncementActorContext ctx) {
        AnnouncementListResponse page = announcementService.listAnnouncements(ctx, 1, 100);
        return page.rows().stream().map(AnnouncementDTO::id).toList();
    }

    private List<String> pollIds(PollActorContext ctx) {
        PollListResponse page = pollService.listPolls(ctx);
        return page.polls().stream().map(dto -> dto.id()).toList();
    }

    /**
     * Monday of a Mon-Fri week whose whole span stays inside one leave year
     * (five consecutive weeks fit), so every scenario in the leave journey is
     * single-segment and non-overlapping regardless of today's date.
     */
    private static LocalDate[] leaveWeek(int index) {
        LocalDate monday = LocalDate.now(ZoneId.of(ZONE)).plusDays(1);
        while (monday.getDayOfWeek() != DayOfWeek.MONDAY
                || monday.plusWeeks(4).plusDays(4).getYear() != monday.getYear()) {
            monday = monday.plusDays(1);
        }
        LocalDate start = monday.plusWeeks(index);
        return new LocalDate[]{start, start.plusDays(4)};
    }

    /** Monday of a Mon-Fri week fully inside one calendar month (WFH monthly cap). */
    private static LocalDate wfhMonday() {
        LocalDate monday = LocalDate.now(ZoneId.of(ZONE)).plusDays(1);
        while (monday.getDayOfWeek() != DayOfWeek.MONDAY
                || monday.plusDays(4).getMonth() != monday.getMonth()) {
            monday = monday.plusDays(1);
        }
        return monday;
    }

    private static void assertBusinessError(ThrowingCallable call, String messagePart) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getMessage()).contains(messagePart));
    }

    private static void assertBusinessStatus(ThrowingCallable call, int status) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.status()).isEqualTo(status));
    }

    private static void assertBusinessCode(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.errorCode()).isEqualTo(code));
    }
}
