package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Implementation of {@link SalaryComponentService} — port of the salary
 * component master data in {@code payroll-components.service.server.ts}.
 *
 * <p>Rules mirrored: keys are unique per tenant among live components (409),
 * category is free text from the TS enum set, deletes are soft deletes, and
 * listing is ordered by {@code sortOrder}. Values are not validated against a
 * catalogue beyond the request constraints — TS does not either.
 */
@Service
@Transactional(readOnly = true)
public class SalaryComponentServiceImpl implements SalaryComponentService {

    private final SalaryComponentRepository repository;

    public SalaryComponentServiceImpl(SalaryComponentRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<SalaryComponentResponse> listSalaryComponentsForActor(String tenantId, String category) {
        String tenant = PayrollMapper.tenant(tenantId);
        List<SalaryComponent> components = category == null || category.isBlank()
                ? repository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant)
                : repository.findByTenantIdAndCategoryAndDeletedAtIsNullOrderBySortOrderAsc(tenant, category);
        return components.stream().map(PayrollMapper::component).toList();
    }

    @Override
    public SalaryComponentResponse getSalaryComponentForActor(String tenantId, String componentId) {
        return PayrollMapper.component(find(tenantId, componentId));
    }

    @Override
    @Transactional
    public SalaryComponentResponse createSalaryComponentForActor(String tenantId, String actorEmail,
                                                                 SalaryComponentCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String key = PayrollMapper.trimToNull(request.key());
        if (key == null) {
            throw PayrollMapper.invalid("Component key is required.");
        }
        boolean duplicate = repository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant).stream()
                .anyMatch(existing -> key.equalsIgnoreCase(existing.getKey()));
        if (duplicate) {
            throw PayrollMapper.conflict("A component with this key already exists.");
        }
        SalaryComponent component = new SalaryComponent();
        component.setTenantId(tenant);
        component.setKey(key);
        component.setName(PayrollMapper.trimToNull(request.name()) == null ? key : request.name().trim());
        component.setCategory(request.category());
        component.setIsTaxable(request.isTaxable());
        component.setInPfWage(request.inPfWage());
        component.setInEsiWage(request.inEsiWage());
        component.setInBonusWage(request.inBonusWage());
        component.setDefaultKind(request.defaultKind());
        component.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        component.setGlExpenseAccount(PayrollMapper.trimToNull(request.glExpenseAccount()));
        component.setGlLiabilityAccount(PayrollMapper.trimToNull(request.glLiabilityAccount()));
        component.setCreatedAt(java.time.LocalDateTime.now());
        component.setUpdatedAt(java.time.LocalDateTime.now());
        return PayrollMapper.component(repository.save(component));
    }

    @Override
    @Transactional
    public SalaryComponentResponse updateSalaryComponentForActor(String tenantId, String actorEmail,
                                                                 String componentId,
                                                                 SalaryComponentPatchRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        SalaryComponent component = find(tenant, componentId);
        if (request.key() != null) {
            String key = PayrollMapper.trimToNull(request.key());
            if (key == null) {
                throw PayrollMapper.invalid("Component key cannot be blank.");
            }
            boolean duplicate = repository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant).stream()
                    .anyMatch(existing -> !existing.getId().equals(component.getId())
                            && key.equalsIgnoreCase(existing.getKey()));
            if (duplicate) {
                throw PayrollMapper.conflict("A component with this key already exists.");
            }
            component.setKey(key);
        }
        if (request.name() != null) {
            component.setName(request.name().trim());
        }
        if (request.category() != null) {
            component.setCategory(request.category());
        }
        if (request.isTaxable() != null) {
            component.setIsTaxable(request.isTaxable());
        }
        if (request.inPfWage() != null) {
            component.setInPfWage(request.inPfWage());
        }
        if (request.inEsiWage() != null) {
            component.setInEsiWage(request.inEsiWage());
        }
        if (request.inBonusWage() != null) {
            component.setInBonusWage(request.inBonusWage());
        }
        if (request.defaultKind() != null) {
            component.setDefaultKind(request.defaultKind());
        }
        if (request.sortOrder() != null) {
            component.setSortOrder(request.sortOrder());
        }
        // GL mapping (V21): null = unchanged (existing patch semantics);
        // a blank value clears the mapping back to the builder default.
        if (request.glExpenseAccount() != null) {
            component.setGlExpenseAccount(PayrollMapper.trimToNull(request.glExpenseAccount()));
        }
        if (request.glLiabilityAccount() != null) {
            component.setGlLiabilityAccount(PayrollMapper.trimToNull(request.glLiabilityAccount()));
        }
        return PayrollMapper.component(repository.save(component));
    }

    @Override
    @Transactional
    public SalaryComponentResponse deleteSalaryComponentForActor(String tenantId, String actorEmail,
                                                                 String componentId) {
        SalaryComponent component = find(tenantId, componentId);
        component.setDeletedAt(LocalDateTime.now());
        return PayrollMapper.component(repository.save(component));
    }

    private SalaryComponent find(String tenantId, String componentId) {
        return repository.findByTenantIdAndIdAndDeletedAtIsNull(PayrollMapper.tenant(tenantId), componentId)
                .orElseThrow(() -> PayrollMapper.notFound("Salary component"));
    }
}
