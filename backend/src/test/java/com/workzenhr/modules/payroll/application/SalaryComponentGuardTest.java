package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Guards on the customer-owned salary component catalogue: a component that a
 * live template or FBP plan references cannot be deleted, and its key cannot
 * be renamed (existing formulas reference the old key).
 */
class SalaryComponentGuardTest {

    private static final String TENANT = "tenant-a";

    private final SalaryComponentRepository repository = mock(SalaryComponentRepository.class);
    private final TemplateComponentRepository templateLines = mock(TemplateComponentRepository.class);
    private final FbpPlanComponentRepository fbpLines = mock(FbpPlanComponentRepository.class);
    private final SalaryComponentServiceImpl service =
            new SalaryComponentServiceImpl(repository, templateLines, fbpLines);

    private SalaryComponent existing() {
        SalaryComponent component = new SalaryComponent();
        component.setId("comp-1");
        component.setTenantId(TENANT);
        component.setKey("HRA");
        component.setName("HRA");
        component.setCategory("EARNING");
        component.setDefaultKind("FIXED");
        return component;
    }

    @Test
    void deleteIsBlockedWhileALiveTemplateReferencesTheComponent() {
        SalaryComponent component = existing();
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "comp-1"))
                .thenReturn(Optional.of(component));
        when(templateLines.countLiveTemplateReferences(TENANT, "comp-1")).thenReturn(1L);

        assertThatThrownBy(() ->
                service.deleteSalaryComponentForActor(TENANT, "hr@acme.test", "comp-1"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
        verify(repository, never()).save(any(SalaryComponent.class));
    }

    @Test
    void deleteIsBlockedWhileAnFbpPlanReferencesTheComponent() {
        SalaryComponent component = existing();
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "comp-1"))
                .thenReturn(Optional.of(component));
        when(fbpLines.countLivePlanReferences(TENANT, "comp-1")).thenReturn(1L);

        assertThatThrownBy(() ->
                service.deleteSalaryComponentForActor(TENANT, "hr@acme.test", "comp-1"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
        verify(repository, never()).save(any(SalaryComponent.class));
    }

    @Test
    void deleteSoftDeletesAnUnreferencedComponent() {
        SalaryComponent component = existing();
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "comp-1"))
                .thenReturn(Optional.of(component));
        when(repository.save(any(SalaryComponent.class))).thenAnswer(inv -> inv.getArgument(0));

        SalaryComponentResponse response =
                service.deleteSalaryComponentForActor(TENANT, "hr@acme.test", "comp-1");

        assertThat(response.id()).isEqualTo("comp-1");
        assertThat(component.getDeletedAt()).isNotNull();
    }

    @Test
    void keyRenameIsBlockedWhileReferencedButDisplayNameEditIsAllowed() {
        SalaryComponent component = existing();
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "comp-1"))
                .thenReturn(Optional.of(component));
        when(templateLines.countLiveTemplateReferences(TENANT, "comp-1")).thenReturn(1L);

        assertThatThrownBy(() -> service.updateSalaryComponentForActor(TENANT, "hr@acme.test", "comp-1",
                new SalaryComponentPatchRequest("HOUSE_RENT", null, null, null, null, null, null, null, null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));

        when(repository.save(any(SalaryComponent.class))).thenAnswer(inv -> inv.getArgument(0));
        SalaryComponentResponse renamed = service.updateSalaryComponentForActor(TENANT, "hr@acme.test", "comp-1",
                new SalaryComponentPatchRequest(null, "House rent allowance", null, null, null, null, null, null, null, null, null));
        assertThat(renamed.name()).isEqualTo("House rent allowance");
        assertThat(renamed.key()).isEqualTo("HRA");
    }

    @Test
    void invalidComponentKeysAreRejectedOnCreate() {
        when(repository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of());

        assertThatThrownBy(() -> service.createSalaryComponentForActor(TENANT, "hr@acme.test",
                new SalaryComponentCreateRequest("BAD KEY!", "Bad", "EARNING", true, false, true, false,
                        "FIXED", 1, null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
    }
}
