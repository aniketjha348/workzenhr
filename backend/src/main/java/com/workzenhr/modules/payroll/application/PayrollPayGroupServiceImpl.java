package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.PayrollPayGroup;
import com.workzenhr.modules.payroll.infrastructure.PayrollPayGroupRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pay-group CRUD (Wave R1). Names are unique per tenant among live groups
 * (409, case-insensitive; V19 partial unique backstops it). Deletes are
 * soft: existing runs keep their {@code pay_group_id} (the row remains for
 * the composite FK) but the group can no longer be picked for new runs.
 * Criterion validation is shared with run resolution in
 * {@link PayGroupMembershipResolver}: all four V19 types (including
 * EMPLOYEE_TYPE, resolvable since Wave S4 via the payroll-profile
 * port's employmentType) are creatable; unknown types are refused
 * loudly (400) -- validated BEFORE any write, so a refused
 * create/patch persists nothing.
 */
@Service
@Transactional(readOnly = true)
public class PayrollPayGroupServiceImpl implements PayrollPayGroupService {

    private final PayrollPayGroupRepository repository;

    public PayrollPayGroupServiceImpl(PayrollPayGroupRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<PayrollPayGroupResponse> listPayGroups(String tenantId) {
        String tenant = PayrollMapper.tenant(tenantId);
        return repository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenant).stream()
                .map(PayrollMapper::payGroup).toList();
    }

    @Override
    public PayrollPayGroupResponse getPayGroup(String tenantId, String payGroupId) {
        return PayrollMapper.payGroup(find(tenantId, payGroupId));
    }

    @Override
    @Transactional
    public PayrollPayGroupResponse createPayGroup(String tenantId, String actorEmail,
                                                  PayrollPayGroupCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String name = PayrollMapper.trimToNull(request == null ? null : request.name());
        if (name == null) {
            throw PayrollMapper.invalid("Pay group name is required.");
        }
        String type = PayGroupMembershipResolver.normalizeType(request.criteriaType());
        if (type == null || !PayGroupMembershipResolver.isKnownType(type)) {
            throw PayrollMapper.invalid("Pay group criteriaType must be one of "
                    + "LOCATION, DEPARTMENT, EMPLOYEE_TYPE, REPORTING_TAG.");
        }
        PayGroupMembershipResolver.requireCreatableType(type);
        String value = PayrollMapper.trimToNull(request.criteriaValue());
        if (value == null) {
            throw PayrollMapper.invalid("Pay group criteriaValue is required.");
        }
        requireNameFree(tenant, name, null);
        PayrollPayGroup group = new PayrollPayGroup();
        group.setTenantId(tenant);
        group.setName(name);
        group.setCriteriaType(type);
        group.setCriteriaValue(value);
        group.setIsActive(request.isActive() == null || request.isActive());
        LocalDateTime now = LocalDateTime.now();
        group.setCreatedAt(now);
        group.setUpdatedAt(now);
        return PayrollMapper.payGroup(repository.save(group));
    }

    @Override
    @Transactional
    public PayrollPayGroupResponse updatePayGroup(String tenantId, String actorEmail, String payGroupId,
                                                  PayrollPayGroupPatchRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        PayrollPayGroup group = find(tenant, payGroupId);
        // Validate the RESULTING row before mutating anything.
        String newName = request != null && request.name() != null
                ? PayrollMapper.trimToNull(request.name()) : group.getName();
        if (newName == null) {
            throw PayrollMapper.invalid("Pay group name cannot be blank.");
        }
        String newType = request != null && request.criteriaType() != null
                ? PayGroupMembershipResolver.normalizeType(request.criteriaType()) : group.getCriteriaType();
        if (newType == null || !PayGroupMembershipResolver.isKnownType(newType)) {
            throw PayrollMapper.invalid("Pay group criteriaType must be one of "
                    + "LOCATION, DEPARTMENT, EMPLOYEE_TYPE, REPORTING_TAG.");
        }
        PayGroupMembershipResolver.requireCreatableType(newType);
        String newValue = request != null && request.criteriaValue() != null
                ? PayrollMapper.trimToNull(request.criteriaValue()) : group.getCriteriaValue();
        if (newValue == null) {
            throw PayrollMapper.invalid("Pay group criteriaValue cannot be blank.");
        }
        requireNameFree(tenant, newName, group.getId());
        group.setName(newName);
        group.setCriteriaType(newType);
        group.setCriteriaValue(newValue);
        if (request != null && request.isActive() != null) {
            group.setIsActive(request.isActive());
        }
        group.setUpdatedAt(LocalDateTime.now());
        return PayrollMapper.payGroup(repository.save(group));
    }

    @Override
    @Transactional
    public PayrollPayGroupResponse deletePayGroup(String tenantId, String actorEmail, String payGroupId) {
        PayrollPayGroup group = find(tenantId, payGroupId);
        group.setDeletedAt(LocalDateTime.now());
        group.setUpdatedAt(LocalDateTime.now());
        return PayrollMapper.payGroup(repository.save(group));
    }

    private void requireNameFree(String tenant, String name, String excludeId) {
        boolean duplicate = repository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenant).stream()
                .anyMatch(existing -> !existing.getId().equals(excludeId)
                        && name.equalsIgnoreCase(existing.getName()));
        if (duplicate) {
            throw PayrollMapper.conflict("A pay group with this name already exists.");
        }
    }

    private PayrollPayGroup find(String tenantId, String payGroupId) {
        return repository.findByTenantIdAndIdAndDeletedAtIsNull(PayrollMapper.tenant(tenantId), payGroupId)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll pay group"));
    }
}
