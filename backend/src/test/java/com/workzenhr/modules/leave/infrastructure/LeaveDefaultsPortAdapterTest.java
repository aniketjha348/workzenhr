package com.workzenhr.modules.leave.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.platform.tenant.LeaveDefaultsPort;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Default leave policy seeding: three editable types on an empty workspace,
 * none when the tenant already configured its policy.
 */
class LeaveDefaultsPortAdapterTest {

    private LeaveTypeRepository leaveTypeRepository;
    private LeaveDefaultsPortAdapter adapter;

    @BeforeEach
    void setUp() {
        leaveTypeRepository = mock(LeaveTypeRepository.class);
        adapter = new LeaveDefaultsPortAdapter(leaveTypeRepository);
        when(leaveTypeRepository.save(any(LeaveType.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void seedsThreeEditableTypesWhenPolicyIsEmpty() {
        when(leaveTypeRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc("t1"))
                .thenReturn(List.of());

        List<LeaveDefaultsPort.SeededLeaveType> seeded = adapter.seedDefaults("t1");

        assertEquals(3, seeded.size());
        assertEquals(List.of("CASUAL", "SICK", "EARNED"),
                seeded.stream().map(LeaveDefaultsPort.SeededLeaveType::code).toList());

        ArgumentCaptor<LeaveType> captor = ArgumentCaptor.forClass(LeaveType.class);
        verify(leaveTypeRepository, times(3)).save(captor.capture());
        LeaveType casual = captor.getAllValues().get(0);
        assertEquals("t1", casual.getTenantId());
        assertEquals("Casual Leave", casual.getName());
        assertEquals(12, casual.getAnnualQuota());
        assertEquals(Boolean.TRUE, casual.getIsPaid());
        assertEquals(Boolean.TRUE, casual.getRequiresApproval());
        assertEquals("UPFRONT", casual.getAccrualModel());
        assertEquals("NONE", casual.getSandwichPolicy());
        assertEquals(Boolean.FALSE, casual.getAllowNegativeBalance());
        assertTrue(captor.getAllValues().stream().allMatch(t -> t.getDeletedAt() == null));
    }

    @Test
    void existingPolicyIsNeverOverwritten() {
        when(leaveTypeRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc("t1"))
                .thenReturn(List.of(new LeaveType()));

        assertEquals(List.of(), adapter.seedDefaults("t1"));
        verify(leaveTypeRepository, never()).save(any());
    }

    @Test
    void blankTenantIsANoOp() {
        assertEquals(List.of(), adapter.seedDefaults(null));
        assertEquals(List.of(), adapter.seedDefaults(" "));
        verify(leaveTypeRepository, never()).save(any());
    }
}
