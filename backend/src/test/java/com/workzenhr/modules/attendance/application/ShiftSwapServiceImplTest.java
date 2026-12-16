package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftAssignment;
import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import com.workzenhr.modules.attendance.domain.ShiftSwapRequest;
import com.workzenhr.modules.attendance.domain.ShiftSwapStatus;
import com.workzenhr.modules.attendance.infrastructure.ShiftAssignmentRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftSwapRequestRepository;
import com.workzenhr.common.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Swap lifecycle guards (V13): session-pinned requester, no past/self/no-target
 * creates, single pending per day; approval exchanges single-day EMPLOYEE
 * assignments, rejection writes none, decided/self requests refuse.
 */
@ExtendWith(MockitoExtension.class)
class ShiftSwapServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final LocalDate SWAP_DATE = LocalDate.of(2026, 6, 20);

    @Mock
    private ShiftSwapRequestRepository swapRepository;

    @Mock
    private ShiftAssignmentRepository assignmentRepository;

    @Mock
    private ShiftRepository shiftRepository;

    @Mock
    private ShiftAssignmentResolver resolver;

    private ShiftSwapServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ShiftSwapServiceImpl(
                swapRepository, assignmentRepository, shiftRepository, resolver,
                Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneId.of("UTC")));
        lenient().when(swapRepository.save(any())).thenAnswer(inv -> {
            ShiftSwapRequest swap = inv.getArgument(0);
            if (swap.getId() == null) {
                swap.setId("swap-1");
            }
            return swap;
        });
        lenient().when(assignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(resolver.resolveShift(any(), any(), any()))
                .thenAnswer(inv -> {
                    EmployeeAssignmentContext ref = inv.getArgument(1);
                    return shiftFor(ref.employeeId());
                });
    }

    private SwapActorContext ctx(String employeeId) {
        return new SwapActorContext(TENANT, "hr@example.com", "HR_MANAGER", employeeId, List.of());
    }

    private static Shift shift(String id) {
        Shift shift = new Shift(TENANT, "Shift " + id, "09:00", "18:00");
        shift.setId(id);
        return shift;
    }

    private Shift shiftFor(String employeeId) {
        return switch (employeeId) {
            case "emp-1" -> shift("shift-a");
            case "emp-2" -> shift("shift-b");
            default -> shift("shift-other");
        };
    }

    private void liveShift(String id) {
        lenient().when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, TENANT))
                .thenReturn(Optional.of(shift(id)));
    }

    private ShiftSwapRequest pendingSwap(String targetEmployeeId, String requestedShiftId) {
        ShiftSwapRequest swap = new ShiftSwapRequest(TENANT, "emp-1", SWAP_DATE);
        swap.setId("swap-1");
        swap.setTargetEmployeeId(targetEmployeeId);
        swap.setRequestedShiftId(requestedShiftId);
        swap.setStatus(ShiftSwapStatus.PENDING);
        return swap;
    }

    /** claimDecide mutates the loaded entity, mirroring the atomic UPDATE. */
    private void stubClaim(ShiftSwapRequest swap) {
        lenient().when(swapRepository.claimDecide(
                        eq("swap-1"), eq(TENANT), eq(ShiftSwapStatus.PENDING), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    swap.setStatus(inv.getArgument(3));
                    swap.setApproverEmail(inv.getArgument(4));
                    return 1;
                });
    }

    @Test
    void createPinsRequesterToSessionEmployee() {
        ShiftSwapDTO dto = service.createSwap(ctx("emp-1"),
                new ShiftSwapCreateRequest("emp-2", null, SWAP_DATE, "cover my shift"));

        assertThat(dto.requesterEmployeeId()).isEqualTo("emp-1");
        assertThat(dto.targetEmployeeId()).isEqualTo("emp-2");
        assertThat(dto.status()).isEqualTo(ShiftSwapStatus.PENDING);
        assertThat(dto.swapDate()).isEqualTo(SWAP_DATE);
    }

    @Test
    void createRejectsPastDateSelfTargetAndMissingTarget() {
        assertThatThrownBy(() -> service.createSwap(ctx("emp-1"),
                        new ShiftSwapCreateRequest("emp-2", null, LocalDate.of(2026, 6, 14), null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot be in the past");

        assertThatThrownBy(() -> service.createSwap(ctx("emp-1"),
                        new ShiftSwapCreateRequest("emp-1", null, SWAP_DATE, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("with yourself");

        assertThatThrownBy(() -> service.createSwap(ctx("emp-1"),
                        new ShiftSwapCreateRequest(null, null, SWAP_DATE, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("target employee or a requested shift");
    }

    @Test
    void createRejectsUnknownRequestedShiftAndSecondPendingForSameDay() {
        when(shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull("missing", TENANT))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.createSwap(ctx("emp-1"),
                        new ShiftSwapCreateRequest(null, "missing", SWAP_DATE, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Shift not found");

        liveShift("shift-b");
        when(swapRepository.existsByTenantIdAndRequesterEmployeeIdAndSwapDateAndStatus(
                TENANT, "emp-1", SWAP_DATE, ShiftSwapStatus.PENDING)).thenReturn(true);
        assertThatThrownBy(() -> service.createSwap(ctx("emp-1"),
                        new ShiftSwapCreateRequest(null, "shift-b", SWAP_DATE, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already have a pending swap request");
    }

    @Test
    void approveSwapWithTargetExchangesSingleDayAssignments() {
        ShiftSwapRequest swap = pendingSwap("emp-2", null);
        when(swapRepository.findByIdAndTenantId("swap-1", TENANT)).thenReturn(Optional.of(swap));
        stubClaim(swap);

        ShiftSwapDTO dto = service.decideSwap(ctx("emp-9"),
                "swap-1", new ShiftSwapDecideRequest("approve", "agreed"));

        assertThat(dto.status()).isEqualTo(ShiftSwapStatus.APPROVED);
        ArgumentCaptor<ShiftAssignment> captor = ArgumentCaptor.forClass(ShiftAssignment.class);
        verify(assignmentRepository, times(2)).save(captor.capture());
        List<ShiftAssignment> saved = captor.getAllValues();
        assertThat(saved).hasSize(2);
        // Requester takes the target's shift (shift-b), target takes requester's (shift-a).
        assertThat(saved.get(0).getEmployeeId()).isEqualTo("emp-1");
        assertThat(saved.get(0).getShiftId()).isEqualTo("shift-b");
        assertThat(saved.get(0).getSourceType()).isEqualTo(ShiftAssignmentSourceType.EMPLOYEE);
        assertThat(saved.get(0).getEffectiveFrom()).isEqualTo(SWAP_DATE);
        assertThat(saved.get(0).getEffectiveTo()).isEqualTo(SWAP_DATE);
        assertThat(saved.get(1).getEmployeeId()).isEqualTo("emp-2");
        assertThat(saved.get(1).getShiftId()).isEqualTo("shift-a");
    }

    @Test
    void approveRequestedShiftOnlyCreatesOneAssignment() {
        ShiftSwapRequest swap = pendingSwap(null, "shift-b");
        when(swapRepository.findByIdAndTenantId("swap-1", TENANT)).thenReturn(Optional.of(swap));
        liveShift("shift-b");
        stubClaim(swap);

        ShiftSwapDTO dto = service.decideSwap(ctx("emp-9"), "swap-1", new ShiftSwapDecideRequest("approve", null));

        assertThat(dto.status()).isEqualTo(ShiftSwapStatus.APPROVED);
        verify(assignmentRepository, times(1)).save(any());
    }

    @Test
    void rejectCreatesNoAssignments() {
        ShiftSwapRequest swap = pendingSwap("emp-2", null);
        when(swapRepository.findByIdAndTenantId("swap-1", TENANT)).thenReturn(Optional.of(swap));
        stubClaim(swap);

        ShiftSwapDTO dto = service.decideSwap(ctx("emp-9"),
                "swap-1", new ShiftSwapDecideRequest("reject", "no cover"));

        assertThat(dto.status()).isEqualTo(ShiftSwapStatus.REJECTED);
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    void decideRejectsAlreadyDecidedAndSelfDecision() {
        ShiftSwapRequest decided = pendingSwap("emp-2", null);
        decided.setStatus(ShiftSwapStatus.APPROVED);
        when(swapRepository.findByIdAndTenantId("swap-1", TENANT)).thenReturn(Optional.of(decided));
        assertThatThrownBy(() -> service.decideSwap(ctx("emp-9"), "swap-1", new ShiftSwapDecideRequest("approve", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already been decided");

        ShiftSwapRequest pending = pendingSwap("emp-2", null);
        when(swapRepository.findByIdAndTenantId("swap-1", TENANT)).thenReturn(Optional.of(pending));
        assertThatThrownBy(() -> service.decideSwap(ctx("emp-1"), "swap-1", new ShiftSwapDecideRequest("approve", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot decide your own");
        assertThatThrownBy(() -> service.decideSwap(ctx("emp-2"), "swap-1", new ShiftSwapDecideRequest("approve", null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot decide your own");
    }
}
