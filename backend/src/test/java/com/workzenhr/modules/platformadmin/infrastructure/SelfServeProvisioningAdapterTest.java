package com.workzenhr.modules.platformadmin.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.AttendanceDefaultsPort;
import com.workzenhr.platform.tenant.LeaveDefaultsPort;
import com.workzenhr.platform.tenant.OrgDefaultsPort;
import com.workzenhr.platform.tenant.OwnerEmployeePort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import com.workzenhr.platform.tenant.TenantProvisioningPort;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Self-serve provisioning adapter: tenant + trial subscription + owner login
 * in one transaction, with slug normalisation/uniqueness and hashed-only
 * passwords coming in from auth.
 */
class SelfServeProvisioningAdapterTest {

    private TenantRepository tenantRepository;
    private TenantUserRepository tenantUserRepository;
    private TenantEntitlementPort entitlementPort;
    private TenantAuditPort auditPort;
    private SelfServeProvisioningAdapter adapter;

    @BeforeEach
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        tenantUserRepository = mock(TenantUserRepository.class);
        entitlementPort = mock(TenantEntitlementPort.class);
        auditPort = mock(TenantAuditPort.class);
        adapter = new SelfServeProvisioningAdapter(
                tenantRepository, tenantUserRepository, entitlementPort, auditPort);
        when(entitlementPort.isFreePlan(anyString())).thenReturn(true);
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> {
            Tenant tenant = invocation.getArgument(0);
            tenant.setId("t-new");
            return tenant;
        });
        when(tenantUserRepository.save(any(TenantUser.class))).thenAnswer(invocation -> {
            TenantUser user = invocation.getArgument(0);
            user.setId("u-owner");
            return user;
        });
    }

    @Test
    void provisionsTenantTrialAndOwnerInOrder() {
        TenantProvisioningPort.ProvisionedOwner owner = adapter.provisionWorkspace(
                new TenantProvisioningPort.ProvisionRequest(
                        "  Acme Pvt Ltd ", "ACME", "IT", "11-50",
                        "Asha", "Owner@Acme.Test", "bcrypt-hash", "starter"));

        assertEquals("t-new", owner.tenantId());
        assertEquals("u-owner", owner.userId());
        assertEquals("acme", owner.slug());
        assertEquals("OWNER", owner.ownerRole());
        assertEquals("ACTIVE", owner.ownerStatus());

        ArgumentCaptor<Tenant> tenant = ArgumentCaptor.forClass(Tenant.class);
        verify(tenantRepository).save(tenant.capture());
        assertEquals("Acme Pvt Ltd", tenant.getValue().getName());
        assertEquals("acme", tenant.getValue().getSlug());
        assertEquals("ACTIVE", tenant.getValue().getStatus());
        assertEquals("owner@acme.test", tenant.getValue().getOwnerEmail());

        verify(entitlementPort).provisionTrial(eq("t-new"), eq("starter"), any(Instant.class));

        ArgumentCaptor<TenantUser> user = ArgumentCaptor.forClass(TenantUser.class);
        verify(tenantUserRepository).save(user.capture());
        assertEquals("t-new", user.getValue().getTenantId());
        assertEquals("bcrypt-hash", user.getValue().getPasswordHash());
        assertEquals("OWNER", user.getValue().getRole());
        assertEquals("ACTIVE", user.getValue().getStatus());
        assertEquals(Boolean.FALSE, user.getValue().getMustChangePassword());
        assertEquals(Boolean.FALSE, user.getValue().getEmailVerified());

        verify(auditPort).write(eq("t-new"), eq("owner@acme.test"), eq("OWNER"),
                eq("tenant.created"), eq("TENANT"), eq("t-new"), anyString(), isNull());
    }

    @Test
    void linksOwnerEmployeeAndSeedsDefaultLeaveTypes() {
        OwnerEmployeePort employeePort = mock(OwnerEmployeePort.class);
        LeaveDefaultsPort leavePort = mock(LeaveDefaultsPort.class);
        SelfServeProvisioningAdapter withPorts = new SelfServeProvisioningAdapter(
                tenantRepository, tenantUserRepository, entitlementPort, auditPort,
                employeePort, leavePort);
        when(employeePort.provisionOwner(eq("t-new"), eq("owner@acme.test"), eq("Asha Kumar"),
                anyString(), any(), any(), any()))
                .thenReturn(new OwnerEmployeePort.OwnerEmployeeFacts("emp-owner", "EMP-0001", "Asha Kumar"));

        TenantProvisioningPort.ProvisionedOwner owner = withPorts.provisionWorkspace(
                new TenantProvisioningPort.ProvisionRequest(
                        "Acme", "acme", null, null, "Asha Kumar", "owner@acme.test",
                        "hash", "starter"));

        assertEquals("emp-owner", owner.ownerEmployeeId());
        ArgumentCaptor<TenantUser> user = ArgumentCaptor.forClass(TenantUser.class);
        verify(tenantUserRepository).save(user.capture());
        assertEquals("emp-owner", user.getValue().getEmployeeId());
        verify(leavePort).seedDefaults("t-new");
    }

    @Test
    void seedsOrgStructureShiftAndHolidaysThroughTheirPorts() {
        OrgDefaultsPort orgPort = mock(OrgDefaultsPort.class);
        AttendanceDefaultsPort attendancePort = mock(AttendanceDefaultsPort.class);
        OwnerEmployeePort employeePort = mock(OwnerEmployeePort.class);
        SelfServeProvisioningAdapter withPorts = new SelfServeProvisioningAdapter(
                tenantRepository, tenantUserRepository, entitlementPort, auditPort,
                employeePort, null, orgPort, attendancePort);
        when(orgPort.seedDefaults("t-new")).thenReturn(
                new OrgDefaultsPort.OrgDefaults("dept-1", "desig-1", "loc-1"));
        when(employeePort.provisionOwner(eq("t-new"), anyString(), anyString(), anyString(),
                eq("dept-1"), eq("desig-1"), eq("loc-1")))
                .thenReturn(new OwnerEmployeePort.OwnerEmployeeFacts("emp-owner", "EMP-0001", "Asha"));
        when(attendancePort.seedDefaults("t-new"))
                .thenReturn(new AttendanceDefaultsPort.ShiftDefaults("shift-1", "General Shift"));

        withPorts.provisionWorkspace(new TenantProvisioningPort.ProvisionRequest(
                "Acme", "acme", null, null, "Asha", "owner@acme.test", "hash", "starter"));

        verify(orgPort).seedDefaults("t-new");
        verify(employeePort).provisionOwner("t-new", "owner@acme.test", "Asha",
                java.time.LocalDate.now().toString(), "dept-1", "desig-1", "loc-1");
        verify(attendancePort).seedDefaults("t-new");
    }

    @Test
    void slugClashIsAConflictAndCreatesNothing() {
        when(tenantRepository.existsBySlugIgnoreCase("acme")).thenReturn(true);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> adapter.provisionWorkspace(new TenantProvisioningPort.ProvisionRequest(
                        "Acme", "acme", null, null, "Asha", "owner@acme.test",
                        "bcrypt-hash", "starter")));

        assertEquals(409, failure.status());
        verify(tenantRepository, never()).save(any());
        verify(tenantUserRepository, never()).save(any());
    }

    @Test
    void paidPlanIsRejectedBeforeAnyWrite() {
        when(entitlementPort.isFreePlan("professional")).thenReturn(false);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> adapter.provisionWorkspace(new TenantProvisioningPort.ProvisionRequest(
                        "Acme", "acme", null, null, "Asha", "owner@acme.test",
                        "bcrypt-hash", "professional")));

        assertEquals("FREE_PLAN_REQUIRED", failure.errorCode());
        assertEquals(422, failure.status());
        verify(tenantRepository, never()).save(any());
        verify(tenantUserRepository, never()).save(any());
        verify(entitlementPort, never()).provisionTrial(anyString(), anyString(), any(Instant.class));
        verify(auditPort, never()).write(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void missingRequiredFieldsAreRejected() {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> adapter.provisionWorkspace(new TenantProvisioningPort.ProvisionRequest(
                        " ", "acme", null, null, "Asha", "owner@acme.test",
                        "bcrypt-hash", "growth")));
        assertEquals(400, failure.status());

        BusinessException noHash = assertThrows(BusinessException.class,
                () -> adapter.provisionWorkspace(new TenantProvisioningPort.ProvisionRequest(
                        "Acme", "acme", null, null, "Asha", "owner@acme.test",
                        " ", "growth")));
        assertEquals(400, noHash.status());
        verify(tenantRepository, never()).save(any());
    }
}
