package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.AttendanceDefaultsPort;
import com.workzenhr.platform.tenant.LeaveDefaultsPort;
import com.workzenhr.platform.tenant.OrgDefaultsPort;
import com.workzenhr.platform.tenant.OwnerEmployeePort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import com.workzenhr.platform.tenant.TenantProvisioningPort;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Platformadmin-owned adapter for {@link TenantProvisioningPort}: the same
 * tenant + trial-subscription + owner-login provisioning the operator console
 * performs ({@code TenantServiceImpl#createTenant}), exposed to the public
 * self-serve signup without letting auth import platformadmin or billing.
 *
 * <p>Differences from the operator path, by design:
 * <ul>
 *   <li>the owner password is supplied as a hash by auth (no temp password,
 *       no forced change) — the human picked it seconds ago;</li>
 *   <li>no platform-audit actor: the actor is the owner themselves, so the
 *       append-only <em>tenant</em> audit row is written instead;</li>
 *   <li>a slug clash is a plain 409 (the public caller cannot treat it as an
 *       idempotent replay).</li>
 * </ul>
 */
@Component
public class SelfServeProvisioningAdapter implements TenantProvisioningPort {

    private final TenantRepository tenantRepository;
    private final TenantUserRepository tenantUserRepository;
    private final TenantEntitlementPort tenantEntitlementPort;
    private final TenantAuditPort tenantAuditPort;
    private final OwnerEmployeePort ownerEmployeePort;
    private final LeaveDefaultsPort leaveDefaultsPort;
    private final OrgDefaultsPort orgDefaultsPort;
    private final AttendanceDefaultsPort attendanceDefaultsPort;

    public SelfServeProvisioningAdapter(TenantRepository tenantRepository,
                                        TenantUserRepository tenantUserRepository,
                                        TenantEntitlementPort tenantEntitlementPort,
                                        TenantAuditPort tenantAuditPort) {
        this(tenantRepository, tenantUserRepository, tenantEntitlementPort, tenantAuditPort,
                null, null, null, null);
    }

    public SelfServeProvisioningAdapter(TenantRepository tenantRepository,
                                        TenantUserRepository tenantUserRepository,
                                        TenantEntitlementPort tenantEntitlementPort,
                                        TenantAuditPort tenantAuditPort,
                                        OwnerEmployeePort ownerEmployeePort,
                                        LeaveDefaultsPort leaveDefaultsPort) {
        this(tenantRepository, tenantUserRepository, tenantEntitlementPort, tenantAuditPort,
                ownerEmployeePort, leaveDefaultsPort, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SelfServeProvisioningAdapter(TenantRepository tenantRepository,
                                        TenantUserRepository tenantUserRepository,
                                        TenantEntitlementPort tenantEntitlementPort,
                                        TenantAuditPort tenantAuditPort,
                                        OwnerEmployeePort ownerEmployeePort,
                                        LeaveDefaultsPort leaveDefaultsPort,
                                        OrgDefaultsPort orgDefaultsPort,
                                        AttendanceDefaultsPort attendanceDefaultsPort) {
        this.tenantRepository = tenantRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.tenantEntitlementPort = tenantEntitlementPort;
        this.tenantAuditPort = tenantAuditPort;
        this.ownerEmployeePort = ownerEmployeePort;
        this.leaveDefaultsPort = leaveDefaultsPort;
        this.orgDefaultsPort = orgDefaultsPort;
        this.attendanceDefaultsPort = attendanceDefaultsPort;
    }

    @Override
    @Transactional
    public ProvisionedOwner provisionWorkspace(ProvisionRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Signup details are required.");
        }
        String tenantName = trimToNull(request.tenantName());
        String ownerName = trimToNull(request.ownerName());
        String email = normalizeEmail(request.ownerEmail());
        String slug = request.slug() == null ? "" : request.slug().trim().toLowerCase(Locale.ROOT);
        String planKey = request.planKey() == null ? "" : request.planKey().trim();
        if (tenantName == null || ownerName == null || email == null || slug.isEmpty()
                || planKey.isEmpty()
                || request.ownerPasswordHash() == null || request.ownerPasswordHash().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Organization, owner and plan details are required.");
        }
        // Self-serve signup is free-plan-only, enforced here on the server
        // (the form is not the authority). Paid plans are bought later from
        // the tenant Billing surface after a verified gateway payment.
        if (!tenantEntitlementPort.isFreePlan(planKey)) {
            throw new BusinessException("FREE_PLAN_REQUIRED", 422,
                    "Self-serve signup creates a free workspace. Buy a paid plan from Billing after signing in.");
        }
        if (tenantRepository.existsBySlugIgnoreCase(slug)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "That workspace address is already taken.");
        }

        Instant now = Instant.now();
        Tenant tenant = new Tenant();
        tenant.setName(tenantName);
        tenant.setSlug(slug);
        tenant.setStatus("ACTIVE");
        tenant.setOwnerName(ownerName);
        tenant.setOwnerEmail(email);
        tenant.setIndustry(trimToNull(request.industry()));
        tenant.setCompanySize(trimToNull(request.companySize()));
        tenant.setCreatedAt(now);
        tenant.setUpdatedAt(now);
        Tenant saved = tenantRepository.save(tenant);

        // Billing trial in the same transaction: an unknown/inactive plan key
        // throws here and rolls the tenant row back.
        tenantEntitlementPort.provisionTrial(saved.getId(), planKey, now);

        TenantUser owner = new TenantUser();
        owner.setTenantId(saved.getId());
        owner.setEmail(email);
        owner.setPasswordHash(request.ownerPasswordHash());
        owner.setRole("OWNER");
        owner.setStatus("ACTIVE");
        owner.setMustChangePassword(false);
        owner.setEmailVerified(false);
        owner.setFailedLoginCount(0);
        owner.setTotpEnabled(false);
        owner.setCreatedAt(LocalDateTime.now());
        owner.setUpdatedAt(LocalDateTime.now());

        // Owner employee profile (employees module adapter): the login is
        // linked so the owner opens a working ESS instead of an empty shell.
        String employeeId = null;
        OrgDefaultsPort.OrgDefaults org = orgDefaultsPort == null
                ? new OrgDefaultsPort.OrgDefaults(null, null, null)
                : orgDefaultsPort.seedDefaults(saved.getId());
        if (ownerEmployeePort != null) {
            OwnerEmployeePort.OwnerEmployeeFacts facts = ownerEmployeePort.provisionOwner(
                    saved.getId(), email, ownerName, LocalDate.now().toString(),
                    org.departmentId(), org.designationId(), org.locationId());
            if (facts != null && facts.employeeId() != null) {
                employeeId = facts.employeeId();
                owner.setEmployeeId(employeeId);
            }
        }
        TenantUser savedOwner = tenantUserRepository.save(owner);

        // Editable default leave policy (leave adapter) and attendance
        // baseline: default shift + current-year national holidays.
        if (leaveDefaultsPort != null) {
            leaveDefaultsPort.seedDefaults(saved.getId());
        }
        if (attendanceDefaultsPort != null) {
            attendanceDefaultsPort.seedDefaults(saved.getId());
        }

        tenantAuditPort.write(saved.getId(), email, "OWNER", "tenant.created", "TENANT",
                saved.getId(),
                "Workspace \"" + saved.getName() + "\" (" + saved.getSlug()
                        + ") provisioned via self-serve signup on plan " + planKey + ".",
                null);

        return new ProvisionedOwner(saved.getId(), savedOwner.getId(), saved.getSlug(),
                saved.getName(), email, "OWNER", "ACTIVE", employeeId);
    }

    private static String normalizeEmail(String value) {
        String trimmed = trimToNull(value);
        return trimmed == null ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
