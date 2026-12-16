package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeaveTypeServiceImplTest {

    private LeaveTypeRepository typeRepository;
    private LeaveRequestRepository requestRepository;
    private LeaveTypeServiceImpl service;

    private static LeaveActorContext ctx() {
        return new LeaveActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-1", "emp-hr",
                List.of("leave:manage_types"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    @BeforeEach
    void setUp() {
        typeRepository = mock(LeaveTypeRepository.class);
        requestRepository = mock(LeaveRequestRepository.class);
        service = new LeaveTypeServiceImpl(typeRepository, requestRepository);
    }

    private static LeaveType type(String id, String name) {
        LeaveType t = new LeaveType();
        t.setId(id);
        t.setTenantId("tenant-1");
        t.setName(name);
        t.setAnnualQuota(12);
        t.setIsPaid(true);
        t.setRequiresApproval(true);
        t.setCarryForward(false);
        t.setAccrualModel("UPFRONT");
        t.setAccrualAmount(BigDecimal.ZERO);
        t.setColorKey("emerald");
        return t;
    }

    @Test
    void listDelegatesTenantScopedQuery() {
        when(typeRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc("tenant-1"))
                .thenReturn(List.of(type("t1", "Casual"), type("t2", "Sick")));

        LeaveTypeListResponse response = service.listLeaveTypes(ctx());

        assertEquals(2, response.rows().size());
        assertEquals("Casual", response.rows().get(0).name());
        verify(typeRepository).findByTenantIdAndDeletedAtIsNullOrderByNameAsc("tenant-1");
    }

    @Test
    void createAppliesTsDefaults() {
        when(typeRepository.findByTenantIdAndName("tenant-1", "Casual")).thenReturn(Optional.empty());
        when(typeRepository.save(any(LeaveType.class))).thenAnswer(inv -> inv.getArgument(0));

        LeaveTypeResponse response = service.createLeaveType(ctx(),
                new CreateLeaveTypeRequest("Casual", null, null, null, null, null, null, null, null, null, null, null));

        ArgumentCaptor<LeaveType> captor = ArgumentCaptor.forClass(LeaveType.class);
        verify(typeRepository).save(captor.capture());
        LeaveType saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals(12, saved.getAnnualQuota());
        assertEquals(Boolean.TRUE, saved.getIsPaid());
        assertEquals(Boolean.TRUE, saved.getRequiresApproval());
        assertEquals(Boolean.FALSE, saved.getCarryForward());
        assertEquals("UPFRONT", saved.getAccrualModel());
        assertEquals(BigDecimal.ZERO, saved.getAccrualAmount());
        assertEquals("emerald", saved.getColorKey());
        assertEquals(12, response.leaveType().annualQuota());
    }

    @Test
    void createDuplicateNameInTenantRejected() {
        when(typeRepository.findByTenantIdAndName("tenant-1", "Casual"))
                .thenReturn(Optional.of(type("t1", "Casual")));

        assertThrows(BusinessException.class, () -> service.createLeaveType(ctx(),
                new CreateLeaveTypeRequest("Casual", null, 10, null, null, null, null, null, null, null, null, null)));
        verify(typeRepository, never()).save(any());
    }

    @Test
    void patchAppliesOnlyPresentFields() {
        LeaveType existing = type("t1", "Casual");
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("t1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        when(typeRepository.save(any(LeaveType.class))).thenAnswer(inv -> inv.getArgument(0));

        service.patchLeaveType(ctx(), "t1",
                new PatchLeaveTypeRequest(null, "CL", 15, null, null, null, null, null, null, null, null, null));

        assertEquals("Casual", existing.getName());
        assertEquals("CL", existing.getCode());
        assertEquals(15, existing.getAnnualQuota());
    }

    @Test
    void deleteBlockedWhileRequestsExist() {
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("t1", "tenant-1"))
                .thenReturn(Optional.of(type("t1", "Casual")));
        when(requestRepository.countByTenantIdAndLeaveTypeId("tenant-1", "t1")).thenReturn(3L);

        assertThrows(BusinessException.class, () -> service.deleteLeaveType(ctx(), "t1"));
        verify(typeRepository, never()).save(any());
    }

    @Test
    void deleteSoftDeletesWhenUnused() {
        LeaveType existing = type("t1", "Casual");
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("t1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        when(requestRepository.countByTenantIdAndLeaveTypeId("tenant-1", "t1")).thenReturn(0L);
        when(typeRepository.save(any(LeaveType.class))).thenAnswer(inv -> inv.getArgument(0));

        DeleteLeaveTypeResponse response = service.deleteLeaveType(ctx(), "t1");

        assertTrue(response.ok());
        assertNotNull(existing.getDeletedAt());
    }
}
