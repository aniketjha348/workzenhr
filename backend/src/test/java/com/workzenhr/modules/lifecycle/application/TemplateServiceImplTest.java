package com.workzenhr.modules.lifecycle.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.lifecycle.domain.HrTaskTemplate;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TemplateServiceImplTest {

    private HrTaskTemplateRepository repository;
    private TemplateServiceImpl service;

    private static LifecycleActorContext ctx() {
        return new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");
    }

    @BeforeEach
    void setUp() {
        repository = mock(HrTaskTemplateRepository.class);
        service = new TemplateServiceImpl(repository);
        when(repository.save(any(HrTaskTemplate.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static HrTaskTemplate template(String id, String kind, String title) {
        HrTaskTemplate t = new HrTaskTemplate();
        t.setId(id);
        t.setTenantId("tenant-1");
        t.setKind(kind);
        t.setTitle(title);
        t.setCategory("HR");
        t.setOffsetDays(0);
        t.setActive(true);
        return t;
    }

    @Test
    void listDelegatesTenantScopedQuery() {
        when(repository.findByTenantIdAndDeletedAtIsNullOrderByKindAscCategoryAscTitleAsc("tenant-1"))
                .thenReturn(List.of(template("t1", "EXIT", "Return laptop"), template("t2", "ONBOARDING", "Welcome")));

        TemplateListResponseDto response = service.listTemplates(ctx());

        assertEquals(2, response.rows().size());
        assertEquals("Return laptop", response.rows().get(0).title());
        verify(repository).findByTenantIdAndDeletedAtIsNullOrderByKindAscCategoryAscTitleAsc("tenant-1");
    }

    @Test
    void createAppliesTsDefaultsAndTenantFromActor() {
        when(repository.findFirstByTenantIdAndKindAndTitleAndDeletedAtIsNull("tenant-1", "EXIT", "Return laptop"))
                .thenReturn(Optional.empty());

        TemplateResponseDto response = service.createTemplate(ctx(),
                new TemplateCreateRequestDto("EXIT", "Return laptop", null, null, null, null));

        ArgumentCaptor<HrTaskTemplate> captor = ArgumentCaptor.forClass(HrTaskTemplate.class);
        verify(repository).save(captor.capture());
        HrTaskTemplate saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("EXIT", saved.getKind());
        assertEquals("HR", saved.getCategory());
        assertEquals(0, saved.getOffsetDays());
        assertEquals(Boolean.TRUE, saved.getActive());
        assertEquals("Return laptop", response.template().title());
    }

    @Test
    void createDuplicateTitleInSameKindRejected() {
        when(repository.findFirstByTenantIdAndKindAndTitleAndDeletedAtIsNull("tenant-1", "EXIT", "Return laptop"))
                .thenReturn(Optional.of(template("t1", "EXIT", "Return laptop")));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createTemplate(ctx(),
                new TemplateCreateRequestDto("EXIT", "Return laptop", null, "IT", 3, true)));

        assertEquals("CONFLICT", ex.errorCode());
        assertEquals(409, ex.status());
        verify(repository, never()).save(any());
    }

    @Test
    void patchAppliesOnlyPresentFields() {
        HrTaskTemplate existing = template("t1", "EXIT", "Return laptop");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("t1", "tenant-1"))
                .thenReturn(Optional.of(existing));

        service.patchTemplate(ctx(), "t1",
                new TemplatePatchRequestDto(null, null, "Hand back the machine", "IT", -2, false));

        assertEquals("Return laptop", existing.getTitle());
        assertEquals("Hand back the machine", existing.getDescription());
        assertEquals("IT", existing.getCategory());
        assertEquals(-2, existing.getOffsetDays());
        assertEquals(Boolean.FALSE, existing.getActive());
    }

    @Test
    void deleteSoftDeletes() {
        HrTaskTemplate existing = template("t1", "EXIT", "Return laptop");
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("t1", "tenant-1"))
                .thenReturn(Optional.of(existing));

        OkDto response = service.deleteTemplate(ctx(), "t1");

        assertTrue(response.ok());
        assertNotNull(existing.getDeletedAt());
    }

    // ---- V14 versioning + scoping ----------------------------------------

    @Test
    void createDefaultsVersionOneAndStoresScopingFields() {
        when(repository.findFirstByTenantIdAndKindAndTitleAndDeletedAtIsNull(
                org.mockito.ArgumentMatchers.eq("tenant-1"), org.mockito.ArgumentMatchers.eq("ONBOARDING"),
                org.mockito.ArgumentMatchers.eq("Welcome"))).thenReturn(Optional.empty());

        TemplateResponseDto response = service.createTemplate(ctx(),
                new TemplateCreateRequestDto("ONBOARDING", "Welcome", null, null, null, null,
                        "dept-1", null, null, "FULL_TIME", true, 3, null));

        ArgumentCaptor<HrTaskTemplate> captor = ArgumentCaptor.forClass(HrTaskTemplate.class);
        verify(repository).save(captor.capture());
        assertEquals(1, captor.getValue().getVersionNo());
        assertEquals("dept-1", captor.getValue().getDepartmentId());
        assertEquals("FULL_TIME", captor.getValue().getEmploymentType());
        assertEquals(Boolean.TRUE, captor.getValue().getMandatory());
        assertEquals(3, captor.getValue().getRemindBeforeDays());
        assertEquals(1, response.template().versionNo());
    }

    @Test
    void substantivePatchBumpsVersionActiveOnlyDoesNot() {
        HrTaskTemplate existing = template("t1", "EXIT", "Return laptop");
        existing.setVersionNo(1);
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("t1", "tenant-1"))
                .thenReturn(Optional.of(existing));

        service.patchTemplate(ctx(), "t1", new TemplatePatchRequestDto(
                null, null, "Hand back the machine", null, null, null,
                null, null, null, null, null, null, null));
        assertEquals(2, existing.getVersionNo());

        service.patchTemplate(ctx(), "t1", new TemplatePatchRequestDto(
                null, null, null, null, null, false,
                null, null, null, null, null, null, null));
        assertEquals(2, existing.getVersionNo());
        assertEquals(Boolean.FALSE, existing.getActive());
    }

    @Test
    void templateAppliesWildcardMatchAndMismatch() {
        HrTaskTemplate wildcard = template("t1", "ONBOARDING", "All");
        assertTrue(TemplateServiceImpl.templateApplies(wildcard, "dept-1", "des-1", "loc-1", "INTERN"));

        HrTaskTemplate scoped = template("t2", "ONBOARDING", "Eng");
        scoped.setDepartmentId("dept-1");
        scoped.setEmploymentType("FULL_TIME");
        assertTrue(TemplateServiceImpl.templateApplies(scoped, "dept-1", null, null, "FULL_TIME"));
        // scoped template never applies to an unknown/unscoped subject
        org.junit.jupiter.api.Assertions.assertFalse(
                TemplateServiceImpl.templateApplies(scoped, null, null, null, "FULL_TIME"));
        org.junit.jupiter.api.Assertions.assertFalse(
                TemplateServiceImpl.templateApplies(scoped, "dept-2", null, null, "FULL_TIME"));
        org.junit.jupiter.api.Assertions.assertFalse(
                TemplateServiceImpl.templateApplies(scoped, "dept-1", null, null, "INTERN"));
    }

    @Test
    void missingTenantRejected() {
        assertThrows(BusinessException.class,
                () -> service.listTemplates(new LifecycleActorContext(null, "hr@example.com", "HR_ADMIN")));
    }
}
