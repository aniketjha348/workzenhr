package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.PayrollPayGroup;
import com.workzenhr.modules.payroll.infrastructure.PayrollPayGroupRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Wave R1 pay-group CRUD: tenant-unique live names, criterion validation
 * (EMPLOYEE_TYPE creatable since Wave S4; unknown types refused loudly),
 * soft delete. Repository is a mock backed by an in-memory store.
 */
class PayrollPayGroupServiceImplTest {

    private static final String TENANT = "tenant-a";

    private final PayrollPayGroupRepository repository = mock(PayrollPayGroupRepository.class);
    private final List<PayrollPayGroup> store = new ArrayList<>();
    private final PayrollPayGroupServiceImpl service = new PayrollPayGroupServiceImpl(repository);

    @BeforeEach
    void stubStore() {
        when(repository.save(any(PayrollPayGroup.class))).thenAnswer(inv -> {
            PayrollPayGroup group = inv.getArgument(0);
            if (group.getId() == null) {
                group.setId("group-" + (store.size() + 1));
            }
            if (!store.contains(group)) {
                store.add(group);
            }
            return group;
        });
        when(repository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(anyString()))
                .thenAnswer(inv -> {
                    String tenant = inv.getArgument(0);
                    return store.stream()
                            .filter(g -> tenant.equals(g.getTenantId()) && g.getDeletedAt() == null)
                            .sorted(Comparator.comparing(PayrollPayGroup::getName))
                            .toList();
                });
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(anyString(), anyString()))
                .thenAnswer(inv -> {
                    String tenant = inv.getArgument(0);
                    String id = inv.getArgument(1);
                    return store.stream()
                            .filter(g -> tenant.equals(g.getTenantId()) && id.equals(g.getId())
                                    && g.getDeletedAt() == null)
                            .findFirst();
                });
    }

    @Test
    void createDefaultsActiveAndNormalisesType() {
        PayrollPayGroupResponse created = service.createPayGroup(TENANT, "hr@acme.test",
                new PayrollPayGroupCreateRequest("North payroll", " department ", "dept-a", null));

        assertThat(created.name()).isEqualTo("North payroll");
        assertThat(created.criteriaType()).isEqualTo("DEPARTMENT");
        assertThat(created.isActive()).isTrue();
        assertThat(service.listPayGroups(TENANT)).extracting(PayrollPayGroupResponse::name)
                .containsExactly("North payroll");
    }

    @Test
    void duplicateLiveNameConflictsCaseInsensitively() {
        service.createPayGroup(TENANT, "hr@acme.test",
                new PayrollPayGroupCreateRequest("North", "DEPARTMENT", "dept-a", true));

        assertThatThrownBy(() -> service.createPayGroup(TENANT, "hr@acme.test",
                new PayrollPayGroupCreateRequest("north", "LOCATION", "Pune", true)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(409);
                    assertThat(error.getMessage()).contains("already exists");
                });
        assertThat(store).hasSize(1);
    }

    @Test
    void createAcceptsEmployeeTypeCriterion() {
        PayrollPayGroupResponse created = service.createPayGroup(TENANT, "hr@acme.test",
                new PayrollPayGroupCreateRequest("Contractors", " employee_type ", "CONTRACT", true));

        assertThat(created.criteriaType()).isEqualTo("EMPLOYEE_TYPE");
        assertThat(created.criteriaValue()).isEqualTo("CONTRACT");
        assertThat(store).hasSize(1);
        assertThat(store.get(0).getCriteriaType()).isEqualTo("EMPLOYEE_TYPE");
    }

    @Test
    void unknownCriteriaRefusedBeforeAnySave() {
        assertThatThrownBy(() -> service.createPayGroup(TENANT, "hr@acme.test",
                new PayrollPayGroupCreateRequest("X", "REGION", "eu", true)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("LOCATION, DEPARTMENT, EMPLOYEE_TYPE, REPORTING_TAG");
                });
        assertThat(store).isEmpty();
        verify(repository, never()).save(any(PayrollPayGroup.class));
    }

    @Test
    void patchToEmployeeTypeAppliesAndUnknownPatchRefusedWithoutMutatingStoredRow() {
        PayrollPayGroupResponse created = service.createPayGroup(TENANT, "hr@acme.test",
                new PayrollPayGroupCreateRequest("North", "DEPARTMENT", "dept-a", true));

        assertThatThrownBy(() -> service.updatePayGroup(TENANT, "hr@acme.test", created.id(),
                new PayrollPayGroupPatchRequest(null, "REGION", "eu", null)))
                .isInstanceOfSatisfying(BusinessException.class, error ->
                        assertThat(error.status()).isEqualTo(400));
        assertThat(store.get(0).getCriteriaType()).isEqualTo("DEPARTMENT");
        assertThat(store.get(0).getCriteriaValue()).isEqualTo("dept-a");

        PayrollPayGroupResponse patched = service.updatePayGroup(TENANT, "hr@acme.test", created.id(),
                new PayrollPayGroupPatchRequest(null, "EMPLOYEE_TYPE", "CONTRACT", null));
        assertThat(patched.criteriaType()).isEqualTo("EMPLOYEE_TYPE");
        assertThat(patched.criteriaValue()).isEqualTo("CONTRACT");
        assertThat(store.get(0).getCriteriaType()).isEqualTo("EMPLOYEE_TYPE");
        assertThat(store.get(0).getCriteriaValue()).isEqualTo("CONTRACT");
    }

    @Test
    void patchRenameAndDeactivateThenSoftDeleteHidesGroup() {
        PayrollPayGroupResponse created = service.createPayGroup(TENANT, "hr@acme.test",
                new PayrollPayGroupCreateRequest("North", "LOCATION", "Pune", true));

        PayrollPayGroupResponse patched = service.updatePayGroup(TENANT, "hr@acme.test", created.id(),
                new PayrollPayGroupPatchRequest("North renamed", null, null, false));
        assertThat(patched.name()).isEqualTo("North renamed");
        assertThat(patched.isActive()).isFalse();
        assertThat(patched.criteriaType()).isEqualTo("LOCATION");

        service.deletePayGroup(TENANT, "hr@acme.test", created.id());
        assertThat(service.listPayGroups(TENANT)).isEmpty();
        assertThatThrownBy(() -> service.getPayGroup(TENANT, created.id()))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(404);
                });
        // The soft-deleted name is free again for a live group.
        PayrollPayGroupResponse recreated = service.createPayGroup(TENANT, "hr@acme.test",
                new PayrollPayGroupCreateRequest("North renamed", "LOCATION", "Goa", true));
        assertThat(recreated.id()).isNotEqualTo(created.id());
    }
}
