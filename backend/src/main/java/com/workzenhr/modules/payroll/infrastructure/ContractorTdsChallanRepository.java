package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.ContractorTdsChallan;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant-scoped contractor 26Q challan register access (V30). Soft-deleted
 * rows ({@code deleted_at} set) are excluded from every query here — the
 * salary {@code TdsChallanRepository} precedent; the partial unique index
 * {@code (tenant_id, fy_label, quarter, challan_serial) WHERE deleted_at IS
 * NULL} is the database backstop behind the service-level 409.
 */
public interface ContractorTdsChallanRepository extends JpaRepository<ContractorTdsChallan, String> {

    /** Whole-register list (no FY filter), newest FY/quarter first. */
    List<ContractorTdsChallan> findByTenantIdAndDeletedAtIsNullOrderByFyLabelDescQuarterDescChallanDateAsc(
            String tenantId);

    /** One FY's register rows, quarter order (empty when quarter is null-checked by caller via overload below). */
    List<ContractorTdsChallan> findByTenantIdAndFyLabelAndDeletedAtIsNullOrderByQuarterAscChallanDateAsc(
            String tenantId, String fyLabel);

    List<ContractorTdsChallan> findByTenantIdAndFyLabelAndQuarterAndDeletedAtIsNull(
            String tenantId, String fyLabel, Integer quarter);

    Optional<ContractorTdsChallan> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);

    /** Serial-uniqueness probe behind the create 409 (mirrors the partial unique index). */
    Optional<ContractorTdsChallan> findByTenantIdAndFyLabelAndQuarterAndChallanSerialAndDeletedAtIsNull(
            String tenantId, String fyLabel, Integer quarter, String challanSerial);
}
