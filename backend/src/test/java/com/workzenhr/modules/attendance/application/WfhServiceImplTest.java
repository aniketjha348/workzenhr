package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.WfhPolicy;
import com.workzenhr.modules.attendance.domain.WfhRequest;
import com.workzenhr.modules.attendance.domain.WfhStatus;
import com.workzenhr.modules.attendance.infrastructure.HolidayRepository;
import com.workzenhr.modules.attendance.infrastructure.WfhPolicyRepository;
import com.workzenhr.modules.attendance.infrastructure.WfhRequestRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.EmployeeLeaveOverlapPort;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.EmployeeWfhRequestLockPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import com.workzenhr.platform.tenant.WfhAttendanceMarkingPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Work From Home workflow (issue #64): server-side policy validation, date
 * conflict checks, approval-chain lifecycle, cancellation, permissions,
 * audit and notifications.
 */
@ExtendWith(MockitoExtension.class)
class WfhServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";
    // 2026-12-17 04:00 UTC = 09:30 IST (Thursday)
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T04:00:00Z"), ZoneOffset.UTC);

    @Mock
    private WfhRequestRepository requestRepository;
    @Mock
    private WfhPolicyRepository policyRepository;
    @Mock
    private HolidayRepository holidayRepository;
    @Mock
    private ApprovalChainPort chainPort;
    @Mock
    private EmployeeDirectoryPort directory;
    @Mock
    private EmployeeWfhRequestLockPort employeeWfhRequestLockPort;
    @Mock
    private EmployeeLeaveOverlapPort leaveOverlap;
    @Mock
    private TenantAuditPort auditPort;
    @Mock
    private EmployeeNotificationPort notificationPort;
    @Mock
    private TenantProfilePort tenantProfilePort;
    @Mock
    private WfhAttendanceMarkingPort wfhAttendanceMarkingPort;

    private WfhServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new WfhServiceImpl(requestRepository, policyRepository, holidayRepository, CLOCK,
                employeeWfhRequestLockPort, chainPort, directory, leaveOverlap, auditPort, notificationPort, tenantProfilePort);
        service.setWfhAttendanceMarkingPort(wfhAttendanceMarkingPort);
        lenient().when(policyRepository.findByTenantId(TENANT)).thenReturn(Optional.empty());
        lenient().when(employeeWfhRequestLockPort.lockEmployeeForWfhRequest(TENANT, EMPLOYEE)).thenReturn(true);
        lenient().when(requestRepository.save(any(WfhRequest.class))).thenAnswer(inv -> {
            WfhRequest request = inv.getArgument(0);
            if (request.getId() == null) {
                request.setId("wfh-1");
            }
            return request;
        });
        lenient().when(holidayRepository
                .findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(eq(TENANT), any(), any()))
                .thenReturn(List.of());
        lenient().when(tenantProfilePort.findById(TENANT)).thenReturn(Optional.of(
                new TenantProfile(TENANT, "Acme", null, null, List.of(0), "Asia/Kolkata", null, null, null)));
        lenient().when(directory.summariesById(eq(TENANT), any())).thenReturn(Map.of(
                EMPLOYEE, new EmployeeDirectoryPort.EmployeeSummary(EMPLOYEE, "Aarav Sharma", "ACME-0042")));
        lenient().when(chainPort.start(any())).thenReturn(new ApprovalChainPort.StartResult(false, null, null));
        lenient().when(chainPort.hasChain(TENANT, "WFH_REQUEST", "wfh-1")).thenReturn(false);
    }

    private static WfhActorContext employee() {
        return new WfhActorContext(TENANT, "aarav@acme.test", "EMPLOYEE", "u1", EMPLOYEE,
                List.of("attendance:request_wfh"));
    }

    private static WfhActorContext approver() {
        return new WfhActorContext(TENANT, "hr@acme.test", "HR_ADMIN", "u2", "emp-hr",
                List.of("attendance:approve_wfh", "attendance:read_all", "settings:manage"));
    }

    private static WfhCreateRequest request(LocalDate start, LocalDate end, Boolean halfDay, String reason) {
        return new WfhCreateRequest(start, end, halfDay, reason);
    }

    private void stubPolicy(WfhPolicy policy) {
        when(policyRepository.findByTenantId(TENANT)).thenReturn(Optional.of(policy));
    }

    private static WfhPolicy policy(boolean enabled, int maxPerRequest, int maxPerMonth, int notice,
                                    boolean halfDay, boolean reason) {
        WfhPolicy p = new WfhPolicy(TENANT);
        p.setId("pol-1");
        p.setEnabled(enabled);
        p.setMaxDaysPerRequest(maxPerRequest);
        p.setMaxDaysPerMonth(maxPerMonth);
        p.setMinNoticeDays(notice);
        p.setAllowHalfDay(halfDay);
        p.setRequireReason(reason);
        return p;
    }

    // ------------------------------------------------------------------ create

    @Test
    void createValidRequestCountsWorkingDaysAndEmitsSideEffects() {
        // Mon 2026-12-21 .. Sat 2026-12-26: Sunday excluded from the week but the
        // range ends Saturday, so only a 5-day Mon..Fri week fits the default cap.
        WfhRequestResponse response = service.createRequest(employee(),
                request(LocalDate.parse("2026-12-21"), LocalDate.parse("2026-12-25"), false, "Family visit"));

        WfhRequestDTO dto = response.request();
        assertThat(dto.id()).isEqualTo("wfh-1");
        assertThat(dto.status()).isEqualTo(WfhStatus.PENDING);
        assertThat(dto.days()).isEqualByComparingTo("5");
        assertThat(dto.employeeName()).isEqualTo("Aarav Sharma");
        assertThat(dto.reason()).isEqualTo("Family visit");

        verify(requestRepository).save(any(WfhRequest.class));
        verify(employeeWfhRequestLockPort).lockEmployeeForWfhRequest(TENANT, EMPLOYEE);
        verify(chainPort).start(any(ApprovalChainPort.StartRequest.class));
        verify(auditPort).write(eq(TENANT), eq("aarav@acme.test"), eq("EMPLOYEE"),
                eq("wfh.request.created"), eq("WFH_REQUEST"), eq("wfh-1"), any(), any());
        ArgumentCaptor<EmployeeNotification> notification = ArgumentCaptor.forClass(EmployeeNotification.class);
        verify(notificationPort).notifyEmployee(notification.capture());
        assertThat(notification.getValue().title()).isEqualTo("Work from home request submitted");
        assertThat(notification.getValue().employeeId()).isEqualTo(EMPLOYEE);
    }

    @Test
    void createExcludesHolidaysFromWorkingDays() {
        Holiday holiday = new Holiday();
        holiday.setDate(LocalDate.parse("2026-12-23"));
        holiday.setName("Founders Day");
        when(holidayRepository.findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(
                eq(TENANT), any(), any())).thenReturn(List.of(holiday));

        WfhRequestResponse response = service.createRequest(employee(),
                request(LocalDate.parse("2026-12-21"), LocalDate.parse("2026-12-24"), false, "Work"));

        assertThat(response.request().days()).isEqualByComparingTo("3");
    }

    @Test
    void createRejectsPolicyViolations() {
        LocalDate start = LocalDate.parse("2026-12-21");
        LocalDate end = LocalDate.parse("2026-12-22");

        assertThatThrownBy(() -> service.createRequest(employee(),
                request(LocalDate.parse("2026-12-16"), LocalDate.parse("2026-12-17"), false, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot be in the past");

        stubPolicy(policy(false, 5, 10, 0, true, true));
        assertThatThrownBy(() -> service.createRequest(employee(), request(start, end, false, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("disabled");

        stubPolicy(policy(true, 5, 10, 5, true, true));
        assertThatThrownBy(() -> service.createRequest(employee(), request(start, end, false, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("day(s) notice");

        stubPolicy(policy(true, 1, 10, 0, true, true));
        assertThatThrownBy(() -> service.createRequest(employee(), request(start, end, false, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("per request");

        stubPolicy(policy(true, 5, 1, 0, true, true));
        assertThatThrownBy(() -> service.createRequest(employee(), request(start, end, false, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("per month");

        stubPolicy(policy(true, 5, 10, 0, false, true));
        assertThatThrownBy(() -> service.createRequest(employee(), request(start, end, true, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Half-day");

        stubPolicy(policy(true, 5, 10, 0, true, true));
        assertThatThrownBy(() -> service.createRequest(employee(), request(start, end, true, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("single date");

        assertThatThrownBy(() -> service.createRequest(employee(), request(end, start, false, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("before start date");

        assertThatThrownBy(() -> service.createRequest(employee(), request(start, end, false, "   ")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("reason is required");
    }

    @Test
    void createRejectsDateConflictsWithWfhRequestsAndLeave() {
        LocalDate start = LocalDate.parse("2026-12-21");
        LocalDate end = LocalDate.parse("2026-12-22");
        WfhRequest existing = new WfhRequest(TENANT, EMPLOYEE, start, end);
        when(requestRepository
                .findByTenantIdAndEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        eq(TENANT), eq(EMPLOYEE), any(), eq(end), eq(start)))
                .thenReturn(List.of(existing));
        assertThatThrownBy(() -> service.createRequest(employee(), request(start, end, false, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already have a work from home request");

        when(requestRepository
                .findByTenantIdAndEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        eq(TENANT), eq(EMPLOYEE), any(), eq(end), eq(start)))
                .thenReturn(List.of());
        when(leaveOverlap.hasActiveLeave(TENANT, EMPLOYEE, start, end)).thenReturn(true);
        assertThatThrownBy(() -> service.createRequest(employee(), request(start, end, false, "x")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("leave that overlaps");
    }

    @Test
    void createHalfDayStoresFractionalDayAndMonthlyCapIncludesExistingRequests() {
        LocalDate existingDay = LocalDate.parse("2026-12-21");
        LocalDate requestedDay = LocalDate.parse("2026-12-22");
        WfhRequest existing = new WfhRequest(TENANT, EMPLOYEE, existingDay, existingDay);
        existing.setDays(new BigDecimal("1.00"));
        existing.setStatus(WfhStatus.APPROVED);
        when(requestRepository
                .findByTenantIdAndEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        eq(TENANT), eq(EMPLOYEE), any(),
                        eq(LocalDate.parse("2026-12-31")), eq(LocalDate.parse("2026-12-01"))))
                .thenReturn(List.of(existing));
        when(requestRepository
                .findByTenantIdAndEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        eq(TENANT), eq(EMPLOYEE), any(), eq(requestedDay), eq(requestedDay)))
                .thenReturn(List.of());

        stubPolicy(policy(true, 5, 2, 0, true, false));
        WfhRequestResponse response = service.createRequest(employee(), request(requestedDay, requestedDay, true, null));

        assertThat(response.request().days()).isEqualByComparingTo("0.50");
        assertThat(response.request().halfDay()).isTrue();
        assertThat(response.request().status()).isEqualTo(WfhStatus.PENDING);
    }

    @Test
    void createRequestAppliesMonthlyCapToEveryMonthInTheRequestedRange() {
        stubPolicy(policy(true, 10, 3, 0, true, false));

        assertThatThrownBy(() -> service.createRequest(employee(), request(
                LocalDate.parse("2026-12-30"), LocalDate.parse("2027-01-05"), false, "Cross-month work")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("per month");
    }

    @Test
    void monthlyCapIncludesAnExistingRequestThatStartedInThePreviousMonth() {
        LocalDate previousMonthStart = LocalDate.parse("2026-12-31");
        LocalDate currentMonthEnd = LocalDate.parse("2027-01-02");
        WfhRequest existing = new WfhRequest(TENANT, EMPLOYEE, previousMonthStart, currentMonthEnd);
        existing.setDays(new BigDecimal("3.00"));
        existing.setStatus(WfhStatus.APPROVED);
        when(requestRepository
                .findByTenantIdAndEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        eq(TENANT), eq(EMPLOYEE), any(),
                        eq(LocalDate.parse("2027-01-31")), eq(LocalDate.parse("2027-01-01"))))
                .thenReturn(List.of(existing));
        when(requestRepository
                .findByTenantIdAndEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        eq(TENANT), eq(EMPLOYEE), any(),
                        eq(LocalDate.parse("2027-01-05")), eq(LocalDate.parse("2027-01-04"))))
                .thenReturn(List.of());

        stubPolicy(policy(true, 5, 3, 0, true, false));
        assertThatThrownBy(() -> service.createRequest(employee(), request(
                LocalDate.parse("2027-01-04"), LocalDate.parse("2027-01-05"), false, "January work")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("per month");
    }

    // ------------------------------------------------------------------ decide

    @Test
    void decideCancelsOwnPendingRequestOnly() {
        LocalDate day = LocalDate.parse("2026-12-21");
        WfhRequest own = new WfhRequest(TENANT, EMPLOYEE, day, day);
        own.setId("wfh-1");
        own.setDays(BigDecimal.ONE);
        own.setStatus(WfhStatus.PENDING);
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean(false);
        when(requestRepository.findByIdAndTenantId("wfh-1", TENANT)).thenAnswer(inv -> {
            if (cancelled.get()) {
                own.setStatus(WfhStatus.CANCELLED);
            }
            return Optional.of(own);
        });
        when(requestRepository.claimCancel(eq("wfh-1"), eq(TENANT), eq(EMPLOYEE), eq(WfhStatus.PENDING),
                eq(WfhStatus.CANCELLED), any())).thenAnswer(inv -> {
                    cancelled.set(true);
                    return 1;
                });

        WfhDecisionResponse response = service.decideRequest(employee(), "wfh-1",
                new WfhActionRequest("cancel", null));

        assertThat(response.request().status()).isEqualTo(WfhStatus.CANCELLED);
        verify(chainPort).cancel(TENANT, "WFH_REQUEST", "wfh-1");
        verify(auditPort).write(eq(TENANT), eq("aarav@acme.test"), eq("EMPLOYEE"),
                eq("wfh.request.cancelled"), eq("WFH_REQUEST"), eq("wfh-1"), any(), any());

        WfhActorContext other = new WfhActorContext(TENANT, "other@acme.test", "EMPLOYEE", "u3", "emp-2",
                List.of("attendance:request_wfh"));
        own.setStatus(WfhStatus.PENDING);
        assertThatThrownBy(() -> service.decideRequest(other, "wfh-1", new WfhActionRequest("cancel", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Only the requester can cancel");
    }

    @Test
    void decideRejectsSelfApprovalAndRequiresApproverPermissionWithoutChain() {
        LocalDate day = LocalDate.parse("2026-12-21");
        WfhRequest entity = new WfhRequest(TENANT, EMPLOYEE, day, day);
        entity.setId("wfh-1");
        entity.setDays(BigDecimal.ONE);
        entity.setStatus(WfhStatus.PENDING);
        when(requestRepository.findByIdAndTenantId("wfh-1", TENANT)).thenReturn(Optional.of(entity));

        assertThatThrownBy(() -> service.decideRequest(employee(), "wfh-1",
                new WfhActionRequest("approve", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot approve or reject your own");

        WfhActorContext noPerm = new WfhActorContext(TENANT, "mgr@acme.test", "EMPLOYEE", "u4", "emp-3",
                List.of("attendance:request_wfh"));
        assertThatThrownBy(() -> service.decideRequest(noPerm, "wfh-1",
                new WfhActionRequest("approve", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("do not have permission")
                .extracting(ex -> ((BusinessException) ex).status()).isEqualTo(403);
    }

    @Test
    void decideDirectApprovalFinalizesAndNotifiesEmployee() {
        LocalDate day = LocalDate.parse("2026-12-21");
        WfhRequest entity = new WfhRequest(TENANT, EMPLOYEE, day, day);
        entity.setId("wfh-1");
        entity.setDays(BigDecimal.ONE);
        entity.setStatus(WfhStatus.PENDING);
        when(requestRepository.findByIdAndTenantId("wfh-1", TENANT)).thenAnswer(inv -> Optional.of(entity));
        when(requestRepository.claimDecide(eq("wfh-1"), eq(TENANT), eq(WfhStatus.PENDING),
                any(), eq("hr@acme.test"), eq("Approved for the day"), any(), any())).thenAnswer(inv -> {
                    entity.setStatus(WfhStatus.APPROVED);
                    return 1;
                });

        WfhDecisionResponse response = service.decideRequest(approver(), "wfh-1",
                new WfhActionRequest("approve", "Approved for the day"));

        assertThat(response.request().status()).isEqualTo(WfhStatus.APPROVED);
        assertThat(response.pendingApproval()).isFalse();
        verify(auditPort).write(eq(TENANT), eq("hr@acme.test"), eq("HR_ADMIN"),
                eq("wfh.request.approved"), eq("WFH_REQUEST"), eq("wfh-1"), any(), any());
        ArgumentCaptor<EmployeeNotification> notification = ArgumentCaptor.forClass(EmployeeNotification.class);
        verify(notificationPort).notifyEmployee(notification.capture());
        assertThat(notification.getValue().title()).isEqualTo("Work from home request approved");
        assertThat(notification.getValue().body()).contains("Approved for the day");
    }

    @Test
    void decideUsesApprovalChainAndReturnsContinueWithoutFinalizing() {
        LocalDate day = LocalDate.parse("2026-12-21");
        WfhRequest entity = new WfhRequest(TENANT, EMPLOYEE, day, day);
        entity.setId("wfh-1");
        entity.setDays(BigDecimal.ONE);
        entity.setStatus(WfhStatus.PENDING);
        when(requestRepository.findByIdAndTenantId("wfh-1", TENANT)).thenReturn(Optional.of(entity));
        when(chainPort.hasChain(TENANT, "WFH_REQUEST", "wfh-1")).thenReturn(true);
        when(chainPort.decide(any(ApprovalChainPort.DecisionRequest.class)))
                .thenReturn(new ApprovalChainPort.DecisionResult(ApprovalChainPort.Outcome.CONTINUE, 2));

        WfhDecisionResponse response = service.decideRequest(approver(), "wfh-1",
                new WfhActionRequest("approve", null));

        assertThat(response.pendingApproval()).isTrue();
        assertThat(response.nextLevel()).isEqualTo(2);
        assertThat(response.request().status()).isEqualTo(WfhStatus.PENDING);
        verify(requestRepository, never()).claimDecide(any(), any(), any(), any(), any(), any(), any(), any());
        verify(notificationPort, never()).notifyEmployee(any());
    }

    // -------------------------------------------------------------------- list

    @Test
    void listScopesToMineUnlessCallerCanSeeAll() {
        WfhRequest row = new WfhRequest(TENANT, EMPLOYEE, LocalDate.parse("2026-12-21"),
                LocalDate.parse("2026-12-21"));
        row.setId("wfh-1");
        row.setDays(BigDecimal.ONE);
        row.setStatus(WfhStatus.PENDING);
        Page<WfhRequest> page = new PageImpl<>(List.of(row), PageRequest.of(0, 15), 1);
        when(requestRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                eq(TENANT), eq(EMPLOYEE), any())).thenReturn(page);

        WfhListResponse mine = service.listRequests(employee(), new WfhQuery("mine", null, 1, 15));
        assertThat(mine.rows()).hasSize(1);
        assertThat(mine.rows().get(0).employeeName()).isEqualTo("Aarav Sharma");
        assertThat(mine.total()).isEqualTo(1);

        when(requestRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(
                eq(TENANT), eq(WfhStatus.PENDING), any())).thenReturn(page);
        WfhListResponse all = service.listRequests(approver(), new WfhQuery("all", WfhStatus.PENDING, 1, 15));
        assertThat(all.rows()).hasSize(1);

        assertThatThrownBy(() -> service.listRequests(employee(), new WfhQuery("all", null, 1, 15)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("do not have permission")
                .extracting(ex -> ((BusinessException) ex).status()).isEqualTo(403);
    }

    @Test
    void policyDefaultsAndUpdatesAreValidatedAndAudited() {
        WfhPolicyResponse defaults = service.getPolicy(employee());
        assertThat(defaults.policy().enabled()).isTrue();
        assertThat(defaults.policy().maxDaysPerRequest()).isEqualTo(WfhPolicy.DEFAULT_MAX_DAYS_PER_REQUEST);
        assertThat(defaults.policy().maxDaysPerMonth()).isEqualTo(WfhPolicy.DEFAULT_MAX_DAYS_PER_MONTH);
        assertThat(defaults.policy().allowHalfDay()).isTrue();

        when(policyRepository.save(any(WfhPolicy.class))).thenAnswer(inv -> {
            WfhPolicy saved = inv.getArgument(0);
            saved.setId("pol-1");
            return saved;
        });
        WfhPolicyResponse updated = service.updatePolicy(approver(),
                new WfhPolicyUpdateRequest(false, 3, 6, 2, false, true));
        assertThat(updated.policy().enabled()).isFalse();
        assertThat(updated.policy().maxDaysPerRequest()).isEqualTo(3);
        assertThat(updated.policy().maxDaysPerMonth()).isEqualTo(6);
        assertThat(updated.policy().minNoticeDays()).isEqualTo(2);
        verify(auditPort).write(eq(TENANT), eq("hr@acme.test"), eq("HR_ADMIN"),
                eq("wfh.policy.updated"), eq("WFH_REQUEST"), eq("pol-1"), any(), any());

        assertThatThrownBy(() -> service.updatePolicy(approver(),
                new WfhPolicyUpdateRequest(null, 0, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("maxDaysPerRequest");
    }

    @Test
    void approvingWfhMarksWorkingDaysOnAttendance() {
        LocalDate start = LocalDate.parse("2026-12-21"); // Monday
        LocalDate end = LocalDate.parse("2026-12-22");   // Tuesday
        WfhRequest pending = new WfhRequest(TENANT, EMPLOYEE, start, end);
        pending.setId("wfh-1");
        pending.setDays(BigDecimal.valueOf(2));
        pending.setStatus(WfhStatus.PENDING);
        when(requestRepository.findByIdAndTenantId("wfh-1", TENANT)).thenReturn(Optional.of(pending));
        when(requestRepository.claimDecide(eq("wfh-1"), eq(TENANT), eq(WfhStatus.PENDING),
                eq(WfhStatus.APPROVED), any(), any(), any(), any())).thenReturn(1);

        service.decideRequest(approver(), "wfh-1", new WfhActionRequest("approve", null));

        ArgumentCaptor<WfhAttendanceMarkingPort.WfhAttendanceNotice> notice =
                ArgumentCaptor.forClass(WfhAttendanceMarkingPort.WfhAttendanceNotice.class);
        verify(wfhAttendanceMarkingPort).markApprovedWfh(notice.capture());
        // Sunday (weekly off) is excluded; both requested weekdays are marked.
        assertThat(notice.getValue().dates())
                .containsExactly("2026-12-21", "2026-12-22");
        assertThat(notice.getValue().requestId()).isEqualTo("wfh-1");
        assertThat(notice.getValue().employeeId()).isEqualTo(EMPLOYEE);
    }

    @Test
    void rejectingWfhDoesNotMarkAttendance() {
        LocalDate day = LocalDate.parse("2026-12-21");
        WfhRequest pending = new WfhRequest(TENANT, EMPLOYEE, day, day);
        pending.setId("wfh-1");
        pending.setDays(BigDecimal.ONE);
        pending.setStatus(WfhStatus.PENDING);
        when(requestRepository.findByIdAndTenantId("wfh-1", TENANT)).thenReturn(Optional.of(pending));
        when(requestRepository.claimDecide(eq("wfh-1"), eq(TENANT), eq(WfhStatus.PENDING),
                eq(WfhStatus.REJECTED), any(), any(), any(), any())).thenReturn(1);

        service.decideRequest(approver(), "wfh-1", new WfhActionRequest("reject", "Not eligible"));

        verify(wfhAttendanceMarkingPort, never()).markApprovedWfh(any());
    }
}
