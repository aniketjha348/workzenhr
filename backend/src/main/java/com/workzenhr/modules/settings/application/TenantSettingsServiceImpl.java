package com.workzenhr.modules.settings.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.settings.domain.TenantAuditLog;
import com.workzenhr.modules.settings.domain.TenantStatutoryProfile;
import com.workzenhr.modules.settings.infrastructure.TenantAuditLogRepository;
import com.workzenhr.modules.settings.infrastructure.TenantStatutoryProfileRepository;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import com.workzenhr.platform.tenant.TenantOrganizationData;
import com.workzenhr.platform.tenant.TenantOrganizationPort;
import com.workzenhr.platform.tenant.TenantRegistryPort;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link TenantSettingsService} — port of TS
 * {@code tenant-settings.service.server} ({@code getTenantSettings} /
 * {@code updateTenantSettings}).
 *
 * <p><b>Organization section (Wave W):</b> the organization slice is read
 * and written through the foundation {@link TenantOrganizationPort} when
 * wired (the platformadmin adapter owns the tenant row; settings never
 * imports that entity). GET maps the persisted profile field-for-field;
 * when the port is absent or has no row, the registry
 * {@link TenantContext} fallback applies exactly as before (only
 * {@code id/slug/timezone/status} are known there, the rest stay
 * {@code null}).
 *
 * <p><b>Features/maintenance slices (Wave X):</b> read through the
 * foundation {@link PlatformSettingsPort} (platformadmin adapter) when
 * wired — the real sanitized platform flags, never the old empty-map/null
 * stubs. When the port is absent/failing, GET falls back to the legacy
 * shape (empty features, {@code null} maintenance) so legacy/test callers
 * keep working. The maintenance PATCH gate lives in the controller (TS:
 * PATCH blocked while maintenance is enabled, except {@code *} holders/
 * platform admins — here: wildcard holders bypass, matching the TS
 * {@code hasPerm("*")} semantics inside the tenant boundary).
 *
 * <p><b>Registry resolution:</b> the tenant id always comes from the actor
 * context. When a server-resolved {@link TenantContext} is bound in
 * {@link TenantContextHolder} (the normal request flow — the tenant filter
 * binds the registry-resolved context), it is cross-checked against the
 * actor tenant id: a mismatch is {@link ErrorCodes#FORBIDDEN} (defense in
 * depth — a forged/clashing actor tenant never reads or writes another
 * tenant's statutory profile), and a match is used as the registry context
 * directly. When no holder context is bound (e.g. service-level callers or
 * tests), the port is consulted via {@code findBySlug} as a best effort —
 * the port intentionally has no {@code findById}, so a miss (or a slug that
 * resolves to a different tenant id, which is also {@code FORBIDDEN}) ends
 * in {@link ErrorCodes#NOT_FOUND} / {@code FORBIDDEN} as documented.
 *
 * <p><b>Patch semantics:</b> the statutory section is persisted by upsert
 * (fields present — non-null in the record — are applied trimmed,
 * PAN/TAN upper-cased per the TS schema; absent fields are left
 * unchanged) and the organization section is persisted through
 * {@link TenantOrganizationPort} after validation (name 2..80, logoText
 * 1..3, brandColor {@code #RRGGBB}, weeklyOffDays 0..6 deduped/sorted,
 * IANA timezone, {@code MM-DD} tax lock day, leaveYearType enum,
 * startMonth 1..12 — violations are {@code VALIDATION_FAILED} 400 before
 * any write). A plain record cannot distinguish absent from explicit
 * JSON {@code null}, so an explicit {@code null} cannot clear a column
 * yet — documented limitation, same convention as the other modules.
 * When no organization port is wired (legacy constructors), organization
 * patch fields are not persisted and never echoed back as applied. The
 * {@code settings:manage} PATCH gate and the maintenance gate stay with
 * the API/foundation layer per the service contract (the GET statutory
 * read gate, which TS placed inside the service, is enforced here). A
 * {@code settings.updated} tenant-audit row is written through the
 * settings-owned audit repository when one is wired (the two-arg
 * constructor leaves audit writing off); its summary names only the
 * sections actually persisted.
 */
@Service
@Transactional(readOnly = true)
public class TenantSettingsServiceImpl implements TenantSettingsService {

    private static final String PERMISSION_SETTINGS_MANAGE = "settings:manage";
    private static final String ACTION_SETTINGS_UPDATED = "settings.updated";

    private final TenantRegistryPort tenantRegistry;
    private final TenantStatutoryProfileRepository statutoryProfileRepository;
    private final TenantAuditLogRepository tenantAuditLogRepository; // may be null via 2-arg ctor
    private final TenantOrganizationPort tenantOrganizationPort; // may be null via legacy ctors
    private final PlatformSettingsPort platformSettingsPort; // may be null via legacy ctors
    private final Clock clock;

    @Autowired
    public TenantSettingsServiceImpl(
            TenantRegistryPort tenantRegistry,
            TenantStatutoryProfileRepository statutoryProfileRepository,
            TenantAuditLogRepository tenantAuditLogRepository,
            TenantOrganizationPort tenantOrganizationPort,
            PlatformSettingsPort platformSettingsPort) {
        this(tenantRegistry, statutoryProfileRepository, tenantAuditLogRepository,
                tenantOrganizationPort, platformSettingsPort, Clock.systemUTC());
    }

    /** Organization-port variant without platform settings (legacy tests). */
    public TenantSettingsServiceImpl(
            TenantRegistryPort tenantRegistry,
            TenantStatutoryProfileRepository statutoryProfileRepository,
            TenantAuditLogRepository tenantAuditLogRepository,
            TenantOrganizationPort tenantOrganizationPort) {
        this(tenantRegistry, statutoryProfileRepository, tenantAuditLogRepository,
                tenantOrganizationPort, null, Clock.systemUTC());
    }

    /** Audit-less variant (audit writing deferred when no audit repository is wired). */
    public TenantSettingsServiceImpl(
            TenantRegistryPort tenantRegistry,
            TenantStatutoryProfileRepository statutoryProfileRepository) {
        this(tenantRegistry, statutoryProfileRepository, null, null, null, Clock.systemUTC());
    }

    TenantSettingsServiceImpl(
            TenantRegistryPort tenantRegistry,
            TenantStatutoryProfileRepository statutoryProfileRepository,
            TenantAuditLogRepository tenantAuditLogRepository,
            Clock clock) {
        this(tenantRegistry, statutoryProfileRepository, tenantAuditLogRepository, null, null, clock);
    }

    TenantSettingsServiceImpl(
            TenantRegistryPort tenantRegistry,
            TenantStatutoryProfileRepository statutoryProfileRepository,
            TenantAuditLogRepository tenantAuditLogRepository,
            TenantOrganizationPort tenantOrganizationPort,
            Clock clock) {
        this(tenantRegistry, statutoryProfileRepository, tenantAuditLogRepository,
                tenantOrganizationPort, null, clock);
    }

    TenantSettingsServiceImpl(
            TenantRegistryPort tenantRegistry,
            TenantStatutoryProfileRepository statutoryProfileRepository,
            TenantAuditLogRepository tenantAuditLogRepository,
            TenantOrganizationPort tenantOrganizationPort,
            PlatformSettingsPort platformSettingsPort,
            Clock clock) {
        this.tenantRegistry = Objects.requireNonNull(tenantRegistry, "tenantRegistry must not be null");
        this.statutoryProfileRepository =
                Objects.requireNonNull(statutoryProfileRepository, "statutoryProfileRepository must not be null");
        this.tenantAuditLogRepository = tenantAuditLogRepository;
        this.tenantOrganizationPort = tenantOrganizationPort;
        this.platformSettingsPort = platformSettingsPort;
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public TenantSettingsDto getTenantSettings(TenantSettingsActorContext context) {
        String tenantId = requireTenantId(context);
        TenantContext tenantContext = resolveTenantContext(tenantId);
        TenantOrganizationDto organization = organizationDto(tenantId, tenantContext);
        // TS statutoryFor-gate: statutory rides along only for settings:manage holders.
        StatutoryProfileDto statutory = hasPermission(context, PERMISSION_SETTINGS_MANAGE)
                ? TenantSettingsMapper.toStatutoryDto(statutoryProfileRepository.findByTenantId(tenantId).orElse(null))
                : null;
        PlatformSettingsData platform = platformSettings();
        Map<String, Boolean> features = platform != null && platform.features() != null
                ? platform.features()
                : Map.of();
        MaintenanceDto maintenance = platform != null && platform.maintenanceEnabled() != null
                ? new MaintenanceDto(platform.maintenanceEnabled(), platform.maintenanceMessage())
                : null;
        return new TenantSettingsDto(organization, features, maintenance, statutory);
    }

    /**
     * Current platform maintenance slice via the foundation port, or
     * {@code null} when no port is wired / it fails / it has no data.
     * Used by the controller's maintenance PATCH gate — never a stub when
     * the port is wired.
     */
    public MaintenanceDto currentMaintenance() {
        PlatformSettingsData platform = platformSettings();
        if (platform == null || platform.maintenanceEnabled() == null) {
            return null;
        }
        return new MaintenanceDto(platform.maintenanceEnabled(), platform.maintenanceMessage());
    }

    private PlatformSettingsData platformSettings() {
        if (platformSettingsPort == null) {
            return null;
        }
        try {
            Optional<PlatformSettingsData> found = platformSettingsPort.currentSettings();
            return found == null ? null : found.orElse(null);
        } catch (RuntimeException ex) {
            // Best-effort read: fall back to the legacy shape instead of failing.
            return null;
        }
    }

    @Override
    @Transactional
    public TenantSettingsUpdateDto updateTenantSettings(
            TenantSettingsActorContext context, SettingsPatchRequest request) {
        String tenantId = requireTenantId(context);
        TenantContext tenantContext = resolveTenantContext(tenantId);

        // Validate the organization patch before ANY write (no partial writes).
        TenantOrganizationData organizationPatch = request == null ? null
                : TenantOrganizationValidator.validateAndBuildOrganizationPatch(tenantId, request);
        Optional<TenantOrganizationData> savedOrganization = Optional.empty();
        boolean organizationApplied = false;
        if (organizationPatch != null && tenantOrganizationPort != null) {
            savedOrganization = tenantOrganizationPort.save(organizationPatch);
            organizationApplied = savedOrganization != null && savedOrganization.isPresent();
        }

        StatutoryProfilePatchRequest statutoryPatch = request == null ? null : request.statutory();
        Instant now = Instant.now(clock);
        TenantStatutoryProfile profile;
        if (statutoryPatch != null) {
            profile = upsertStatutory(tenantId, statutoryPatch, now);
        } else {
            profile = statutoryProfileRepository.findByTenantId(tenantId).orElse(null);
        }

        writeSettingsUpdatedAudit(context, tenantId, organizationApplied, statutoryPatch != null, now);

        // Response organization reflects what was actually persisted (the
        // saved row when the org patch applied, otherwise the port/registry
        // read) — a deferred org change never masquerades as applied.
        TenantOrganizationDto organization = savedOrganization.isPresent()
                ? TenantSettingsMapper.toOrganizationDto(savedOrganization.get(), tenantContext)
                : organizationDto(tenantId, tenantContext);
        return new TenantSettingsUpdateDto(organization, TenantSettingsMapper.toStatutoryDto(profile));
    }

    // -- statutory upsert ---------------------------------------------------

    private TenantStatutoryProfile upsertStatutory(
            String tenantId, StatutoryProfilePatchRequest patch, Instant now) {
        Optional<TenantStatutoryProfile> existing = statutoryProfileRepository.findByTenantId(tenantId);
        TenantStatutoryProfile profile;
        if (existing.isPresent()) {
            profile = existing.get();
        } else {
            // Plain @Id String (cuid in TS): application-assigned here.
            profile = new TenantStatutoryProfile(UUID.randomUUID().toString(), tenantId);
            profile.setCreatedAt(now);
        }
        TenantSettingsMapper.applyStatutoryPatch(profile, patch);
        profile.setUpdatedAt(now);
        TenantStatutoryProfile saved = statutoryProfileRepository.save(profile);
        return saved != null ? saved : profile;
    }

    // -- tenant resolution ----------------------------------------------------

    private TenantContext resolveTenantContext(String tenantId) {
        Optional<TenantContext> holder = TenantContextHolder.get();
        if (holder.isPresent()) {
            TenantContext bound = holder.get();
            if (!tenantId.equals(bound.tenantId())) {
                throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                        "Actor tenant does not match the resolved tenant context.");
            }
            return bound;
        }
        Optional<TenantContext> found = tenantRegistry.findBySlug(tenantId.toLowerCase(Locale.ROOT));
        if (found == null || found.isEmpty()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Tenant not found.");
        }
        TenantContext resolved = found.get();
        if (!tenantId.equals(resolved.tenantId())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Actor tenant does not match the resolved tenant context.");
        }
        return resolved;
    }

    // -- audit ------------------------------------------------------------------

    private void writeSettingsUpdatedAudit(
            TenantSettingsActorContext context, String tenantId, boolean organizationApplied,
            boolean statutoryApplied, Instant now) {
        if (tenantAuditLogRepository == null) {
            return;
        }
        String actorEmail = context.actorEmail() != null && !context.actorEmail().isBlank()
                ? context.actorEmail().trim()
                : "system";
        // Only persisted changes are named in the summary.
        String summary;
        if (organizationApplied && statutoryApplied) {
            summary = "Updated organization profile (organization, statutory).";
        } else if (organizationApplied) {
            summary = "Updated organization profile (organization).";
        } else if (statutoryApplied) {
            summary = "Updated organization profile (statutory).";
        } else {
            summary = "Updated organization profile (no changes).";
        }
        TenantAuditLog log = new TenantAuditLog(
                UUID.randomUUID().toString(), tenantId, actorEmail, ACTION_SETTINGS_UPDATED, summary);
        log.setActorRole(context.actorRole());
        log.setEntityType("TENANT");
        log.setEntityId(tenantId);
        log.setCreatedAt(now);
        tenantAuditLogRepository.save(log);
    }

    // -- mapping / helpers -------------------------------------------------------

    /**
     * Organization DTO from the persisted profile when the port supplies
     * one; registry fallback (id/slug/timezone/status only) otherwise.
     * A failing port lookup falls back instead of breaking the read.
     */
    private TenantOrganizationDto organizationDto(String tenantId, TenantContext tenantContext) {
        if (tenantOrganizationPort != null) {
            try {
                Optional<TenantOrganizationData> found = tenantOrganizationPort.findById(tenantId);
                if (found != null && found.isPresent()) {
                    return TenantSettingsMapper.toOrganizationDto(found.get(), tenantContext);
                }
            } catch (RuntimeException ex) {
                // Fall through to the registry fallback below.
            }
        }
        return TenantSettingsMapper.toOrganizationDto(tenantContext);
    }

    private static String requireTenantId(TenantSettingsActorContext context) {
        if (context == null || context.tenantId() == null || context.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return context.tenantId().trim();
    }

    private static boolean hasPermission(TenantSettingsActorContext context, String permission) {
        // Mirrors TS hasPerm: "*" holds every permission.
        return context.permissions() != null
                && (context.permissions().contains("*") || context.permissions().contains(permission));
    }
}
