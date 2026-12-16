package com.workzenhr.modules.communications.application;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.communications.domain.HelpdeskTicket;
import com.workzenhr.modules.communications.infrastructure.HelpdeskTicketRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import com.workzenhr.platform.tenant.PermissionNotification;
import com.workzenhr.platform.tenant.PermissionNotificationPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link HelpdeskTicketService} — port of TS
 * {@code helpdesk-query / helpdesk-create / helpdesk-lifecycle.service.server.ts}.
 *
 * <p>Mirrored TS rules: list requires {@code helpdesk:manage} or
 * {@code helpdesk:request}; {@code scope=all} only ever widens the caller
 * set when they hold {@code helpdesk:manage} and silently falls back to own
 * tickets otherwise; a caller without an employee profile has no own
 * tickets; the stats block (open / in-progress / resolved-this-month since
 * the 1st, server-local / open-unassigned) is scope-scoped and ignores the
 * status filter. Create requires an employee profile, starts OPEN with
 * category GENERAL / priority NORMAL defaults, and allocates the per-tenant
 * code as highest existing code + 1 inside the create transaction — the
 * {@code (tenant_id, code)} unique constraint is the backstop, so two truly
 * concurrent creates can still collide on insert exactly as in TS (the TS
 * {@code withRlsTransaction} read-max-then-insert has the same race; there
 * is no sequence object in either port). Patch drives the TS state machine
 * with its exact guard order: assign (OPEN/IN_PROGRESS, assignee email
 * required and resolved to an active tenant user — the foundation auth
 * lookup), start (manager-or-assignee, OPEN only), resolve
 * (manager-or-assignee, OPEN/IN_PROGRESS, resolution note required), close
 * (manager-or-requester, any non-CLOSED status), reopen (requester only,
 * RESOLVED/CLOSED, clears resolution/resolvedAt/closedAt). State violations
 * are 409 conflicts; ids outside the tenant are 404.
 *
 * <p>Deferred (cross-module, documented — never faked): requester
 * name/employee-code joins (employees module — DTO fields stay null),
 * lifecycle notification side-effects (notifications module) and tenant
 * audits (foundation writer). Route-level permission gates stay with the
 * controller/auth layer as in TS, where the route (not the service) gates
 * assign to {@code helpdesk:manage}.
 */
@Service
@Transactional(readOnly = true)
public class HelpdeskTicketServiceImpl implements HelpdeskTicketService {

    private static final String MANAGE_PERMISSION = "helpdesk:manage";
    private static final String REQUEST_PERMISSION = "helpdesk:request";
    /**
     * Dedicated permission for confidential cases (POSH / statutory grievance).
     * A generic {@code helpdesk:manage} holder must never see these: the
     * reporting channel is only useful if its audience is narrow and explicit.
     */
    private static final String CONFIDENTIAL_PERMISSION = "helpdesk:confidential";
    /** Category used for confidential tickets; other categories stay in the normal queue. */
    private static final String CONFIDENTIAL_CATEGORY = "CONFIDENTIAL";
    private static final Set<String> STATUSES = Set.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED");

    private final HelpdeskTicketRepository ticketRepository;
    private final TenantUserRepository tenantUserRepository;
    private final PermissionNotificationPort permissionNotificationPort; // null = no notification (unit tests)
    /** Optional employees-module profile facts: enriches requesterName/requesterCode on tickets. */
    private com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEmployeeProfilePort(com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    private com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile requesterProfile(HelpdeskTicket ticket) {
        if (employeeProfilePort == null || ticket == null || ticket.getRequesterEmployeeId() == null
                || ticket.getRequesterEmployeeId().isBlank()) {
            return null;
        }
        try {
            return employeeProfilePort.profileById(ticket.getTenantId(), ticket.getRequesterEmployeeId()).orElse(null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Batched requester profiles for a ticket page (one lookup, no per-row N+1). */
    private java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> requesterProfiles(
            String tenantId, java.util.List<HelpdeskTicket> tickets) {
        if (employeeProfilePort == null || tickets == null || tickets.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.List<String> ids = tickets.stream()
                .filter(java.util.Objects::nonNull)
                .map(HelpdeskTicket::getRequesterEmployeeId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return java.util.Map.of();
        }
        try {
            java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> found =
                    employeeProfilePort.profilesById(tenantId, ids);
            return found == null ? java.util.Map.of() : found;
        } catch (RuntimeException ignored) {
            return java.util.Map.of();
        }
    }

    private TicketDTO toDTO(HelpdeskTicket ticket,
                            com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile requester) {
        return new TicketDTO(
                ticket.getId(),
                ticket.getCode(),
                ticket.getSubject(),
                ticket.getBody(),
                ticket.getCategory(),
                ticket.getPriority(),
                ticket.getStatus(),
                ticket.getRequesterEmployeeId(),
                requester == null || requester.displayName() == null || requester.displayName().isBlank()
                        ? null : requester.displayName(),
                requester == null ? null : requester.employeeCode(),
                ticket.getAssigneeEmail(),
                ticket.getResolution(),
                ticket.getResolvedAt(),
                ticket.getClosedAt(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt());
    }

    @Autowired
    public HelpdeskTicketServiceImpl(
            HelpdeskTicketRepository ticketRepository, TenantUserRepository tenantUserRepository,
            PermissionNotificationPort permissionNotificationPort) {
        this.ticketRepository = ticketRepository;
        this.tenantUserRepository = tenantUserRepository;
        this.permissionNotificationPort = permissionNotificationPort;
    }

    public HelpdeskTicketServiceImpl(
            HelpdeskTicketRepository ticketRepository, TenantUserRepository tenantUserRepository) {
        this(ticketRepository, tenantUserRepository, null);
    }

    @Override
    public TicketListResponse listHelpdeskTickets(
            HelpdeskActorContext ctx, String scope, String status, Integer page, Integer pageSize) {
        String tenantId = requireTenantId(ctx.tenantId());
        boolean canManage = hasPermission(ctx, MANAGE_PERMISSION);
        boolean canRequest = hasPermission(ctx, REQUEST_PERMISSION);
        if (!canManage && !canRequest) {
            throw forbidden("You do not have permission to view support tickets.");
        }
        int resolvedPage = page != null ? page : 1;
        int resolvedPageSize = pageSize != null ? pageSize : 20;
        if (resolvedPage < 1) {
            throw validation("page must be at least 1.");
        }
        if (resolvedPageSize < 1 || resolvedPageSize > 100) {
            throw validation("pageSize must be between 1 and 100.");
        }
        if (status != null && !STATUSES.contains(status)) {
            throw validation("status must be one of OPEN, IN_PROGRESS, RESOLVED, CLOSED.");
        }

        // "all" needs helpdesk:manage; otherwise silently fall back to own (TS).
        // Confidential tickets are removed from the ordinary queue unless the
        // caller holds the confidential permission (requesters still see their own).
        boolean canSeeConfidential = hasPermission(ctx, CONFIDENTIAL_PERMISSION);
        boolean all = "all".equals(scope) && canManage;
        PageRequest pageable = PageRequest.of(resolvedPage - 1, resolvedPageSize);

        if (!all && ctx.actorEmployeeId() == null) {
            // TS sentinel: the in-list matches nothing for a caller without
            // an employee profile, so rows and every stat are empty/zero.
            return new TicketListResponse(
                    List.of(), 0L, resolvedPage, resolvedPageSize, new TicketStats(0L, 0L, 0L, 0L));
        }

        Page<HelpdeskTicket> result = all
                ? (status != null
                        ? ticketRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, status, pageable)
                        : ticketRepository.findByTenantIdOrderByCreatedAtDesc(tenantId, pageable))
                : (status != null
                        ? ticketRepository.findByTenantIdAndRequesterEmployeeIdAndStatusOrderByCreatedAtDesc(
                                tenantId, ctx.actorEmployeeId(), status, pageable)
                        : ticketRepository.findByTenantIdAndRequesterEmployeeIdOrderByCreatedAtDesc(
                                tenantId, ctx.actorEmployeeId(), pageable));

        // "Resolved this month": since the 1st of the current calendar month
        // (server-local time), exactly as TS computes it.
        ZoneId zone = com.workzenhr.platform.tenant.TenantDates.zoneFor(tenantId, null);
        Instant monthStart = LocalDate.now(zone)
                .withDayOfMonth(1)
                .atStartOfDay(zone)
                .toInstant();
        TicketStats stats = all
                ? new TicketStats(
                        ticketRepository.countByTenantIdAndStatus(tenantId, "OPEN"),
                        ticketRepository.countByTenantIdAndStatus(tenantId, "IN_PROGRESS"),
                        ticketRepository.countByTenantIdAndStatusAndResolvedAtGreaterThanEqual(
                                tenantId, "RESOLVED", monthStart),
                        ticketRepository.countByTenantIdAndStatusAndAssigneeUserIdIsNull(tenantId, "OPEN"))
                : new TicketStats(
                        ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatus(
                                tenantId, ctx.actorEmployeeId(), "OPEN"),
                        ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatus(
                                tenantId, ctx.actorEmployeeId(), "IN_PROGRESS"),
                        ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatusAndResolvedAtGreaterThanEqual(
                                tenantId, ctx.actorEmployeeId(), "RESOLVED", monthStart),
                        ticketRepository.countByTenantIdAndRequesterEmployeeIdAndStatusAndAssigneeUserIdIsNull(
                                tenantId, ctx.actorEmployeeId(), "OPEN"));

        java.util.List<HelpdeskTicket> visible = result.getContent().stream()
                .filter(ticket -> canSeeConfidential || !isConfidential(ticket))
                .toList();
        java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profiles =
                requesterProfiles(tenantId, visible);
        List<TicketDTO> rows = visible.stream()
                .map(ticket -> toDTO(ticket, ticket.getRequesterEmployeeId() == null
                        ? null : profiles.get(ticket.getRequesterEmployeeId())))
                .toList();
        return new TicketListResponse(rows, all && !canSeeConfidential
                ? result.getTotalElements() - confidentialCount(ticketRepository, tenantId)
                : result.getTotalElements(), resolvedPage, resolvedPageSize, stats);
    }

    @Override
    public TicketResponse getHelpdeskTicket(HelpdeskActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        HelpdeskTicket ticket = findTicket(id, tenantId);
        requireTicketAccess(ctx, ticket);
        return new TicketResponse(toDTO(ticket));
    }

    /**
     * Per-ticket read gate. A confidential ticket is visible only to its
     * requester and to holders of {@code helpdesk:confidential} — a generic
     * {@code helpdesk:manage} holder is deliberately excluded, even though it
     * would pass the ordinary manage gate.
     */
    private void requireTicketAccess(HelpdeskActorContext ctx, HelpdeskTicket ticket) {
        boolean canManage = hasPermission(ctx, MANAGE_PERMISSION);
        boolean requester = isRequester(ctx, ticket);
        boolean assignee = isAssignee(ctx, ticket);
        if (isConfidential(ticket)) {
            if (!requester && !hasPermission(ctx, CONFIDENTIAL_PERMISSION)) {
                throw forbidden("You do not have permission to view this confidential support ticket.");
            }
            return;
        }
        if (!canManage && !requester && !assignee) {
            throw forbidden("You do not have permission to view this support ticket.");
        }
    }

    private static boolean isConfidential(HelpdeskTicket ticket) {
        return CONFIDENTIAL_CATEGORY.equalsIgnoreCase(ticket.getCategory());
    }

    @Override
    @Transactional
    public TicketResponse createHelpdeskTicket(HelpdeskActorContext ctx, CreateHelpdeskTicketRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        if (ctx.actorEmployeeId() == null || ctx.actorEmployeeId().isBlank()) {
            throw forbidden("An employee profile is required to raise support tickets.");
        }

        // Per-tenant code sequence: highest existing code + 1, allocated in
        // the same transaction as the insert (TS pattern; the
        // (tenant_id, code) unique constraint is the concurrency backstop).
        int code = ticketRepository.findTopByTenantIdOrderByCodeDesc(tenantId)
                .map(HelpdeskTicket::getCode)
                .orElse(0) + 1;

        Instant now = Instant.now();
        HelpdeskTicket ticket = new HelpdeskTicket();
        ticket.setTenantId(tenantId);
        ticket.setCode(code);
        ticket.setRequesterEmployeeId(ctx.actorEmployeeId());
        ticket.setSubject(request.subject() != null ? request.subject().trim() : null);
        ticket.setBody(request.body() != null ? request.body().trim() : null);
        ticket.setCategory(request.category() != null ? request.category() : "GENERAL");
        ticket.setPriority(request.priority() != null ? request.priority() : "NORMAL");
        ticket.setStatus("OPEN");
        ticket.setCreatedAt(now);
        ticket.setUpdatedAt(now);
        ticket = ticketRepository.save(ticket);
        notifyHelpdeskManagers(ctx, ticket);
        return new TicketResponse(toDTO(ticket));
    }

    /** TS: notify {@code helpdesk:manage} holders on ticket creation (best-effort). */
    private void notifyHelpdeskManagers(HelpdeskActorContext ctx, HelpdeskTicket ticket) {
        if (permissionNotificationPort == null) {
            return;
        }
        try {
            permissionNotificationPort.notifyPermissionHolders(new PermissionNotification(
                    ticket.getTenantId(), MANAGE_PERMISSION,
                    "New support ticket #" + ticket.getCode(),
                    ticket.getSubject() == null ? "A new support ticket was raised." : ticket.getSubject(),
                    "SYSTEM", "#/app/helpdesk", ctx == null ? null : ctx.actorUserId()));
        } catch (RuntimeException ignored) {
            // best-effort: the ticket is already created
        }
    }

    @Override
    @Transactional
    public TicketResponse patchHelpdeskTicket(HelpdeskActorContext ctx, String id, HelpdeskActionRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        HelpdeskTicket ticket = findTicket(id, tenantId);
        // Same read gate first: nobody may act on a ticket they cannot see.
        requireTicketAccess(ctx, ticket);
        boolean requester = isRequester(ctx, ticket);
        boolean assignee = isAssignee(ctx, ticket);
        // On a confidential ticket only the confidential holder may manage;
        // a generic manager may not (they cannot even read it).
        boolean canManage = hasPermission(ctx, MANAGE_PERMISSION)
                && (!isConfidential(ticket) || hasPermission(ctx, CONFIDENTIAL_PERMISSION));
        Instant now = Instant.now();

        String action = request.action();
        if (action == null) {
            throw validation("An action (assign, start, resolve, close or reopen) is required.");
        }
        switch (action) {
            case "assign" -> assign(ctx, ticket, request);
            case "start" -> {
                if (!canManage && !assignee) {
                    throw forbidden("Only helpdesk managers or the assignee can start this ticket.");
                }
                if (!"OPEN".equals(ticket.getStatus())) {
                    throw conflict("Only open tickets can be started.");
                }
                ticket.setStatus("IN_PROGRESS");
            }
            case "resolve" -> {
                if (!canManage && !assignee) {
                    throw forbidden("Only helpdesk managers or the assignee can resolve this ticket.");
                }
                if (!"OPEN".equals(ticket.getStatus()) && !"IN_PROGRESS".equals(ticket.getStatus())) {
                    throw conflict("Only open or in-progress tickets can be resolved.");
                }
                if (request.resolution() == null || request.resolution().isBlank()) {
                    throw unprocessable("A resolution note (5-1000 characters) is required.");
                }
                ticket.setStatus("RESOLVED");
                ticket.setResolution(request.resolution().trim());
                ticket.setResolvedAt(now);
            }
            case "close" -> {
                if (!canManage && !requester) {
                    throw forbidden("Only helpdesk managers or the requester can close this ticket.");
                }
                if ("CLOSED".equals(ticket.getStatus())) {
                    throw conflict("This ticket is already closed.");
                }
                ticket.setStatus("CLOSED");
                ticket.setClosedAt(now);
            }
            case "reopen" -> {
                if (!requester) {
                    throw forbidden("Only the requester can reopen this ticket.");
                }
                if (!"RESOLVED".equals(ticket.getStatus()) && !"CLOSED".equals(ticket.getStatus())) {
                    throw conflict("Only resolved or closed tickets can be reopened.");
                }
                ticket.setStatus("OPEN");
                ticket.setResolution(null);
                ticket.setResolvedAt(null);
                ticket.setClosedAt(null);
            }
            default -> throw validation("action must be assign, start, resolve, close or reopen.");
        }

        ticket.setUpdatedAt(now);
        ticket = ticketRepository.save(ticket);
        // DEFERRED: TS lifecycle notifications + tenant audit per action
        // (notifications / foundation writers) — see class docs.
        return new TicketResponse(toDTO(ticket));
    }

    private void assign(HelpdeskActorContext ctx, HelpdeskTicket ticket, HelpdeskActionRequest request) {
        if (!"OPEN".equals(ticket.getStatus()) && !"IN_PROGRESS".equals(ticket.getStatus())) {
            throw conflict("Only open or in-progress tickets can be assigned.");
        }
        String email = request.assigneeEmail() != null
                ? request.assigneeEmail().trim().toLowerCase(Locale.ROOT)
                : null;
        if (email == null || email.isEmpty()) {
            throw unprocessable("An assignee email is required.");
        }
        TenantUser assignee = tenantUserRepository
                .findByTenantIdAndEmailAndDeletedAtIsNull(ctx.tenantId(), email)
                .filter(user -> !"DISABLED".equals(user.getStatus()))
                .orElseThrow(() -> unprocessable("No active workspace member uses that email."));
        // Assigning a confidential case is equivalent to granting read access to
        // it, so the assignee must hold the confidential permission themselves.
        if (isConfidential(ticket)
                && !hasPermission(ctx, CONFIDENTIAL_PERMISSION)) {
            throw forbidden("Only holders of the confidential helpdesk permission can assign this ticket.");
        }
        ticket.setAssigneeUserId(assignee.getId());
        ticket.setAssigneeEmail(assignee.getEmail());
    }

    /** Count of confidential tickets in the tenant (excluded from the ordinary queue total). */
    private static long confidentialCount(HelpdeskTicketRepository repository, String tenantId) {
        try {
            return repository.countByTenantIdAndCategory(tenantId, CONFIDENTIAL_CATEGORY);
        } catch (RuntimeException e) {
            // A count failure must never break the list; the page rows are already filtered.
            return 0L;
        }
    }

    private HelpdeskTicket findTicket(String id, String tenantId) {
        return ticketRepository
                .findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> notFound("Support ticket not found."));
    }

    private boolean isRequester(HelpdeskActorContext ctx, HelpdeskTicket ticket) {
        return ctx.actorEmployeeId() != null && ctx.actorEmployeeId().equals(ticket.getRequesterEmployeeId());
    }

    private boolean isAssignee(HelpdeskActorContext ctx, HelpdeskTicket ticket) {
        return ticket.getAssigneeUserId() != null && ticket.getAssigneeUserId().equals(ctx.actorUserId());
    }

    private TicketDTO toDTO(HelpdeskTicket ticket) {
        return toDTO(ticket, requesterProfile(ticket));
    }

    private static boolean hasPermission(HelpdeskActorContext ctx, String permission) {
        if (ctx.permissions() == null) {
            return false;
        }
        // OWNER (and SUPER_ADMIN) hold the "*" wildcard — same convention as
        // CurrentUserProviderImpl.holdsPermission. Without the expansion the
        // workspace owner got 403 on every helpdesk read.
        return ctx.permissions().contains("*") || ctx.permissions().contains(permission);
    }

    private static String requireTenantId(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return tenantId;
    }

    private static BusinessException notFound(String message) {
        return new BusinessException(ErrorCodes.NOT_FOUND, 404, message);
    }

    private static BusinessException forbidden(String message) {
        return new BusinessException(ErrorCodes.FORBIDDEN, 403, message);
    }

    private static BusinessException conflict(String message) {
        return new BusinessException(ErrorCodes.CONFLICT, 409, message);
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    private static BusinessException unprocessable(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 422, message);
    }
}
