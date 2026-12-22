package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.platformadmin.domain.DemoRequest;
import com.workzenhr.modules.platformadmin.domain.PlatformAuditLog;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Package-private entity-to-DTO mappers shared by the platformadmin services
 * (TS {@code tenant-dto.server.ts} + per-service {@code toDTO} helpers).
 *
 * <p>Enrichment fields that only billing/employees can supply stay
 * {@code null} here (DTO contract: "null when not loaded")  -  services must
 * not invent values for them. Auth timestamps are {@code LocalDateTime}
 * without a zone; they are projected as UTC instants (the app runs UTC
 * clocks  -  see the foundation auth wave), never re-interpreted as local
 * server time at read time beyond that fixed mapping.
 */
final class PlatformAdminDtos {

    private PlatformAdminDtos() {
    }

    static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }

    static TenantDto toTenantDto(Tenant tenant) {
        return toTenantDto(tenant, null, null, null, null, null);
    }

    /** Tenant DTO enriched with employee count and subscription/plan projection (null = not loaded). */
    static TenantDto toTenantDto(Tenant tenant, Long employeeCount,
                                 String planName, String planKey,
                                 String subscriptionStatus, Instant currentPeriodEnd) {
        return new TenantDto(
                tenant.getId(),
                tenant.getName(),
                tenant.getSlug(),
                tenant.getStatus(),
                tenant.getOwnerName(),
                tenant.getOwnerEmail(),
                tenant.getIndustry(),
                tenant.getCompanySize(),
                tenant.getLogoText(),
                tenant.getBrandColor(),
                tenant.getCustomDomain(),
                tenant.isDomainVerified(),
                tenant.getAbout(),
                tenant.getCreatedAt(),
                tenant.getSuspendedAt(),
                tenant.getDeletedAt(),
                employeeCount,
                planName,
                planKey,
                subscriptionStatus,
                currentPeriodEnd);
    }

    /** Tenant DTO enriched from a platform insights subscription projection. */
    static TenantDto toTenantDto(Tenant tenant, Long employeeCount,
                                 PlatformInsightsReader.SubscriptionInfo subscription) {
        return toTenantDto(tenant, employeeCount,
                subscription == null ? null : subscription.planName(),
                subscription == null ? null : subscription.planKey(),
                subscription == null ? null : subscription.status(),
                subscription == null ? null : subscription.currentPeriodEnd());
    }

    static AuditLogDto toAuditLogDto(PlatformAuditLog log) {
        // actorRole exists only on tenant-audit rows (settings module); platform rows have none.
        return new AuditLogDto(
                log.getId(),
                log.getActorEmail(),
                null,
                log.getAction(),
                log.getEntityType(),
                log.getEntityId(),
                log.getSummary(),
                log.getCreatedAt());
    }

    static DemoRequestDto toDemoRequestDto(DemoRequest request) {
        return new DemoRequestDto(
                request.getId(),
                request.getName(),
                request.getEmail(),
                request.getCompany(),
                request.getCompanySize(),
                request.getMessage(),
                request.getStatus(),
                request.isLegalHold(),
                request.getCreatedAt());
    }

    static DemoRequestSummaryDto toDemoRequestSummaryDto(DemoRequest request) {
        return new DemoRequestSummaryDto(
                request.getId(),
                request.getName(),
                request.getEmail(),
                request.getCompany(),
                request.getCompanySize(),
                request.getMessage(),
                request.getStatus(),
                request.getCreatedAt());
    }
}
