package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.LetterRequest;
import com.workzenhr.modules.documents.domain.LetterTemplate;
import com.workzenhr.modules.documents.infrastructure.LetterRequestRepository;
import com.workzenhr.modules.documents.infrastructure.LetterTemplateRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LetterRequestServiceImplTest {

    private LetterRequestRepository requestRepository;
    private LetterTemplateRepository templateRepository;
    private LetterRequestServiceImpl service;

    @BeforeEach
    void setUp() {
        requestRepository = mock(LetterRequestRepository.class);
        templateRepository = mock(LetterTemplateRepository.class);
        service = new LetterRequestServiceImpl(requestRepository, templateRepository);
        when(requestRepository.save(any(LetterRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static LetterActorContext managerCtx() {
        return new LetterActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "Acme Corp",
                List.of("letters:manage"), "emp-hr");
    }

    private static LetterActorContext employeeCtx() {
        return new LetterActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "Acme Corp",
                List.of("letters:request"), "emp-1");
    }

    private LetterTemplate template(boolean requiresApproval, boolean active) {
        LetterTemplate t = new LetterTemplate();
        t.setId("tpl-1");
        t.setTenantId("tenant-1");
        t.setName("Experience Letter");
        t.setKind("EXPERIENCE");
        t.setBody("Dear {{employeeName}}, you joined {{companyName}}. Serial {{serialNumber}} Ref {{unknownThing}}");
        t.setRequiresApproval(requiresApproval);
        t.setActive(active);
        return t;
    }

    private LetterRequest request(String status) {
        LetterRequest r = new LetterRequest();
        r.setId("req-1");
        r.setTenantId("tenant-1");
        r.setEmployeeId("emp-1");
        r.setTemplateId("tpl-1");
        r.setStatus(status);
        r.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        r.setUpdatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        return r;
    }

    private int currentYear() {
        return LocalDate.now(ZoneOffset.UTC).getYear();
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Test
    void createCreatesPendingRequestAgainstActiveTemplate() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(true, true)));

        LetterRequestDTO dto = service.createLetterRequest(employeeCtx(), "emp-1",
                new LetterRequestCreateInput("tpl-1", "  Need it urgently  "));

        assertEquals("PENDING", dto.status());
        assertEquals("emp-1", dto.employeeId());
        assertEquals("tpl-1", dto.templateId());
        assertEquals("Experience Letter", dto.templateName());
        assertEquals("EXPERIENCE", dto.kind());
        assertEquals("Need it urgently", dto.note());
        assertNull(dto.serialNumber());

        ArgumentCaptor<LetterRequest> captor = ArgumentCaptor.forClass(LetterRequest.class);
        verify(requestRepository).save(captor.capture());
        assertEquals("tenant-1", captor.getValue().getTenantId());
        assertEquals("PENDING", captor.getValue().getStatus());
    }

    @Test
    void createInactiveTemplateRejected() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(true, false)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createLetterRequest(
                employeeCtx(), "emp-1", new LetterRequestCreateInput("tpl-1", null)));
        assertEquals("TEMPLATE_INACTIVE", ex.errorCode());
        assertEquals(409, ex.status());
        verify(requestRepository, never()).save(any(LetterRequest.class));
    }

    @Test
    void createMissingTemplateIsNotFound() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("nope", "tenant-1"))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createLetterRequest(
                employeeCtx(), "emp-1", new LetterRequestCreateInput("nope", null)));
        assertEquals("NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
    }

    // ------------------------------------------------------------------
    // Get / list scoping
    // ------------------------------------------------------------------

    @Test
    void getForbiddenForNonOwnerNonManager() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("PENDING")));
        LetterActorContext other = new LetterActorContext("tenant-1", "other@example.com", "EMPLOYEE",
                "Acme Corp", List.of(), "emp-2");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getLetterRequest(other, "req-1"));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
    }

    @Test
    void getOtherTenantRequestIsNotFound() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-2")).thenReturn(Optional.empty());
        LetterActorContext otherTenant = new LetterActorContext("tenant-2", "hr@example.com", "HR_ADMIN",
                "Other", List.of("letters:manage"), null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getLetterRequest(otherTenant, "req-1"));
        assertEquals("NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
    }

    @Test
    void managerCanGetAnyRequest() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("PENDING")));
        LetterRequestDTO dto = service.getLetterRequest(managerCtx(), "req-1");
        assertEquals("req-1", dto.id());
        assertEquals("emp-1", dto.employeeId());
    }

    @Test
    void listMineWithoutEmployeeProfileIsEmptyPage() {
        LetterActorContext noProfile = new LetterActorContext("tenant-1", "x@example.com", "EMPLOYEE",
                "Acme Corp", List.of(), null);
        LetterRequestListResponse response = service.listLetterRequests(noProfile,
                new LetterRequestListQuery("mine", null, null, null));
        assertEquals(0, response.rows().size());
        assertEquals(0, response.total());
        verify(requestRepository, never()).findByTenantIdOrderByCreatedAtDesc(any(), any(Pageable.class));
    }

    @Test
    void listAllWithoutManageFallsBackToMine() {
        when(requestRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                eq("tenant-1"), eq("emp-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(request("PENDING")),
                        org.springframework.data.domain.PageRequest.of(0, 20), 1));

        LetterRequestListResponse response = service.listLetterRequests(employeeCtx(),
                new LetterRequestListQuery("all", null, null, null));

        assertEquals(1, response.rows().size());
        assertEquals(20, response.pageSize());
        verify(requestRepository, never()).findByTenantIdOrderByCreatedAtDesc(any(), any(Pageable.class));
    }

    // ------------------------------------------------------------------
    // Approve / reject via guarded update
    // ------------------------------------------------------------------

    @Test
    void approveUsesGuardedPendingUpdate() {
        LetterRequest pending = request("PENDING");
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(pending));
        when(requestRepository.decidePending(eq("req-1"), eq("tenant-1"), eq("APPROVED"),
                eq("hr@example.com"), any(Instant.class), eq("Ok"))).thenReturn(1);

        LetterRequestDTO dto = service.actOnLetterRequest(managerCtx(), "req-1",
                new LetterRequestActionInput("approve", "Ok"));

        assertEquals("APPROVED", dto.status());
        assertEquals("hr@example.com", dto.decidedBy());
        assertEquals("Ok", dto.reviewNote());
        assertNotNull(dto.decidedAt());
    }

    @Test
    void rejectNonPendingThrowsNotPending() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("APPROVED")));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.actOnLetterRequest(
                managerCtx(), "req-1", new LetterRequestActionInput("reject", null)));
        assertEquals("NOT_PENDING", ex.errorCode());
        assertEquals(409, ex.status());
        verify(requestRepository, never()).decidePending(any(), any(), any(), any(), any(), any());
    }

    @Test
    void concurrentDecisionGuardLosingRaceThrowsNotPending() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("PENDING")));
        when(requestRepository.decidePending(any(), any(), any(), any(), any(), any())).thenReturn(0);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.actOnLetterRequest(
                managerCtx(), "req-1", new LetterRequestActionInput("reject", null)));
        assertEquals("NOT_PENDING", ex.errorCode());
        assertEquals("This request was already decided; refresh and retry.", ex.getMessage());
    }

    // ------------------------------------------------------------------
    // Issue + serial generation
    // ------------------------------------------------------------------

    @Test
    void issueRendersEmployeeProfilePlaceholdersAndFillsDtoNames() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("PENDING")));
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(false, true)));
        when(requestRepository.countByTenantIdAndStatusAndIssuedAtBetween(
                eq("tenant-1"), eq("ISSUED"), any(Instant.class), any(Instant.class))).thenReturn(0L);
        when(requestRepository.issuePendingOrApproved(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);
        com.workzenhr.platform.tenant.EmployeeProfilePort profiles =
                mock(com.workzenhr.platform.tenant.EmployeeProfilePort.class);
        com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile =
                new com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile(
                        "emp-1", "Asha Rao", "E-101", "asha@example.com", "Senior Engineer",
                        "Engineering", "2024-04-01", null, "Vikram Shah",
                        new java.math.BigDecimal("85000.00"), "ACTIVE");
        when(profiles.profileById("tenant-1", "emp-1")).thenReturn(Optional.of(profile));
        when(profiles.profilesById(eq("tenant-1"), any())).thenReturn(java.util.Map.of("emp-1", profile));
        service.setEmployeeProfilePort(profiles);

        LetterRequestDTO dto = service.actOnLetterRequest(managerCtx(), "req-1",
                new LetterRequestActionInput("issue", null));

        assertTrue(dto.letterBody().contains("Dear Asha Rao"), dto.letterBody());
        assertEquals("Asha Rao", dto.employeeName());
        assertEquals("E-101", dto.employeeCode());
    }

    @Test
    void listLetterRequestsEnrichesEmployeeNamesFromPort() {
        LetterRequest stored = request("PENDING");
        when(requestRepository.findByTenantIdOrderByCreatedAtDesc(eq("tenant-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(stored)));
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(false, true)));
        com.workzenhr.platform.tenant.EmployeeProfilePort profiles =
                mock(com.workzenhr.platform.tenant.EmployeeProfilePort.class);
        when(profiles.profilesById(eq("tenant-1"), any())).thenReturn(java.util.Map.of("emp-1",
                new com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile(
                        "emp-1", "Asha Rao", "E-101", null, null, null, null, null, null, null, "ACTIVE")));
        service.setEmployeeProfilePort(profiles);

        LetterRequestDTO row = service.listLetterRequests(managerCtx(),
                new LetterRequestListQuery("all", null, 1, 20)).rows().get(0);

        assertEquals("Asha Rao", row.employeeName());
        assertEquals("E-101", row.employeeCode());
    }

    @Test
    void issueFromPendingDirectTemplateAssignsPerYearSerial() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("PENDING")));
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(false, true)));
        when(requestRepository.countByTenantIdAndStatusAndIssuedAtBetween(
                eq("tenant-1"), eq("ISSUED"), any(Instant.class), any(Instant.class))).thenReturn(0L);
        when(requestRepository.issuePendingOrApproved(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);

        LetterRequestDTO dto = service.actOnLetterRequest(managerCtx(), "req-1",
                new LetterRequestActionInput("issue", null));

        String expectedSerial = "LTR-" + currentYear() + "-0001";
        assertEquals("ISSUED", dto.status());
        assertEquals(expectedSerial, dto.serialNumber());
        assertTrue(dto.serialNumber().matches("LTR-\\d{4}-\\d{4}"));
        assertNotNull(dto.issuedAt());
        assertNotNull(dto.letterBody());
        assertTrue(dto.letterBody().contains(expectedSerial));
        assertTrue(dto.letterBody().contains("Acme Corp")); // {{companyName}} resolved
        assertTrue(dto.letterBody().contains("{{unknownThing}}")); // unknown placeholders untouched (TS)
    }

    @Test
    void issueApprovalRequiredTemplateFromPendingRejected() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("PENDING")));
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(true, true)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.actOnLetterRequest(
                managerCtx(), "req-1", new LetterRequestActionInput("issue", null)));
        assertEquals("APPROVAL_REQUIRED", ex.errorCode());
        assertEquals(409, ex.status());
        verify(requestRepository, never()).issuePendingOrApproved(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void issueRetriesWithFreshSerialOnUniqueConflict() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("APPROVED")));
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(true, true)));
        when(requestRepository.countByTenantIdAndStatusAndIssuedAtBetween(
                eq("tenant-1"), eq("ISSUED"), any(Instant.class), any(Instant.class)))
                .thenReturn(0L, 1L);
        when(requestRepository.issuePendingOrApproved(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("duplicate serial"))
                .thenReturn(1);

        LetterRequestDTO dto = service.actOnLetterRequest(managerCtx(), "req-1",
                new LetterRequestActionInput("issue", "Issued"));

        assertEquals("LTR-" + currentYear() + "-0002", dto.serialNumber());
        assertEquals("ISSUED", dto.status());
        verify(requestRepository, times(2))
                .issuePendingOrApproved(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void issueSerialExhaustionSurfacesSerialConflict() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("APPROVED")));
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(true, true)));
        when(requestRepository.countByTenantIdAndStatusAndIssuedAtBetween(
                any(), any(), any(), any())).thenReturn(7L);
        when(requestRepository.issuePendingOrApproved(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("duplicate serial"));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.actOnLetterRequest(
                managerCtx(), "req-1", new LetterRequestActionInput("issue", null)));
        assertEquals("SERIAL_CONFLICT", ex.errorCode());
        assertEquals(409, ex.status());
        verify(requestRepository, times(5))
                .issuePendingOrApproved(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void issueRejectedRequestIsNotIssuable() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("REJECTED")));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.actOnLetterRequest(
                managerCtx(), "req-1", new LetterRequestActionInput("issue", null)));
        assertEquals("NOT_ISSUABLE", ex.errorCode());
        assertEquals(409, ex.status());
    }

    // ------------------------------------------------------------------
    // letters:manage gate (audit C-1): an employee holding only
    // letters:request must not approve/issue. Stubs below would let both
    // actions succeed, so a pass proves the gate is the only barrier.
    // ------------------------------------------------------------------

    @Test
    void actApproveWithoutLettersManageForbidden() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("PENDING")));
        when(requestRepository.decidePending(any(), any(), any(), any(), any(), any())).thenReturn(1);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.actOnLetterRequest(
                employeeCtx(), "req-1", new LetterRequestActionInput("approve", "Ok")));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(requestRepository, never()).decidePending(any(), any(), any(), any(), any(), any());
    }

    @Test
    void actIssueWithoutLettersManageForbidden() {
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1"))
                .thenReturn(Optional.of(request("PENDING")));
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(false, true)));
        when(requestRepository.countByTenantIdAndStatusAndIssuedAtBetween(
                eq("tenant-1"), eq("ISSUED"), any(Instant.class), any(Instant.class))).thenReturn(0L);
        when(requestRepository.issuePendingOrApproved(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.actOnLetterRequest(
                employeeCtx(), "req-1", new LetterRequestActionInput("issue", null)));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(requestRepository, never())
                .issuePendingOrApproved(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void approveNotifiesRequesterThroughPort() {
        LetterRequest pending = request("PENDING");
        when(requestRepository.findByIdAndTenantId("req-1", "tenant-1")).thenReturn(Optional.of(pending));
        when(requestRepository.decidePending(eq("req-1"), eq("tenant-1"), eq("APPROVED"),
                eq("hr@example.com"), any(Instant.class), any())).thenReturn(1);
        com.workzenhr.platform.tenant.EmployeeNotificationPort notifications =
                mock(com.workzenhr.platform.tenant.EmployeeNotificationPort.class);
        LetterRequestServiceImpl withPort =
                new LetterRequestServiceImpl(requestRepository, templateRepository, notifications);

        withPort.actOnLetterRequest(managerCtx(), "req-1",
                new LetterRequestActionInput("approve", "Ok"));

        ArgumentCaptor<com.workzenhr.platform.tenant.EmployeeNotification> notice =
                ArgumentCaptor.forClass(com.workzenhr.platform.tenant.EmployeeNotification.class);
        verify(notifications).notifyEmployee(notice.capture());
        assertEquals(pending.getEmployeeId(), notice.getValue().employeeId());
        assertTrue(notice.getValue().title().contains("approved"));
    }

    @Test
    void listEnrichesSignatureStatusFromEnvelope() {
        com.workzenhr.modules.documents.infrastructure.DocumentSignatureRequestRepository signatureRepository =
                mock(com.workzenhr.modules.documents.infrastructure.DocumentSignatureRequestRepository.class);
        LetterRequestServiceImpl wired = new LetterRequestServiceImpl(
                requestRepository, templateRepository, null, signatureRepository);
        LetterRequest issued = request("ISSUED");
        when(requestRepository.findByTenantIdOrderByCreatedAtDesc(eq("tenant-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(issued)));
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template(false, true)));
        com.workzenhr.modules.documents.domain.DocumentSignatureRequest signature =
                new com.workzenhr.modules.documents.domain.DocumentSignatureRequest();
        signature.setId("sig-1");
        signature.setLetterRequestId("req-1");
        signature.setEnvelopeId("MANUAL-1");
        signature.setStatus("SENT");
        when(signatureRepository.findByTenantIdAndLetterRequestIdInOrderByCreatedAtDesc(
                eq("tenant-1"), any())).thenReturn(List.of(signature));

        LetterRequestListResponse response = wired.listLetterRequests(
                managerCtx(), new LetterRequestListQuery("all", null, 1, 20));

        assertEquals(1, response.rows().size());
        assertEquals("SENT", response.rows().get(0).signatureStatus());
        assertEquals("sig-1", response.rows().get(0).signatureRequestId());
        assertEquals("MANUAL-1", response.rows().get(0).signatureEnvelopeId());
    }
}
