package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.calculators.PayrollFormula;
import com.workzenhr.modules.payroll.calculators.SalaryComponents;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.domain.SalaryTemplate;
import com.workzenhr.modules.payroll.domain.TemplateComponent;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Implementation of {@link SalaryTemplateService} — port of the salary
 * template master data ({@code payroll-templates.service.server.ts}).
 *
 * <p>Rules mirrored: a tenant has at most one default template (marking a new
 * one default clears the previous default), components are replaced wholesale
 * on update (the TS writer deletes and re-inserts the lines), lines keep their
 * sort order, and deletes are soft deletes. Component/lines are returned on
 * read, ordered by {@code sortOrder}.
 */
@Service
@Transactional(readOnly = true)
public class SalaryTemplateServiceImpl implements SalaryTemplateService {

    private static final Set<String> ALLOWED_KINDS = Set.of(
            SalaryComponents.KIND_FIXED,
            SalaryComponents.KIND_PERCENT_OF_BASIC,
            SalaryComponents.KIND_PERCENT_OF_GROSS,
            SalaryComponents.KIND_PERCENT_OF_CTC,
            SalaryComponents.KIND_BALANCE_OF_CTC,
            SalaryComponents.KIND_FORMULA);
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    /** Sample basis used only for save-time formula syntax/reference validation. */
    private static final BigDecimal SAMPLE_BASIS = new BigDecimal("100000");
    private static final BigDecimal SAMPLE_LINE_AMOUNT = new BigDecimal("1000");

    private final SalaryTemplateRepository templateRepository;
    private final TemplateComponentRepository lineRepository;
    private final SalaryComponentRepository componentRepository;

    public SalaryTemplateServiceImpl(SalaryTemplateRepository templateRepository,
                                     TemplateComponentRepository lineRepository,
                                     SalaryComponentRepository componentRepository) {
        this.templateRepository = templateRepository;
        this.lineRepository = lineRepository;
        this.componentRepository = componentRepository;
    }

    @Override
    public List<SalaryTemplateResponse> listSalaryTemplatesForActor(String tenantId) {
        return templateRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(PayrollMapper.tenant(tenantId))
                .stream().map(this::toResponse).toList();
    }

    @Override
    public SalaryTemplateResponse getSalaryTemplateForActor(String tenantId, String templateId) {
        return toResponse(find(tenantId, templateId));
    }

    @Override
    @Transactional
    public SalaryTemplateResponse createSalaryTemplateForActor(String tenantId, String actorEmail,
                                                               SalaryTemplateCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String name = PayrollMapper.trimToNull(request.name());
        if (name == null) {
            throw PayrollMapper.invalid("Template name is required.");
        }
        boolean isDefault = Boolean.TRUE.equals(request.isDefault());
        if (isDefault) {
            clearExistingDefault(tenant);
        }
        SalaryTemplate template = new SalaryTemplate();
        template.setTenantId(tenant);
        template.setName(name);
        template.setDescription(PayrollMapper.trimToNull(request.description()));
        template.setIsDefault(isDefault);
        template.setEffectiveFrom(request.effectiveFrom() == null ? com.workzenhr.platform.tenant.TenantDates.today(tenant) : request.effectiveFrom());
        List<TemplateComponentLineRequest> normalizedLines = validateLines(tenant, request.components());
        SalaryTemplate saved = templateRepository.save(template);
        replaceLines(tenant, saved.getId(), normalizedLines);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public SalaryTemplateResponse updateSalaryTemplateForActor(String tenantId, String actorEmail,
                                                               String templateId,
                                                               SalaryTemplatePatchRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        SalaryTemplate template = find(tenant, templateId);
        if (request.name() != null) {
            String name = PayrollMapper.trimToNull(request.name());
            if (name == null) {
                throw PayrollMapper.invalid("Template name cannot be blank.");
            }
            template.setName(name);
        }
        if (request.description() != null) {
            template.setDescription(PayrollMapper.trimToNull(request.description()));
        }
        if (request.isDefault() != null) {
            if (request.isDefault()) {
                clearExistingDefault(tenant);
            }
            template.setIsDefault(request.isDefault());
        }
        if (request.effectiveFrom() != null) {
            template.setEffectiveFrom(request.effectiveFrom());
        }
        List<TemplateComponentLineRequest> normalizedLines =
                request.components() == null ? null : validateLines(tenant, request.components());
        SalaryTemplate saved = templateRepository.save(template);
        if (normalizedLines != null) {
            replaceLines(tenant, saved.getId(), normalizedLines);
        }
        return toResponse(saved);
    }

    @Override
    @Transactional
    public SalaryTemplateResponse deleteSalaryTemplateForActor(String tenantId, String actorEmail,
                                                               String templateId) {
        SalaryTemplate template = find(tenantId, templateId);
        template.setDeletedAt(LocalDateTime.now());
        return toResponse(templateRepository.save(template));
    }

    private void clearExistingDefault(String tenantId) {
        templateRepository.findFirstByTenantIdAndIsDefaultTrueAndDeletedAtIsNull(tenantId).ifPresent(existing -> {
            existing.setIsDefault(false);
            templateRepository.save(existing);
        });
    }

    /**
     * Validates customer-authored template lines before they are persisted so
     * a broken formula or bad kind fails as a 400 at setup time instead of
     * breaking a whole payroll run later. Formula lines are checked against
     * the same safe DSL the engine evaluates (variables BASIC/GROSS/CTC/
     * RUNNING, MIN/MAX/IF, and component keys of earlier lines only).
     */
    private List<TemplateComponentLineRequest> validateLines(String tenantId,
                                                             List<TemplateComponentLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            return List.of();
        }
        Map<String, SalaryComponent> componentsById = new HashMap<>();
        for (SalaryComponent component : componentRepository
                .findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenantId)) {
            componentsById.put(component.getId(), component);
        }
        List<IndexedLine> ordered = new ArrayList<>();
        int position = 0;
        for (TemplateComponentLineRequest line : lines) {
            if (line == null || line.componentId() == null || line.componentId().isBlank()) {
                continue;
            }
            ordered.add(new IndexedLine(position++, line));
        }
        ordered.sort(Comparator.comparingInt((IndexedLine item) ->
                item.line().sortOrder() == null ? item.position() : item.line().sortOrder()));

        List<TemplateComponentLineRequest> normalized = new ArrayList<>(ordered.size());
        Set<String> seenComponents = new HashSet<>();
        Map<String, BigDecimal> priorLineAmounts = new HashMap<>();
        int balanceOfCtcLines = 0;
        int sortOrder = 0;
        for (IndexedLine item : ordered) {
            TemplateComponentLineRequest line = item.line();
            String componentId = line.componentId().trim();
            SalaryComponent component = componentsById.get(componentId);
            if (component == null) {
                throw PayrollMapper.invalid("Salary component " + componentId + " does not exist for this company.");
            }
            String componentKey = componentKeyOf(component);
            if (!seenComponents.add(component.getId())) {
                throw PayrollMapper.invalid("Each salary component can appear only once in a template (" + componentKey + ").");
            }
            String kind = normalizeKind(line.kind(), component, componentKey);
            BigDecimal value = line.value();
            String formula = null;
            switch (kind) {
                case SalaryComponents.KIND_FIXED -> requireNonNegativeValue(value, kind, componentKey);
                case SalaryComponents.KIND_PERCENT_OF_BASIC,
                     SalaryComponents.KIND_PERCENT_OF_GROSS,
                     SalaryComponents.KIND_PERCENT_OF_CTC -> {
                    requireNonNegativeValue(value, kind, componentKey);
                    if (value.compareTo(HUNDRED) > 0) {
                        throw PayrollMapper.invalid(
                                "Percentage for " + componentKey + " must be between 0 and 100.");
                    }
                }
                case SalaryComponents.KIND_BALANCE_OF_CTC -> {
                    balanceOfCtcLines++;
                    if (balanceOfCtcLines > 1) {
                        throw PayrollMapper.invalid("Only one BALANCE_OF_CTC line is allowed per template.");
                    }
                    value = null;
                }
                case SalaryComponents.KIND_FORMULA -> {
                    formula = PayrollMapper.trimToNull(line.formula());
                    if (formula == null) {
                        throw PayrollMapper.invalid("Formula is required for " + componentKey + ".");
                    }
                    try {
                        PayrollFormula.evaluate(formula, new PayrollFormula.Context(
                                SAMPLE_BASIS, SAMPLE_BASIS, SAMPLE_BASIS, SAMPLE_BASIS, priorLineAmounts));
                    } catch (IllegalArgumentException ex) {
                        throw PayrollMapper.invalid(
                                "Formula for " + componentKey + " is not valid: " + ex.getMessage());
                    }
                    value = null;
                }
                default -> throw PayrollMapper.invalid("Unknown component kind " + kind + ".");
            }
            priorLineAmounts.put(componentKey, SAMPLE_LINE_AMOUNT);
            normalized.add(new TemplateComponentLineRequest(
                    component.getId(), kind, value, formula, ++sortOrder));
        }
        return normalized;
    }

    private static String componentKeyOf(SalaryComponent component) {
        String key = component.getKey();
        if (key == null || key.isBlank()) {
            return component.getId();
        }
        return key.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeKind(String rawKind, SalaryComponent component, String componentKey) {
        String kind = PayrollMapper.trimToNull(rawKind);
        if (kind == null) {
            String fromComponent = PayrollMapper.trimToNull(component.getDefaultKind());
            kind = fromComponent != null && ALLOWED_KINDS.contains(fromComponent.toUpperCase(Locale.ROOT))
                    ? fromComponent.toUpperCase(Locale.ROOT)
                    : SalaryComponents.KIND_FIXED;
        } else {
            kind = kind.toUpperCase(Locale.ROOT);
        }
        if (!ALLOWED_KINDS.contains(kind)) {
            throw PayrollMapper.invalid("Unknown component kind '" + rawKind + "' on " + componentKey
                    + ". Use FIXED, PERCENT_OF_BASIC, PERCENT_OF_GROSS, PERCENT_OF_CTC, BALANCE_OF_CTC or FORMULA.");
        }
        return kind;
    }

    private static void requireNonNegativeValue(BigDecimal value, String kind, String componentKey) {
        if (value == null) {
            throw PayrollMapper.invalid("A value is required for " + kind + " on " + componentKey + ".");
        }
        if (value.signum() < 0) {
            throw PayrollMapper.invalid("Value for " + componentKey + " cannot be negative.");
        }
    }

    private record IndexedLine(int position, TemplateComponentLineRequest line) {
    }

    private void replaceLines(String tenantId, String templateId, List<TemplateComponentLineRequest> lines) {
        lineRepository.deleteByTenantIdAndTemplateId(tenantId, templateId);
        for (TemplateComponentLineRequest line : lines) {
            TemplateComponent entity = new TemplateComponent();
            entity.setTenantId(tenantId);
            entity.setTemplateId(templateId);
            entity.setComponentId(line.componentId());
            entity.setKind(line.kind());
            entity.setValue(line.value());
            entity.setFormula(line.formula());
            entity.setSortOrder(line.sortOrder());
            lineRepository.save(entity);
        }
    }

    private SalaryTemplate find(String tenantId, String templateId) {
        return templateRepository.findByTenantIdAndIdAndDeletedAtIsNull(PayrollMapper.tenant(tenantId), templateId)
                .orElseThrow(() -> PayrollMapper.notFound("Salary template"));
    }

    private SalaryTemplateResponse toResponse(SalaryTemplate template) {
        List<TemplateComponentResponse> components = lineRepository
                .findByTenantIdAndTemplateIdAndDeletedAtIsNullOrderBySortOrderAsc(
                        template.getTenantId(), template.getId())
                .stream().map(PayrollMapper::templateLine).toList();
        return new SalaryTemplateResponse(template.getId(), template.getName(), template.getDescription(),
                template.getIsDefault(), template.getEffectiveFrom(), components, template.getCreatedAt(),
                template.getUpdatedAt());
    }
}
