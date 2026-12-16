package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.SalaryTemplate;
import com.workzenhr.modules.payroll.domain.TemplateComponent;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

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

    private final SalaryTemplateRepository templateRepository;
    private final TemplateComponentRepository lineRepository;

    public SalaryTemplateServiceImpl(SalaryTemplateRepository templateRepository,
                                     TemplateComponentRepository lineRepository) {
        this.templateRepository = templateRepository;
        this.lineRepository = lineRepository;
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
        SalaryTemplate saved = templateRepository.save(template);
        replaceLines(tenant, saved.getId(), request.components());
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
        SalaryTemplate saved = templateRepository.save(template);
        if (request.components() != null) {
            replaceLines(tenant, saved.getId(), request.components());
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

    private void replaceLines(String tenantId, String templateId, List<TemplateComponentLineRequest> lines) {
        lineRepository.deleteByTenantIdAndTemplateId(tenantId, templateId);
        if (lines == null) {
            return;
        }
        int index = 0;
        for (TemplateComponentLineRequest line : lines) {
            if (line == null || line.componentId() == null || line.componentId().isBlank()) {
                continue;
            }
            index++;
            TemplateComponent entity = new TemplateComponent();
            entity.setTenantId(tenantId);
            entity.setTemplateId(templateId);
            entity.setComponentId(line.componentId());
            entity.setKind(line.kind());
            entity.setValue(line.value());
            entity.setFormula(PayrollMapper.trimToNull(line.formula()));
            entity.setSortOrder(line.sortOrder() == null ? index : line.sortOrder());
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
