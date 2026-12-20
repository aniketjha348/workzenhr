package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.domain.SalaryTemplate;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Save-time validation for customer-authored salary templates: a broken
 * formula or invalid line must fail as a 400 at setup time instead of
 * breaking a payroll run later.
 */
class SalaryTemplateServiceImplValidationTest {

    private static final String TENANT = "tenant-a";

    private final SalaryTemplateRepository templateRepository = mock(SalaryTemplateRepository.class);
    private final TemplateComponentRepository lineRepository = mock(TemplateComponentRepository.class);
    private final SalaryComponentRepository componentRepository = mock(SalaryComponentRepository.class);
    private final SalaryTemplateServiceImpl service = new SalaryTemplateServiceImpl(
            templateRepository, lineRepository, componentRepository);

    private final SalaryComponent basic = component("c-basic", "BASIC");
    private final SalaryComponent hra = component("c-hra", "HRA");
    private final SalaryComponent special = component("c-special", "SPECIAL");

    @BeforeEach
    void stubRepositories() {
        when(componentRepository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(TENANT))
                .thenReturn(List.of(basic, hra, special));
        when(templateRepository.save(any(SalaryTemplate.class))).thenAnswer(inv -> {
            SalaryTemplate template = inv.getArgument(0);
            template.setId("tpl-1");
            return template;
        });
        when(templateRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(anyString()))
                .thenReturn(List.of());
        when(lineRepository.findByTenantIdAndTemplateIdAndDeletedAtIsNullOrderBySortOrderAsc(anyString(), anyString()))
                .thenReturn(List.of());
    }

    private static SalaryComponent component(String id, String key) {
        SalaryComponent component = new SalaryComponent();
        component.setId(id);
        component.setTenantId(TENANT);
        component.setKey(key);
        component.setName(key);
        component.setCategory("EARNING");
        component.setDefaultKind("FIXED");
        return component;
    }

    private static TemplateComponentLineRequest fixed(String componentId, String value, int order) {
        return new TemplateComponentLineRequest(componentId, "FIXED", new BigDecimal(value), null, order);
    }

    private static TemplateComponentLineRequest formula(String componentId, String expression, int order) {
        return new TemplateComponentLineRequest(componentId, "FORMULA", null, expression, order);
    }

    private SalaryTemplateResponse create(List<TemplateComponentLineRequest> lines) {
        return service.createSalaryTemplateForActor(TENANT, "hr@acme.test",
                new SalaryTemplateCreateRequest("Standard", null, false, LocalDate.of(2026, 4, 1), lines));
    }

    @Test
    void acceptsFormulaUsingBuiltInsAndEarlierComponentKeys() {
        SalaryTemplateResponse response = create(List.of(
                fixed("c-basic", "45000", 1),
                formula("c-hra", "BASIC * 0.5", 2),
                formula("c-special", "IF(GROSS > 50000, HRA + 1000, 500)", 3)));

        assertThat(response.name()).isEqualTo("Standard");
        assertThat(response.id()).isEqualTo("tpl-1");
    }

    @Test
    void rejectsUnknownOrForwardReferencedVariables() {
        assertThatThrownBy(() -> create(List.of(formula("c-hra", "BASIC + HRA", 1))))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("Formula for HRA is not valid");
                });
        assertThatThrownBy(() -> create(List.of(
                formula("c-special", "HRA * 0.5", 1),
                fixed("c-hra", "1000", 2))))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
    }

    @Test
    void rejectsMalformedFormulasAtSaveTime() {
        for (String expression : List.of("BASIC *", "(BASIC + 1", "ROUND(BASIC)", "MIN(BASIC)", "BASIC; 1")) {
            assertThatThrownBy(() -> create(List.of(
                    fixed("c-basic", "45000", 1),
                    formula("c-hra", expression, 2))))
                    .isInstanceOfSatisfying(BusinessException.class,
                            error -> assertThat(error.status()).isEqualTo(400));
        }
    }

    @Test
    void rejectsDuplicateComponentsPercentOverflowAndSecondBalanceLine() {
        assertThatThrownBy(() -> create(List.of(
                fixed("c-basic", "45000", 1),
                fixed("c-basic", "1000", 2))))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));

        assertThatThrownBy(() -> create(List.of(
                new TemplateComponentLineRequest("c-hra", "PERCENT_OF_BASIC", new BigDecimal("150"), null, 1))))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));

        assertThatThrownBy(() -> create(List.of(
                new TemplateComponentLineRequest("c-basic", "BALANCE_OF_CTC", null, null, 1),
                new TemplateComponentLineRequest("c-hra", "BALANCE_OF_CTC", null, null, 2))))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
    }

    @Test
    void rejectsUnknownComponentAndUnknownKind() {
        assertThatThrownBy(() -> create(List.of(fixed("c-missing", "100", 1))))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));

        assertThatThrownBy(() -> create(List.of(
                new TemplateComponentLineRequest("c-basic", "MAGIC", new BigDecimal("1"), null, 1))))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(400));
    }
}
