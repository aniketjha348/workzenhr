package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * V21 GL-mapping fields on the salary-component write path: create persists
 * them (trimmed, blank → null), patch keeps the existing null = unchanged
 * semantics, and a blank patch value clears a mapping back to the builder
 * default. Response carries both fields.
 */
class SalaryComponentGlMappingTest {

    private static final String TENANT = "tenant-a";

    private final SalaryComponentRepository repository = mock(SalaryComponentRepository.class);
    private final SalaryComponentServiceImpl service = new SalaryComponentServiceImpl(
            repository,
            mock(TemplateComponentRepository.class),
            mock(FbpPlanComponentRepository.class));

    @Test
    void createPersistsGlMappingTrimmed() {
        when(repository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of());
        when(repository.save(any(SalaryComponent.class))).thenAnswer(inv -> {
            SalaryComponent component = inv.getArgument(0);
            component.setId("comp-gl-1");
            return component;
        });

        SalaryComponentResponse response = service.createSalaryComponentForActor(TENANT, "hr@acme.test",
                new SalaryComponentCreateRequest("BASIC", "Basic", "EARNING", true, true, true, true,
                        "FIXED", 10, " 6100-BASIC ", " "));

        assertThat(response.glExpenseAccount()).isEqualTo("6100-BASIC");
        assertThat(response.glLiabilityAccount()).isNull();
        ArgumentCaptor<SalaryComponent> captor = ArgumentCaptor.forClass(SalaryComponent.class);
        org.mockito.Mockito.verify(repository).save(captor.capture());
        assertThat(captor.getValue().getGlExpenseAccount()).isEqualTo("6100-BASIC");
        assertThat(captor.getValue().getGlLiabilityAccount()).isNull();
    }

    @Test
    void patchNullIsUnchangedAndBlankClears() {
        SalaryComponent existing = new SalaryComponent();
        existing.setId("comp-1");
        existing.setTenantId(TENANT);
        existing.setKey("BASIC");
        existing.setGlExpenseAccount("6100-BASIC");
        existing.setGlLiabilityAccount("2110-OLD");
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "comp-1"))
                .thenReturn(Optional.of(existing));
        when(repository.save(any(SalaryComponent.class))).thenAnswer(inv -> inv.getArgument(0));

        SalaryComponentResponse response = service.updateSalaryComponentForActor(TENANT, "hr@acme.test",
                "comp-1", new SalaryComponentPatchRequest(null, null, null, null, null, null, null,
                        null, null, null, ""));

        assertThat(response.glExpenseAccount()).isEqualTo("6100-BASIC");
        assertThat(response.glLiabilityAccount()).isNull();
        assertThat(existing.getGlExpenseAccount()).isEqualTo("6100-BASIC");
        assertThat(existing.getGlLiabilityAccount()).isNull();
    }
}
