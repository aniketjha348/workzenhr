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
 * changed. All collaborators may be {@code null} (legacy constructor path);
 * the null semantics are the original inline code (empty summaries, zero
 * counts, {@code null} subscription). With a {@link PlatformInsightsReader}
 * the stats (attendance rows, storage bytes), recent payments and the tenant
 * audit trail come from its tenant-scoped SQL projection.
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
        return assemble(tenant, id, null);
    }

    TenantDetailDto assemble(Tenant tenant, String id, PlatformInsightsReader insights) {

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

        // Tenant audit trail + activity: TS reads tenant_audit_log; fall back to
        // the platform audit entity stream when no insights reader is wired.
        List<AuditLogDto> tenantAudit = null;
        Instant lastActivityAt = null;
        PlatformInsightsReader.ContentCounts counts = null;
        List<TenantPaymentSummaryDto> payments = List.of();
        if (insights != null) {
            try {
                tenantAudit = insights.recentTenantAudit(id, 8).stream()
                        .map(row -> new AuditLogDto(row.id(), row.actorEmail(), row.actorRole(),
                                row.action(), row.entityType(), row.entityId(), row.summary(), row.createdAt()))
                        .toList();
            } catch (RuntimeException ignored) {
                tenantAudit = null;
            }
            try {
                lastActivityAt = insights.lastTenantAuditActivity(id);
            } catch (RuntimeException ignored) {
                lastActivityAt = null;
            }
            try {
                counts = insights.contentCounts(id);
            } catch (RuntimeException ignored) {
                counts = null;
            }
            try {
                payments = insights.recentPayments(id, 10).stream()
                        .map(payment -> new TenantPaymentSummaryDto(
                                payment.id(), payment.tenantId(), payment.invoiceNumber(),
                                payment.amount(), payment.currency(), payment.status(),
                                payment.method(), payment.provider(), payment.providerRef(),
                                payment.periodMonth(), payment.periodYear(), payment.failureReason(),
                                payment.paidAt(), payment.createdAt(), payment.seats(), payment.planName()))
                        .toList();
            } catch (RuntimeException ignored) {
                payments = List.of();
            }
        }
        List<AuditLogDto> auditLogs = tenantAudit != null ? tenantAudit
                : platformAuditLogRepository
                        .findAllByEntityTypeAndEntityIdOrderByCreatedAtDesc("TENANT", id)
                        .stream().map(PlatformAdminDtos::toAuditLogDto).toList();
        if (lastActivityAt == null) {
            lastActivityAt = auditLogs.isEmpty() ? null : auditLogs.get(0).createdAt();
        }

        long employeeCount = counts != null ? counts.employees()
                : employeeDirectoryPort == null ? 0 : employeeDirectoryPort.countActiveEmployees(id);
        long attendanceRecords = counts != null ? counts.attendanceRecords() : 0;
        long storageBytes = counts != null ? counts.storageBytes() : 0;
        TenantStatsDto stats = new TenantStatsDto(
                employeeCount,
                users.size(),
                attendanceRecords,
                storageBytes,
                lastActivityAt);
        // Subscription projection via billing port (Wave AE); payments come
        // from the insights reader (billing tables) when wired.
        TenantSubscriptionSummaryDto subscription = null;
        if (entitlementPort != null) {
            subscription = entitlementPort.findByTenantId(id)
                    .map(e -> new TenantSubscriptionSummaryDto(
                            e.subscriptionId(), id, e.planId(), e.planName(), e.planKey(), e.status(),
                            e.billingCycle(), e.seats(), e.startedAt(), e.trialEndsAt(),
                            e.currentPeriodEnd(), e.cancelledAt()))
                    .orElse(null);
        }
        TenantDto tenantDto = PlatformAdminDtos.toTenantDto(tenant, employeeCount,
                subscription == null ? null : subscription.planName(),
                subscription == null ? null : subscription.planKey(),
                subscription == null ? null : subscription.status(),
                subscription == null ? null : subscription.currentPeriodEnd());
        return new TenantDetailDto(
                tenantDto,
                subscription,
                stats,
                payments,
                new TenantUsersDto(userRows),
                auditLogs);
    }
}
