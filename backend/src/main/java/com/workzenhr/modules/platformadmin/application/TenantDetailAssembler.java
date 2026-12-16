package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Detail projection formerly inline in {@code TenantServiceImpl#getTenantDetail}:
 * Tenant -&gt; {@link TenantDetailDto} assembly via the tenant-user/role/audit
 * repositories and the employee-directory / entitlement ports.
 *
 * <p>Plain package-private helper (deliberately not a Spring proxy bean and
 * carrying no {@code @Transactional}): it is invoked from the facade's
 * read-only transactional method, so no transaction boundary is introduced or
 * changed. Both ports may be {@code null} (legacy constructor path); the
 * null-port semantics are identical to the original inline code (empty
 * summaries, zero employee count, {@code null} subscription). Payments stay
 * honestly empty - no billing payments port exists.
 */
final class TenantDetailAssembler {

    private final TenantUserRepository tenantUserRepository;
    private final TenantRoleRepository tenantRoleRepository;
    private final PlatformAuditLogRepository platformAuditLogRepository;
    private final TenantEntitlementPort entitlementPort;
    private final EmployeeDirectoryPort employeeDirectoryPort;

    TenantDetailAssembler(TenantUserRepository tenantUserRepository,
                          TenantRoleRepository tenantRoleRepository,
                          PlatformAuditLogRepository platformAuditLogRepository,
                          TenantEntitlementPort entitlementPort,
                          EmployeeDirectoryPort employeeDirectoryPort) {
        this.tenantUserRepository = tenantUserRepository;
        this.tenantRoleRepository = tenantRoleRepository;
        this.platformAuditLogRepository = platformAuditLogRepository;
        this.entitlementPort = entitlementPort;
        this.employeeDirectoryPort = employeeDirectoryPort;
    }

    TenantDetailDto assemble(Tenant tenant, String id) {

        List<TenantUser> users = tenantUserRepository
                .findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(id);
        if (users == null) {
            users = List.of();
        }
        Map<String, EmployeeDirectoryPort.EmployeeSummary> summaries = employeeDirectoryPort == null
                ? Map.of()
                : employeeDirectoryPort.summariesById(id,
                        users.stream().map(TenantUser::getEmployeeId).filter(Objects::nonNull).toList());
        List<TenantUserDto> userRows = users.stream().map(user -> new TenantUserDto(
                user.getId(),
                user.getEmail(),
                user.getRole(),
                user.getCustomRoleId(),
                user.getCustomRoleId() == null ? null
                        : tenantRoleRepository.findByIdAndTenantIdAndDeletedAtIsNull(user.getCustomRoleId(), id)
                                .map(role -> role.getName()).orElse(null),
                user.getStatus(),
                PlatformAdminDtos.toInstant(user.getLastLoginAt()),
                user.getEmployeeId(),
                user.getEmployeeId() == null ? null
                        : summaries.get(user.getEmployeeId()) == null ? null
                        : summaries.get(user.getEmployeeId()).displayName(),
                PlatformAdminDtos.toInstant(user.getCreatedAt()))).toList();

        List<AuditLogDto> auditLogs = platformAuditLogRepository
                .findAllByEntityTypeAndEntityIdOrderByCreatedAtDesc("TENANT", id)
                .stream().map(PlatformAdminDtos::toAuditLogDto).toList();
        Instant lastActivityAt = auditLogs.isEmpty() ? null : auditLogs.get(0).createdAt();

        long employeeCount = employeeDirectoryPort == null ? 0
                : employeeDirectoryPort.countActiveEmployees(id);
        TenantStatsDto stats = new TenantStatsDto(
                employeeCount,
                users.size(),
                0, // attendanceRecords: attendance module deferred.
                0, // storageBytes: documents module deferred.
                lastActivityAt);
        // Subscription projection via billing port (Wave AE); payments stay empty
        // (no billing payments port exists - honest, never fabricated).
        TenantSubscriptionSummaryDto subscription = null;
        if (entitlementPort != null) {
            subscription = entitlementPort.findByTenantId(id)
                    .map(e -> new TenantSubscriptionSummaryDto(
                            e.subscriptionId(), id, e.planId(), e.planName(), e.planKey(), e.status(),
                            e.billingCycle(), e.seats(), e.startedAt(), e.trialEndsAt(),
                            e.currentPeriodEnd(), e.cancelledAt()))
                    .orElse(null);
        }
        return new TenantDetailDto(
                PlatformAdminDtos.toTenantDto(tenant),
                subscription,
                stats,
                List.of(),
                new TenantUsersDto(userRows),
                auditLogs);
    }
}
