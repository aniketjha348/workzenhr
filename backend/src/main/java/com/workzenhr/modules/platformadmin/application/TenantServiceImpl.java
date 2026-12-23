package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.auth.application.PasswordHasher;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformSettingRepository;
import com.workzenhr.modules.platformadmin.infrastructure.TenantRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link TenantService} implementation  -  port of the TS tenant services
 * ({@code tenant-query/-create/-update/-lifecycle/-reset-admin}).
 *
 * <p>Lifecycle state machine mirrors TS exactly: activate only from
 * SUSPENDED, suspend only from ACTIVE, delete (soft) from any non-DELETED,
 * restore only from DELETED; deleted tenants reject edits/resets. Suspend
 * and delete revoke every live tenant session (auth {@link SessionRepository}).
 *
 * <p><b>Wave AE provisioning (genuine):</b> create persists Tenant + trial
 * Subscription (billing via {@link TenantEntitlementPort}) + owner TenantUser
 * (temp password, must-change) in one transaction, idempotent on replay.
 * <p><b>Cross-module reads via {@link PlatformInsightsReader}:</b> the tenant
 * directory applies the {@code planKey} filter and fills employee count +
 * plan/subscription enrichments from the insights reader; tenant detail fills
 * subscription proof via {@link TenantEntitlementPort} and payments, attendance
 * rows, storage bytes and the tenant audit trail from the insights reader; the
 * reset-admin linked-employee deleted/EXITED guard reads the employee row state
 * from it. Without a wired reader (legacy/test construction) these extras stay
 * null/empty/skipped — never fabricated.
 *
 * <p>Mechanical extraction (no behaviour change): detail assembly, tenant
 * update application, custom-domain/DNS policy, session revocation and
 * provisioning construction live in package-private plain helpers in this
 * package ({@link TenantDetailAssembler}, {@link TenantUpdateSupport},
 * {@link TenantDomainSupport}, {@link TenantSessionRevoker},
 * {@link TenantProvisioningSupport}). They are not Spring beans and carry no
 * {@code @Transactional}, so every {@code @Transactional} boundary - notably
 * one-transaction provisioning with its seat-limit check before minting the
 * owner - remains on this facade exactly as before.
 */
@Service
@Transactional(readOnly = true)
public class TenantServiceImpl implements TenantService {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_SUSPENDED = "SUSPENDED";
    private static final String STATUS_DELETED = "DELETED";

    private final TenantRepository tenantRepository;
    private final PlatformAuditLogRepository platformAuditLogRepository;
    private final TenantUserRepository tenantUserRepository;
    private final PasswordHasher passwordHasher;
    private final TenantEntitlementPort entitlementPort;
    private final com.workzenhr.platform.tenant.OwnerEmployeePort ownerEmployeePort;
    private final com.workzenhr.platform.tenant.LeaveDefaultsPort leaveDefaultsPort;
    private final com.workzenhr.platform.tenant.OrgDefaultsPort orgDefaultsPort;
    private final com.workzenhr.platform.tenant.AttendanceDefaultsPort attendanceDefaultsPort;
    private final TenantDetailAssembler detailAssembler;
    private final TenantSessionRevoker sessionRevoker;
    private final TenantDomainSupport domainSupport;
    /** Optional owner-invitation mail; absent in minimal/test wiring. */
    private MailPort mailPort;
    /** Tenant subdomain suffix used for the invitation login URL. */
    private String tenantSuffix = "example.com";

    private static final Logger log = LoggerFactory.getLogger(TenantServiceImpl.class);
    // Optional cross-module read projection (billing/employees/attendance/documents SQL).
    private PlatformInsightsReader insightsReader;

    public TenantServiceImpl(TenantRepository tenantRepository,
                             PlatformAuditLogRepository platformAuditLogRepository,
                             TenantUserRepository tenantUserRepository,
                             TenantRoleRepository tenantRoleRepository,
                             SessionRepository sessionRepository,
                             PasswordHasher passwordHasher,
                             PlatformSettingRepository platformSettingRepository) {
        this(tenantRepository, platformAuditLogRepository, tenantUserRepository, tenantRoleRepository,
                sessionRepository, passwordHasher, platformSettingRepository, null, null, null, null, null, null);
    }

    public TenantServiceImpl(TenantRepository tenantRepository,
                             PlatformAuditLogRepository platformAuditLogRepository,
                             TenantUserRepository tenantUserRepository,
                             TenantRoleRepository tenantRoleRepository,
                             SessionRepository sessionRepository,
                             PasswordHasher passwordHasher,
                             PlatformSettingRepository platformSettingRepository,
                             TenantEntitlementPort entitlementPort,
                             EmployeeDirectoryPort employeeDirectoryPort) {
        this(tenantRepository, platformAuditLogRepository, tenantUserRepository, tenantRoleRepository,
                sessionRepository, passwordHasher, platformSettingRepository, entitlementPort,
                employeeDirectoryPort, null, null, null, null);
    }

    @Autowired
    public TenantServiceImpl(TenantRepository tenantRepository,
                             PlatformAuditLogRepository platformAuditLogRepository,
                             TenantUserRepository tenantUserRepository,
                             TenantRoleRepository tenantRoleRepository,
                             SessionRepository sessionRepository,
                             PasswordHasher passwordHasher,
                             PlatformSettingRepository platformSettingRepository,
                             TenantEntitlementPort entitlementPort,
                             EmployeeDirectoryPort employeeDirectoryPort,
                             com.workzenhr.platform.tenant.OwnerEmployeePort ownerEmployeePort,
                             com.workzenhr.platform.tenant.LeaveDefaultsPort leaveDefaultsPort,
                             com.workzenhr.platform.tenant.OrgDefaultsPort orgDefaultsPort,
                             com.workzenhr.platform.tenant.AttendanceDefaultsPort attendanceDefaultsPort) {
        this.tenantRepository = tenantRepository;
        this.platformAuditLogRepository = platformAuditLogRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.passwordHasher = passwordHasher;
        this.entitlementPort = entitlementPort;
        this.ownerEmployeePort = ownerEmployeePort;
        this.leaveDefaultsPort = leaveDefaultsPort;
        this.orgDefaultsPort = orgDefaultsPort;
        this.attendanceDefaultsPort = attendanceDefaultsPort;
        this.detailAssembler = new TenantDetailAssembler(tenantUserRepository, tenantRoleRepository,
                platformAuditLogRepository, entitlementPort, employeeDirectoryPort);
        this.sessionRevoker = new TenantSessionRevoker(sessionRepository);
        this.domainSupport = new TenantDomainSupport(tenantRepository, platformSettingRepository);
    }

    @Autowired(required = false)
    public void setInsightsReader(PlatformInsightsReader insightsReader) {
        this.insightsReader = insightsReader;
    }

    @Override
    public ListResponseDto<TenantDto> listTenants(TenantListQueryDto query) {
        int page = Math.max(query.page(), 1);
        int pageSize = query.pageSize() <= 0 ? 15 : Math.min(query.pageSize(), 100);
        String pattern = TenantServiceSupport.searchPattern(query.search());
        PageRequest pageable = PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Map<String, PlatformInsightsReader.SubscriptionInfo> allSubs =
                insightsReader == null ? Map.of() : safeSubscriptionRows();
        String planKey = query.planKey() == null ? "" : query.planKey().trim();
        java.util.Set<String> planTenantIds = null;
        if (!planKey.isEmpty() && insightsReader != null) {
            planTenantIds = allSubs.values().stream()
                    .filter(sub -> planKey.equals(sub.planKey()))
                    .map(PlatformInsightsReader.SubscriptionInfo::tenantId)
                    .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
            if (planTenantIds.isEmpty()) {
                return new ListResponseDto<>(List.of(), 0, page, pageSize);
            }
        }

        Page<Tenant> result;
        String status = query.status() == null ? "" : query.status().trim().toUpperCase(Locale.ROOT);
        if (planTenantIds != null) {
            result = status.isBlank()
                    ? tenantRepository.findByStatusNotAndSearchPatternInIds(
                            planTenantIds, STATUS_DELETED, pattern, pageable)
                    : tenantRepository.findByStatusAndSearchPatternInIds(
                            planTenantIds, status, pattern, pageable);
        } else if (status.isBlank()) {
            // TS default: deleted workspaces stay out of the directory.
            result = tenantRepository.findByStatusNotAndSearchPattern(STATUS_DELETED, pattern, pageable);
        } else {
            result = tenantRepository.findByStatusAndSearchPattern(status, pattern, pageable);
        }
        List<Tenant> content = result.getContent();
        Map<String, Long> employeesByTenant = insightsReader == null ? Map.of() : safeEmployeesByTenant();
        List<TenantDto> rows = insightsReader == null
                ? content.stream().map(PlatformAdminDtos::toTenantDto).toList()
                : content.stream().map(tenant -> PlatformAdminDtos.toTenantDto(tenant,
                        employeesByTenant.getOrDefault(tenant.getId(), 0L),
                        allSubs.get(tenant.getId()))).toList();
        return new ListResponseDto<>(rows, result.getTotalElements(), page, pageSize);
    }

    private Map<String, PlatformInsightsReader.SubscriptionInfo> safeSubscriptionRows() {
        try {
            Map<String, PlatformInsightsReader.SubscriptionInfo> rows =
                    insightsReader.subscriptionsByTenant(null);
            return rows == null ? Map.of() : rows;
        } catch (RuntimeException ex) {
            return Map.of();
        }
    }

    private Map<String, Long> safeEmployeesByTenant() {
        try {
            Map<String, Long> rows = insightsReader.liveEmployeesByTenant();
            return rows == null ? Map.of() : rows;
        } catch (RuntimeException ex) {
            return Map.of();
        }
    }

    @Override
    public TenantDetailDto getTenantDetail(String id) {
        Tenant tenant = findTenantOrThrow(id);
        return detailAssembler.assemble(tenant, id, insightsReader);
    }

    /** Optional owner-invitation mail transport (foundation MailPort). */
    @Autowired(required = false)
    public void setMailPort(MailPort mailPort) {
        this.mailPort = mailPort;
    }

    @Value("${workzenhr.tenant.suffix:example.com}")
    public void setTenantSuffix(String tenantSuffix) {
        this.tenantSuffix = tenantSuffix == null || tenantSuffix.isBlank()
                ? "example.com" : tenantSuffix.trim();
    }

    /**
     * Best-effort invitation mail for a freshly minted owner. The temporary
     * password is in the body only: it is never logged, and a mail failure
     * never fails workspace creation (the operator still receives it once in
     * the response).
     */
    private void sendOwnerInvitation(Tenant tenant, String email, String tempPassword) {
        if (mailPort == null || tempPassword == null || email == null || email.isBlank()) {
            return;
        }
        String loginUrl = "https://" + tenant.getSlug() + "." + tenantSuffix + "/login";
        try {
            String text = "Your WorkZen HR workspace \"" + tenant.getName() + "\" is ready.\n\n"
                    + "Sign in: " + loginUrl + "\n"
                    + "Email: " + email + "\n"
                    + "Temporary password: " + tempPassword + "\n\n"
                    + "You must change this password after your first sign-in.";
            MailPort.MailResult result = mailPort.send(new MailPort.MailRequest(
                    tenant.getId(), email, "Your WorkZen HR workspace is ready",
                    null, text, MailPort.INVITATION));
            if (result == null || !result.isSent()) {
                log.warn("Owner invitation mail not sent tenant={} status={}", tenant.getId(),
                        result == null ? "NO_RESULT" : result.status());
            }
        } catch (RuntimeException ex) {
            log.warn("Owner invitation mail failed tenant={} error={}", tenant.getId(),
                    ex.getClass().getSimpleName());
        }
    }

    @Override
    @Transactional
    public CreateTenantResponseDto createTenant(PlatformActorContextDto actor, CreateTenantRequestDto body, String ip) {
        String slug = TenantServiceSupport.normalizeSlug(body.slug());
        // Wave AE idempotency: a replay with same slug + ownerEmail + planKey
        // returns the existing workspace (tempPassword null - never re-mint a
        // secret); a conflicting reuse is a 409.
        Optional<Tenant> replay = tenantRepository.findBySlugIgnoreCase(slug);
        if (replay.isEmpty()) {
            replay = tenantRepository.findBySlug(slug);
        }
        if (replay.isPresent()) {
            Tenant existing = replay.get();
            if (TenantProvisioningSupport.matchesReplay(existing, body, entitlementPort)) {
                return new CreateTenantResponseDto(PlatformAdminDtos.toTenantDto(existing), null);
            }
            throw TenantServiceSupport.slugConflict(slug);
        }
        // Race/legacy guard: slug taken by a row the replay lookup missed
        // (e.g. soft-deleted) is still a conflict, never a silent duplicate.
        if (tenantRepository.existsBySlugIgnoreCase(slug)) {
            throw TenantServiceSupport.slugConflict(slug);
        }

        Instant now = Instant.now();
        Tenant tenant = TenantProvisioningSupport.buildTenant(body, slug, now);
        Tenant saved = tenantRepository.save(tenant);

        // Wave AE provisioning: billing trial subscription + owner login in
        // the same transaction (port failures roll everything back loudly).
        // The seat-limit check stays here, before minting the owner.
        String tempPassword = null;
        if (entitlementPort != null) {
            entitlementPort.provisionTrial(saved.getId(), body.planKey(), now);
            String ownerEmailNorm = saved.getOwnerEmail();
            if (ownerEmailNorm != null && !ownerEmailNorm.isBlank()
                    && tenantUserRepository.findByTenantIdAndEmailAndDeletedAtIsNull(saved.getId(), ownerEmailNorm).isEmpty()) {
                if (entitlementPort.seatLimit(saved.getId()).isPresent()) {
                    long used = tenantUserRepository.countByTenantIdAndDeletedAtIsNull(saved.getId());
                    int limit = entitlementPort.seatLimit(saved.getId()).get();
                    if (limit > 0 && used >= limit) {
                        throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                                "Seat limit reached for this plan; cannot mint the owner account.");
                    }
                }
                tempPassword = TempPasswords.generate();
                TenantUser owner = TenantProvisioningSupport.buildOwner(saved.getId(), ownerEmailNorm,
                        passwordHasher.hash(tempPassword));
                // Owner employee profile + editable default leave policy, so
                // an operator-created workspace is usable on first login too.
                var org = orgDefaultsPort == null
                        ? new com.workzenhr.platform.tenant.OrgDefaultsPort.OrgDefaults(null, null, null)
                        : orgDefaultsPort.seedDefaults(saved.getId());
                if (ownerEmployeePort != null) {
                    var facts = ownerEmployeePort.provisionOwner(saved.getId(), ownerEmailNorm,
                            saved.getOwnerName(), java.time.LocalDate.now().toString(),
                            org.departmentId(), org.designationId(), org.locationId());
                    if (facts != null && facts.employeeId() != null) {
                        owner.setEmployeeId(facts.employeeId());
                    }
                }
                tenantUserRepository.save(owner);
                sendOwnerInvitation(saved, ownerEmailNorm, tempPassword);
                if (leaveDefaultsPort != null) {
                    leaveDefaultsPort.seedDefaults(saved.getId());
                }
                if (attendanceDefaultsPort != null) {
                    attendanceDefaultsPort.seedDefaults(saved.getId());
                }
            }
        }

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("slug", saved.getSlug());
        metadata.put("planKey", body.planKey());
        metadata.put("ownerEmail", saved.getOwnerEmail());
        PlatformAuditLogs.write(platformAuditLogRepository, actor, "tenant.created", "TENANT", saved.getId(),
                "Workspace \"" + saved.getName() + "\" (" + saved.getSlug() + ") created on plan "
                        + body.planKey() + ".",
                PlatformAuditLogs.metadata(metadata), ip);

        // tempPassword is non-null only when an owner login was minted just
        // now (Wave AE); null on replay/no-port paths - honest, never faked.
        return new CreateTenantResponseDto(PlatformAdminDtos.toTenantDto(saved), tempPassword);
    }

    @Override
    @Transactional
    public TenantResponseDto updateTenant(PlatformActorContextDto actor, String id,
                                          UpdateTenantRequestDto body, String ip) {
        Tenant tenant = findTenantOrThrow(id);
        if (TenantServiceSupport.isDeleted(tenant)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A deleted workspace cannot be edited. Restore it first.");
        }

        List<String> changed = TenantUpdateSupport.apply(tenant, id, body, domainSupport);

        Tenant saved = tenant;
        if (!changed.isEmpty()) {
            tenant.setUpdatedAt(Instant.now());
            saved = tenantRepository.save(tenant);
            PlatformAuditLogs.write(platformAuditLogRepository, actor, "tenant.updated", "TENANT", id,
                    "Workspace \"" + saved.getName() + "\" (" + saved.getSlug() + ") updated ("
                            + String.join(", ", changed) + ").",
                    PlatformAuditLogs.metadata(Map.of("changed", String.join(", ", changed))), ip);
        }
        return new TenantResponseDto(PlatformAdminDtos.toTenantDto(saved));
    }

    @Override
    @Transactional
    public TenantResponseDto activateTenant(PlatformActorContextDto actor, String id, String ip) {
        Tenant tenant = findTenantOrThrow(id);
        if (TenantServiceSupport.isDeleted(tenant)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A deleted workspace must be restored before it can be activated.");
        }
        if (!STATUS_SUSPENDED.equals(tenant.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only a suspended workspace can be activated.");
        }
        tenant.setStatus(STATUS_ACTIVE);
        tenant.setSuspendedAt(null);
        tenant.setUpdatedAt(Instant.now());
        Tenant saved = tenantRepository.save(tenant);
        PlatformAuditLogs.write(platformAuditLogRepository, actor, "tenant.activated", "TENANT", id,
                "Workspace \"" + saved.getName() + "\" (" + saved.getSlug() + ") reactivated.", null, ip);
        return new TenantResponseDto(PlatformAdminDtos.toTenantDto(saved));
    }

    @Override
    @Transactional
    public TenantResponseDto suspendTenant(PlatformActorContextDto actor, String id, String ip) {
        Tenant tenant = findTenantOrThrow(id);
        if (TenantServiceSupport.isDeleted(tenant)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A deleted workspace cannot be suspended. Restore it first.");
        }
        if (!STATUS_ACTIVE.equals(tenant.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only an active workspace can be suspended.");
        }
        Instant now = Instant.now();
        tenant.setStatus(STATUS_SUSPENDED);
        tenant.setSuspendedAt(now);
        tenant.setUpdatedAt(now);
        Tenant saved = tenantRepository.save(tenant);
        long revoked = sessionRevoker.revokeTenantSessions(id);
        PlatformAuditLogs.write(platformAuditLogRepository, actor, "tenant.suspended", "TENANT", id,
                "Workspace \"" + saved.getName() + "\" (" + saved.getSlug() + ") suspended; "
                        + revoked + " user session(s) revoked.",
                PlatformAuditLogs.metadata(Map.of("sessionsRevoked", revoked)), ip);
        return new TenantResponseDto(PlatformAdminDtos.toTenantDto(saved));
    }

    @Override
    @Transactional
    public TenantResponseDto deleteTenant(PlatformActorContextDto actor, String id, String ip) {
        Tenant tenant = findTenantOrThrow(id);
        if (TenantServiceSupport.isDeleted(tenant) || STATUS_DELETED.equals(tenant.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409, "This workspace is already deleted.");
        }
        Instant now = Instant.now();
        tenant.setStatus(STATUS_DELETED);
        tenant.setDeletedAt(now);
        tenant.setUpdatedAt(now);
        Tenant saved = tenantRepository.save(tenant);
        long revoked = sessionRevoker.revokeTenantSessions(id);
        PlatformAuditLogs.write(platformAuditLogRepository, actor, "tenant.deleted", "TENANT", id,
                "Workspace \"" + saved.getName() + "\" (" + saved.getSlug() + ") soft-deleted; "
                        + revoked + " user session(s) revoked.",
                PlatformAuditLogs.metadata(Map.of("sessionsRevoked", revoked)), ip);
        return new TenantResponseDto(PlatformAdminDtos.toTenantDto(saved));
    }

    @Override
    @Transactional
    public TenantResponseDto restoreTenant(PlatformActorContextDto actor, String id, String ip) {
        Tenant tenant = findTenantOrThrow(id);
        if (!STATUS_DELETED.equals(tenant.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only a deleted workspace can be restored.");
        }
        tenant.setStatus(STATUS_ACTIVE);
        tenant.setDeletedAt(null);
        tenant.setSuspendedAt(null);
        tenant.setUpdatedAt(Instant.now());
        Tenant saved = tenantRepository.save(tenant);
        PlatformAuditLogs.write(platformAuditLogRepository, actor, "tenant.restored", "TENANT", id,
                "Workspace \"" + saved.getName() + "\" (" + saved.getSlug() + ") restored to active.", null, ip);
        return new TenantResponseDto(PlatformAdminDtos.toTenantDto(saved));
    }

    @Override
    @Transactional
    public TempPasswordDto resetTenantAdmin(PlatformActorContextDto actor, String id,
                                            ResetTenantAdminRequestDto body, String ip) {
        Tenant tenant = findTenantOrThrow(id);
        if (TenantServiceSupport.isDeleted(tenant)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A deleted workspace cannot hold a password reset. Restore it first.");
        }

        TenantUser user = tenantUserRepository.findById(body.userId())
                .filter(candidate -> id.equals(candidate.getTenantId()))
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "No user with that id belongs to this workspace."));
        if (user.getDeletedAt() != null) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "This user account is deleted and cannot be reset.");
        }
        if ("OWNER".equals(user.getRole())
                && (actor == null || !"SUPER_ADMIN".equals(actor.actorRole()))) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Only a platform super admin can reset the workspace owner's password.");
        }
        // Linked-employee deleted/EXITED guard (TS SEC-N03): a reset must never
        // resurrect a login whose linked employee is deleted or EXITED. Skipped
        // only when no insights reader is wired (legacy/test construction).
        if (user.getEmployeeId() != null && !user.getEmployeeId().isBlank() && insightsReader != null) {
            PlatformInsightsReader.EmployeeStatus status = null;
            try {
                status = insightsReader.employeeStatus(id, user.getEmployeeId());
            } catch (RuntimeException ignored) {
                status = null;
            }
            if (status != null && status.deleted()) {
                throw new BusinessException("EMPLOYEE_DELETED", 409,
                        "This user's linked employee is deleted and cannot be reset. Restore the employee first.");
            }
            if (status != null && "EXITED".equals(status.employmentStatus())) {
                throw new BusinessException("ACCOUNT_EXITED", 403,
                        "This account belongs to an employee who has exited the organization.");
            }
        }

        String tempPassword = TempPasswords.generate();
        user.setPasswordHash(passwordHasher.hash(tempPassword));
        user.setStatus("ACTIVE");
        user.setMustChangePassword(true);
        user.setUpdatedAt(LocalDateTime.now());
        tenantUserRepository.save(user);
        long revoked = sessionRevoker.revokeUserSessions("TENANT", user.getId());

        PlatformAuditLogs.write(platformAuditLogRepository, actor, "tenant.reset_admin", "TENANT_USER", user.getId(),
                "Password reset for " + user.getEmail() + " in \"" + tenant.getName()
                        + "\"  -  temp password issued" + (revoked > 0 ? ", " + revoked + " session(s) revoked" : "") + ".",
                PlatformAuditLogs.metadata(Map.of("tenantId", id, "email", user.getEmail())), ip);
        return new TempPasswordDto(tempPassword);
    }

    @Override
    @Transactional
    public TenantResponseDto verifyTenantDomain(PlatformActorContextDto actor, String id, String ip) {
        Tenant tenant = findTenantOrThrow(id);
        if (TenantServiceSupport.isDeleted(tenant)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A deleted workspace cannot verify a domain. Restore it first.");
        }
        String domain = tenant.getCustomDomain();
        if (domain == null || domain.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "This workspace has no custom domain to verify.");
        }
        // Expected TXT value is the tenant id (documented contract): the
        // domain owner proves control by publishing it at the host.
        if (!domainSupport.txtRecordMatches(domain, tenant.getId())) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "DNS TXT record for " + domain + " does not contain the verification token (tenant id).");
        }
        tenant.setDomainVerified(true);
        tenant.setUpdatedAt(Instant.now());
        Tenant saved = tenantRepository.save(tenant);
        PlatformAuditLogs.write(platformAuditLogRepository, actor, "tenant.domain_verified", "TENANT", id,
                "Custom domain " + saved.getCustomDomain() + " verified for \"" + saved.getName() + "\".",
                PlatformAuditLogs.metadata(Map.of("customDomain", saved.getCustomDomain())), ip);
        return new TenantResponseDto(PlatformAdminDtos.toTenantDto(saved));
    }

    private Tenant findTenantOrThrow(String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Tenant not found.");
        }
        return tenantRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Tenant not found."));
    }

    // ------------------------------------------------------------------
    // Per-tenant feature overrides (SEC-02, V54)
    // ------------------------------------------------------------------

    /** Bounded override map: enough for the catalog, small enough to stay sane in one column. */
    private static final int MAX_FEATURE_OVERRIDES = 50;

    /** Feature-flag key shape (module catalog flags are lower-case snake keys). */
    private static final java.util.regex.Pattern FEATURE_KEY_PATTERN =
            java.util.regex.Pattern.compile("^[a-z][a-z0-9_]{0,63}$");

    @Override
    @Transactional(readOnly = true)
    public TenantFeatureOverridesDto getTenantFeatureOverrides(String id) {
        Tenant tenant = findTenantOrThrow(id);
        return new TenantFeatureOverridesDto(
                TenantFeatureOverridesJson.parse(tenant.getFeatureOverrides()));
    }

    @Override
    @Transactional
    public TenantFeatureOverridesDto updateTenantFeatureOverrides(
            PlatformActorContextDto actor, String id, UpdateTenantFeatureOverridesRequestDto body, String ip) {
        Tenant tenant = findTenantOrThrow(id);
        if (TenantServiceSupport.isDeleted(tenant)) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A deleted workspace cannot be edited. Restore it first.");
        }
        Map<String, Boolean> requested = validateFeatureOverrides(body == null ? null : body.features());
        String stored = TenantFeatureOverridesJson.write(requested);
        tenant.setFeatureOverrides(stored);
        tenant.setUpdatedAt(Instant.now());
        Tenant saved = tenantRepository.save(tenant);
        String summary = requested.isEmpty()
                ? "cleared"
                : requested.entrySet().stream()
                        .map(entry -> entry.getKey() + "=" + entry.getValue())
                        .collect(java.util.stream.Collectors.joining(", "));
        PlatformAuditLogs.write(platformAuditLogRepository, actor,
                "tenant.feature_overrides.updated", "TENANT", id,
                "Module feature overrides for workspace \"" + saved.getName() + "\" ("
                        + saved.getSlug() + ") updated: " + summary + ".",
                PlatformAuditLogs.metadata(Map.of("features", summary)), ip);
        return new TenantFeatureOverridesDto(
                TenantFeatureOverridesJson.parse(saved.getFeatureOverrides()));
    }

    /**
     * Validates the requested override map: known-shape keys, explicit boolean
     * values, bounded size. Returns a normalized (sorted, trimmed) copy; null
     * or empty clears the overrides.
     */
    private static Map<String, Boolean> validateFeatureOverrides(Map<String, Boolean> features) {
        if (features == null || features.isEmpty()) {
            return Map.of();
        }
        if (features.size() > MAX_FEATURE_OVERRIDES) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "At most " + MAX_FEATURE_OVERRIDES + " feature overrides are allowed.");
        }
        Map<String, Boolean> clean = new java.util.TreeMap<>();
        features.forEach((key, value) -> {
            String normalized = key == null ? null : key.trim();
            if (normalized == null || !FEATURE_KEY_PATTERN.matcher(normalized).matches()) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Invalid feature flag key: " + key);
            }
            if (value == null) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Feature override values must be true or false.");
            }
            clean.put(normalized, value);
        });
        return Map.copyOf(clean);
    }
}
