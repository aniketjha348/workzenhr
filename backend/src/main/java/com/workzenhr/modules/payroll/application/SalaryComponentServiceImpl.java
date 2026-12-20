package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.calculators.SalaryComponentDefinition;
import com.workzenhr.modules.payroll.calculators.SalaryComponents;
import com.workzenhr.modules.payroll.domain.SalaryComponent;
import com.workzenhr.modules.payroll.infrastructure.FbpPlanComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryComponentRepository;
import com.workzenhr.modules.payroll.infrastructure.TemplateComponentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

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

    private static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]*$");
    private static final Set<String> ALLOWED_KINDS = Set.of(
            SalaryComponents.KIND_FIXED,
            SalaryComponents.KIND_PERCENT_OF_BASIC,
            SalaryComponents.KIND_PERCENT_OF_GROSS,
            SalaryComponents.KIND_PERCENT_OF_CTC,
            SalaryComponents.KIND_BALANCE_OF_CTC,
            SalaryComponents.KIND_FORMULA);

    private final SalaryComponentRepository repository;
    private final TemplateComponentRepository templateComponentRepository;
    private final FbpPlanComponentRepository fbpPlanComponentRepository;

    public SalaryComponentServiceImpl(SalaryComponentRepository repository,
                                      TemplateComponentRepository templateComponentRepository,
                                      FbpPlanComponentRepository fbpPlanComponentRepository) {
        this.repository = repository;
        this.templateComponentRepository = templateComponentRepository;
        this.fbpPlanComponentRepository = fbpPlanComponentRepository;
    }

    @Override
    @Transactional
    public List<SalaryComponentResponse> listSalaryComponentsForActor(String tenantId, String category) {
        String tenant = PayrollMapper.tenant(tenantId);
        ensureDefaultComponents(tenant);
        List<SalaryComponent> components = category == null || category.isBlank()
                ? repository.findByTenantIdAndDeletedAtIsNullOrderBySortOrderAsc(tenant)
                : repository.findByTenantIdAndCategoryAndDeletedAtIsNullOrderBySortOrderAsc(tenant, category);
        return components.stream().map(PayrollMapper::component).toList();
    }

    /**
     * Seeds the four default salary components (BASIC, HRA, OTHER_ALLOWANCES,
     * VARIABLE_PAY) the first time a tenant lists its catalogue, so salary
     * templates and FBP plans work out of the box. A tenant that has ever
     * owned component rows (including soft-deleted ones) is left untouched —
     * deleting every component must not resurrect defaults.
     */
    private void ensureDefaultComponents(String tenant) {
        if (repository.existsByTenantId(tenant)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<SalaryComponent> defaults = new ArrayList<>(SalaryComponents.DEFAULT_SALARY_COMPONENTS.size());
        for (SalaryComponentDefinition def : SalaryComponents.DEFAULT_SALARY_COMPONENTS) {
            SalaryComponent component = new SalaryComponent();
            component.setTenantId(tenant);
            component.setKey(def.key());
            component.setName(def.name());
            component.setCategory(def.category());
            component.setIsTaxable(def.isTaxable());
            component.setInPfWage(def.inPfWage());
            component.setInEsiWage(def.inEsiWage());
            component.setInBonusWage(def.inBonusWage());
            component.setDefaultKind(def.defaultKind());
            component.setSortOrder(def.sortOrder());
            component.setCreatedAt(now);
            component.setUpdatedAt(now);
            defaults.add(component);
        }
        repository.saveAll(defaults);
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
        String key = normalizeKey(request.key());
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
        component.setDefaultKind(normalizeDefaultKind(request.defaultKind()));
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
            String key = normalizeKey(request.key());
            boolean keyChanged = component.getKey() == null || !key.equalsIgnoreCase(component.getKey());
            if (keyChanged && isReferenced(tenant, component.getId())) {
                throw PayrollMapper.conflict(
                        "This component key is referenced by a salary template or FBP plan. "
                                + "Create a new component instead of changing the key.");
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
            component.setDefaultKind(normalizeDefaultKind(request.defaultKind()));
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
        String tenant = PayrollMapper.tenant(tenantId);
        SalaryComponent component = find(tenant, componentId);
        if (templateComponentRepository.countLiveTemplateReferences(tenant, component.getId()) > 0) {
            throw PayrollMapper.conflict(
                    "This component is used by a salary template. Remove it from the template before deleting.");
        }
        if (fbpPlanComponentRepository.countLivePlanReferences(tenant, component.getId()) > 0) {
            throw PayrollMapper.conflict(
                    "This component is used by an FBP plan. Remove it from the plan before deleting.");
        }
        component.setDeletedAt(LocalDateTime.now());
        return PayrollMapper.component(repository.save(component));
    }

    private boolean isReferenced(String tenant, String componentId) {
        return templateComponentRepository.countLiveTemplateReferences(tenant, componentId) > 0
                || fbpPlanComponentRepository.countLivePlanReferences(tenant, componentId) > 0;
    }

    private static String normalizeKey(String rawKey) {
        String key = PayrollMapper.trimToNull(rawKey);
        if (key == null) {
            throw PayrollMapper.invalid("Component key is required.");
        }
        if (!KEY_PATTERN.matcher(key).matches()) {
            throw PayrollMapper.invalid(
                    "Component key must start with a letter and use only letters, digits and underscores.");
        }
        return key.toUpperCase(Locale.ROOT);
    }

    private static String normalizeDefaultKind(String rawKind) {
        String kind = PayrollMapper.trimToNull(rawKind);
        if (kind == null) {
            return null;
        }
        String upper = kind.toUpperCase(Locale.ROOT);
        if (!ALLOWED_KINDS.contains(upper)) {
            throw PayrollMapper.invalid("Unknown default kind '" + rawKind +
                    "'. Use FIXED, PERCENT_OF_BASIC, PERCENT_OF_GROSS, PERCENT_OF_CTC, BALANCE_OF_CTC or FORMULA.");
        }
        return upper;
    }

    private SalaryComponent find(String tenantId, String componentId) {
        return repository.findByTenantIdAndIdAndDeletedAtIsNull(PayrollMapper.tenant(tenantId), componentId)
                .orElseThrow(() -> PayrollMapper.notFound("Salary component"));
    }
}
