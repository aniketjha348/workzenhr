package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.LetterTemplate;
import com.workzenhr.modules.documents.infrastructure.LetterRequestRepository;
import com.workzenhr.modules.documents.infrastructure.LetterTemplateRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LetterTemplateServiceImplTest {

    private LetterTemplateRepository templateRepository;
    private LetterRequestRepository requestRepository;
    private LetterTemplateServiceImpl service;

    @BeforeEach
    void setUp() {
        templateRepository = mock(LetterTemplateRepository.class);
        requestRepository = mock(LetterRequestRepository.class);
        service = new LetterTemplateServiceImpl(templateRepository, requestRepository);
        when(templateRepository.save(any(LetterTemplate.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static LetterActorContext managerCtx() {
        return new LetterActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "Acme",
                List.of("letters:manage"), null);
    }

    private static LetterActorContext memberCtx() {
        return new LetterActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "Acme",
                List.of(), "emp-1");
    }

    private LetterTemplate template(String id, String name, boolean active) {
        LetterTemplate t = new LetterTemplate();
        t.setId(id);
        t.setTenantId("tenant-1");
        t.setName(name);
        t.setKind("EXPERIENCE");
        t.setBody("Dear {{employeeName}}, thanks for {{companyName}}.");
        t.setRequiresApproval(true);
        t.setActive(active);
        return t;
    }

    @Test
    void createDefaultsRequiresApprovalAndActive() {
        LetterTemplateDTO dto = service.createLetterTemplate(managerCtx(), new LetterTemplateCreateInput(
                "  Experience Letter  ", "EXPERIENCE", "Dear {{employeeName}}, thank you.", null, null));

        assertEquals("Experience Letter", dto.name());
        assertTrue(dto.requiresApproval());
        assertTrue(dto.active());

        ArgumentCaptor<LetterTemplate> captor = ArgumentCaptor.forClass(LetterTemplate.class);
        verify(templateRepository).save(captor.capture());
        assertEquals("tenant-1", captor.getValue().getTenantId());
        assertEquals("Experience Letter", captor.getValue().getName());
        assertNotNull(captor.getValue().getCreatedAt());
    }

    @Test
    void createDuplicateNameRejectedViaFinder() {
        when(templateRepository.findByTenantIdAndNameAndDeletedAtIsNull("tenant-1", "Experience Letter"))
                .thenReturn(Optional.of(template("tpl-9", "Experience Letter", true)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createLetterTemplate(
                managerCtx(), new LetterTemplateCreateInput(
                        "Experience Letter", "EXPERIENCE", "Dear {{employeeName}}, thank you.", null, null)));
        assertEquals("DUPLICATE_NAME", ex.errorCode());
        assertEquals(409, ex.status());
        verify(templateRepository, never()).save(any(LetterTemplate.class));
    }

    @Test
    void createDuplicateNameRejectedViaListBackstop() {
        when(templateRepository.findByTenantIdAndNameAndDeletedAtIsNull("tenant-1", "Experience Letter"))
                .thenReturn(Optional.empty());
        when(templateRepository.existsByTenantIdAndNameAndDeletedAtIsNull("tenant-1", "Experience Letter"))
                .thenReturn(false);
        when(templateRepository.findByTenantIdAndDeletedAtIsNullOrderByActiveDescNameAsc("tenant-1"))
                .thenReturn(List.of(template("tpl-9", "Experience Letter", true)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createLetterTemplate(
                managerCtx(), new LetterTemplateCreateInput(
                        "Experience Letter", "EXPERIENCE", "Dear {{employeeName}}, thank you.", null, null)));
        assertEquals("DUPLICATE_NAME", ex.errorCode());
        verify(templateRepository, never()).save(any(LetterTemplate.class));
    }

    @Test
    void createValidatesBodyPlaceholderAndKind() {
        assertThrows(BusinessException.class, () -> service.createLetterTemplate(
                managerCtx(), new LetterTemplateCreateInput(
                        "Valid Name", "EXPERIENCE", "Body without any placeholder here.", null, null)));
        assertThrows(BusinessException.class, () -> service.createLetterTemplate(
                managerCtx(), new LetterTemplateCreateInput(
                        "Valid Name", "NOPE_KIND", "Dear {{employeeName}}, thank you.", null, null)));
        assertThrows(BusinessException.class, () -> service.createLetterTemplate(
                managerCtx(), new LetterTemplateCreateInput(
                        "x", "EXPERIENCE", "Dear {{employeeName}}, thank you.", null, null)));
        verify(templateRepository, never()).save(any(LetterTemplate.class));
    }

    @Test
    void listNonManagerSeesActiveOnlyManagerSeesAll() {
        LetterTemplate active = template("tpl-1", "Active One", true);
        LetterTemplate inactive = template("tpl-2", "Inactive One", false);
        when(templateRepository.findByTenantIdAndDeletedAtIsNullAndActiveTrueOrderByActiveDescNameAsc("tenant-1"))
                .thenReturn(List.of(active));
        when(templateRepository.findByTenantIdAndDeletedAtIsNullOrderByActiveDescNameAsc("tenant-1"))
                .thenReturn(List.of(active, inactive));

        assertEquals(1, service.listLetterTemplates(memberCtx()).size());
        assertEquals(2, service.listLetterTemplates(managerCtx()).size());
    }

    @Test
    void patchUpdatesProvidedFields() {
        LetterTemplate existing = template("tpl-1", "Old Name", true);
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(existing));

        LetterTemplateDTO dto = service.patchLetterTemplate(managerCtx(), "tpl-1",
                new LetterTemplatePatchInput("New Name", null, null, null, false));

        assertEquals("New Name", dto.name());
        assertFalse(dto.active());
        assertEquals("EXPERIENCE", dto.kind());
        assertNotNull(existing.getUpdatedAt());
    }

    @Test
    void patchRequiresAtLeastOneField() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template("tpl-1", "Old Name", true)));
        assertThrows(BusinessException.class, () -> service.patchLetterTemplate(managerCtx(), "tpl-1",
                new LetterTemplatePatchInput(null, null, null, null, null)));
        verify(templateRepository, never()).save(any(LetterTemplate.class));
    }

    @Test
    void patchDuplicateNameRejected() {
        LetterTemplate existing = template("tpl-1", "Old Name", true);
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        when(templateRepository.findByTenantIdAndNameAndDeletedAtIsNull("tenant-1", "Taken Name"))
                .thenReturn(Optional.of(template("tpl-2", "Taken Name", true)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.patchLetterTemplate(
                managerCtx(), "tpl-1", new LetterTemplatePatchInput("Taken Name", null, null, null, null)));
        assertEquals("DUPLICATE_NAME", ex.errorCode());
    }

    @Test
    void patchOtherTenantTemplateIsNotFound() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-2"))
                .thenReturn(Optional.empty());
        LetterActorContext other = new LetterActorContext("tenant-2", "hr@example.com", "HR_ADMIN", "Other",
                List.of("letters:manage"), null);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.patchLetterTemplate(
                other, "tpl-1", new LetterTemplatePatchInput("New Name", null, null, null, null)));
        assertEquals("NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
    }

    @Test
    void deleteInUseTemplateRefused() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template("tpl-1", "Exp", true)));
        when(requestRepository.countByTenantIdAndTemplateId("tenant-1", "tpl-1")).thenReturn(3L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteLetterTemplate(managerCtx(), "tpl-1"));
        assertEquals("TEMPLATE_IN_USE", ex.errorCode());
        assertEquals(409, ex.status());
        verify(templateRepository, never()).save(any(LetterTemplate.class));
    }

    // ------------------------------------------------------------------
    // letters:manage gate (audit C-1): member without the permission must
    // not create/patch/delete templates. Stubs below would let every
    // operation succeed, so a pass proves the gate is the only barrier.
    // ------------------------------------------------------------------

    @Test
    void createWithoutLettersManageForbidden() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.createLetterTemplate(
                memberCtx(), new LetterTemplateCreateInput(
                        "Experience Letter", "EXPERIENCE", "Dear {{employeeName}}, thank you.", false, null)));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(templateRepository, never()).save(any(LetterTemplate.class));
    }

    @Test
    void patchWithoutLettersManageForbidden() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template("tpl-1", "Old Name", true)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.patchLetterTemplate(
                memberCtx(), "tpl-1", new LetterTemplatePatchInput(null, null, null, false, null)));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(templateRepository, never()).save(any(LetterTemplate.class));
    }

    @Test
    void deleteWithoutLettersManageForbidden() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template("tpl-1", "Exp", true)));
        when(requestRepository.countByTenantIdAndTemplateId("tenant-1", "tpl-1")).thenReturn(0L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteLetterTemplate(memberCtx(), "tpl-1"));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
        verify(templateRepository, never()).save(any(LetterTemplate.class));
    }

    @Test
    void deleteUnusedTemplateSoftDeletes() {
        LetterTemplate existing = template("tpl-1", "Exp", true);
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        when(requestRepository.countByTenantIdAndTemplateId("tenant-1", "tpl-1")).thenReturn(0L);

        service.deleteLetterTemplate(managerCtx(), "tpl-1");

        assertNotNull(existing.getDeletedAt());
        verify(templateRepository).save(existing);
    }
}
