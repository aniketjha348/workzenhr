package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.PayrollContractor;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tenant-scoped contractor master access (Wave R4; V22). */
public interface PayrollContractorRepository extends JpaRepository<PayrollContractor, String> {

    List<PayrollContractor> findByTenantIdOrderByContractorCodeAsc(String tenantId);

    List<PayrollContractor> findByTenantIdAndStatusOrderByContractorCodeAsc(String tenantId, String status);

    Optional<PayrollContractor> findByTenantIdAndId(String tenantId, String id);

    boolean existsByTenantIdAndContractorCode(String tenantId, String contractorCode);

    /**
     * From-employee duplicate guard (V32/U3): true when a contractor
     * linked to this source employee exists in any status other than
     * the given one (the service passes ENDED — an ended predecessor
     * does not block a fresh engagement). Backstopped by the V32
     * partial unique index over live source links.
     */
    boolean existsByTenantIdAndSourceEmployeeIdAndStatusNot(
            String tenantId, String sourceEmployeeId, String status);

    /** All contractor codes in tenant (for CON-&lt;n&gt; auto-sequence generation). */
    @Query("select c.contractorCode from PayrollContractor c where c.tenantId = :tenantId")
    List<String> findAllContractorCodesByTenantId(@Param("tenantId") String tenantId);

    /**
     * Portal-token lookup by SHA-256 hash (V25): deliberately NOT
     * tenant-scoped — the public portal has no session/tenant, so the token
     * digest itself identifies the contractor (same unscoped-lookup pattern
     * as {@code PreboardingServiceImpl.findByIdUnscoped}); the tenant is then
     * taken from the row for every payslip read. Empty for unknown/burned
     * tokens; callers answer a generic 403.
     */
    Optional<PayrollContractor> findByPortalTokenHash(String portalTokenHash);

    /**
     * Tenant-scoped contractor lookup by code (V22 unique
     * {@code (tenant_id, contractor_code)}): the password-login
     * identifier pair (Wave W3/V35). The tenant argument always comes
     * from the server-resolved host tenant
     * ({@code TenantContextHolder} in the public controller) — never
     * from the request body — which is what makes a code that collides
     * across tenants resolve to exactly one contractor. Empty for
     * unknown codes; callers answer the generic 403.
     */
    Optional<PayrollContractor> findByTenantIdAndContractorCode(String tenantId, String contractorCode);
}
