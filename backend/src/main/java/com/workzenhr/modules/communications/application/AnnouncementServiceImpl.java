package com.workzenhr.modules.communications.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.communications.domain.Announcement;
import com.workzenhr.modules.communications.domain.AnnouncementAck;
import com.workzenhr.modules.communications.infrastructure.AnnouncementAckRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import com.workzenhr.platform.tenant.BroadcastNotification;
import com.workzenhr.platform.tenant.BroadcastNotificationPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link AnnouncementService} — port of TS
 * {@code announcement.service.server.ts} (list / create / patch / delete /
 * ack).
 *
 * <p>Mirrored TS rules: visibility is tenant-scoped ALL audience, or
 * DEPARTMENT targeting the caller's own department (the repository query
 * carries the rule; {@code departmentId = null} for a caller without a
 * department simply matches no department row); list defaults page 1 /
 * pageSize 15, pinned-first then newest published (repository ordering);
 * create defaults audience ALL, priority NORMAL, pinned false, forces
 * {@code departmentId} to null unless the audience is DEPARTMENT (which
 * requires one), stores {@code expiresAt} verbatim as the YYYY-MM-DD string
 * TS stores (TS does not filter expired announcements out of the list, and
 * neither does this port); patch/delete are author-or-{@code announcements:write};
 * ack is idempotent — an existing ack is returned as-is (fresh count, no new
 * row, no audit in TS either) and only a member who can see the announcement
 * may ack.
 *
 * <p>Deferred (cross-module, documented — never faked): publisher display
 * names (employees module — {@code publishedByName} falls back to the
 * publisher email exactly as the TS lookup-miss fallback does), the
 * department-existence check (employees module) and the create fan-out
 * notifications (notifications module — {@code notified} stays 0 until that
 * contract lands) and tenant audits (foundation writer).
 */
@Service
@Transactional(readOnly = true)
public class AnnouncementServiceImpl implements AnnouncementService {

    private static final String WRITE_PERMISSION = "announcements:write";

    private final AnnouncementRepository announcementRepository;
    private final AnnouncementAckRepository ackRepository;
    private final BroadcastNotificationPort broadcastNotificationPort; // null = fan-out disabled (unit tests)

    @Autowired
    public AnnouncementServiceImpl(AnnouncementRepository announcementRepository,
                                   AnnouncementAckRepository ackRepository,
                                   BroadcastNotificationPort broadcastNotificationPort) {
        this.announcementRepository = announcementRepository;
        this.ackRepository = ackRepository;
        this.broadcastNotificationPort = broadcastNotificationPort;
    }

    /** Testing/legacy constructor: fan-out disabled. */
    public AnnouncementServiceImpl(AnnouncementRepository announcementRepository,
                                   AnnouncementAckRepository ackRepository) {
        this(announcementRepository, ackRepository, null);
    }

    @Override
    public AnnouncementListResponse listAnnouncements(AnnouncementActorContext ctx, Integer page, Integer pageSize) {
        String tenantId = requireTenantId(ctx.tenantId());
        int resolvedPage = page != null ? page : 1;
        int resolvedPageSize = pageSize != null ? pageSize : 15;
        if (resolvedPage < 1) {
            throw validation("page must be at least 1.");
        }
        if (resolvedPageSize < 1 || resolvedPageSize > 100) {
            throw validation("pageSize must be between 1 and 100.");
        }

        Page<Announcement> result = announcementRepository.findVisibleAnnouncements(
                tenantId, ctx.actorDepartmentId(), PageRequest.of(resolvedPage - 1, resolvedPageSize));

        List<String> ids = result.getContent().stream().map(Announcement::getId).toList();
        Map<String, Long> ackCountById = new HashMap<>();
        Set<String> ackedByMe = new HashSet<>();
        if (!ids.isEmpty()) {
            for (AnnouncementAck ack : ackRepository.findByTenantIdAndAnnouncementIdIn(tenantId, ids)) {
                ackCountById.merge(ack.getAnnouncementId(), 1L, Long::sum);
                if (ack.getUserId() != null && ack.getUserId().equals(ctx.actorUserId())) {
                    ackedByMe.add(ack.getAnnouncementId());
                }
            }
        }

        List<AnnouncementDTO> rows = result.getContent().stream()
                .map(announcement -> toDTO(
                        announcement,
                        ackCountById.getOrDefault(announcement.getId(), 0L),
                        ackedByMe.contains(announcement.getId())))
                .toList();
        return new AnnouncementListResponse(rows, result.getTotalElements(), resolvedPage, resolvedPageSize);
    }

    @Override
    @Transactional
    public AnnouncementCreateResponse createAnnouncement(AnnouncementActorContext ctx, CreateAnnouncementRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        String audience = request.audience() != null ? request.audience() : "ALL";
        if ("DEPARTMENT".equals(audience)
                && (request.departmentId() == null || request.departmentId().isBlank())) {
            throw validation("departmentId is required for a DEPARTMENT announcement.");
        }
        if (request.expiresAt() != null && !request.expiresAt().matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw validation("expiresAt must be a YYYY-MM-DD date.");
        }

        Instant now = Instant.now();
        Announcement announcement = new Announcement();
        announcement.setTenantId(tenantId);
        announcement.setTitle(request.title() != null ? request.title().trim() : null);
        announcement.setBody(request.body() != null ? request.body().trim() : null);
        announcement.setAudience(audience);
        announcement.setDepartmentId("DEPARTMENT".equals(audience) ? request.departmentId() : null);
        announcement.setPriority(request.priority() != null ? request.priority() : "NORMAL");
        announcement.setPinned(Boolean.TRUE.equals(request.pinned()));
        announcement.setPublishedBy(ctx.actorEmail());
        announcement.setPublishedAt(now);
        announcement.setExpiresAt(request.expiresAt());
        announcement.setCreatedAt(now);
        announcement.setUpdatedAt(now);
        announcement = announcementRepository.save(announcement);

        long notified = notifyAudience(ctx, announcement, audience);
        return new AnnouncementCreateResponse(toDTO(announcement, 0L, false), notified);
    }

    /**
     * TS fan-out: ALL-audience announcements reach every ACTIVE login except
     * the publisher. DEPARTMENT audience needs a user-to-department link that
     * is not reachable from this module (employee/department data is
     * employees-owned), so those are reported honestly as 0 recipients rather
     * than broadcast to everyone.
     */
    private long notifyAudience(AnnouncementActorContext ctx, Announcement announcement, String audience) {
        if (broadcastNotificationPort == null || !"ALL".equals(audience)) {
            return 0L;
        }
        try {
            return broadcastNotificationPort.notifyActiveUsers(new BroadcastNotification(
                    announcement.getTenantId(), announcement.getTitle(), announcement.getBody(),
                    "SYSTEM", "#/app/announcements", ctx.actorUserId()));
        } catch (RuntimeException ignored) {
            return 0L;
        }
    }

    @Override
    @Transactional
    public AnnouncementPatchResponse patchAnnouncement(AnnouncementActorContext ctx, String id, PatchAnnouncementRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireAuthorOrWrite(ctx, announcement, "edit");

        if (request.pinned() == null) {
            return new AnnouncementPatchResponse(toDTOForActor(announcement, ctx.actorUserId()));
        }
        announcement.setPinned(request.pinned());
        announcement.setUpdatedAt(Instant.now());
        announcement = announcementRepository.save(announcement);
        return new AnnouncementPatchResponse(toDTOForActor(announcement, ctx.actorUserId()));
    }

    @Override
    @Transactional
    public DeleteResponse deleteAnnouncement(AnnouncementActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireAuthorOrWrite(ctx, announcement, "delete");

        Instant now = Instant.now();
        announcement.setDeletedAt(now);
        announcement.setUpdatedAt(now);
        announcementRepository.save(announcement);
        return new DeleteResponse(true);
    }

    @Override
    @Transactional
    public AckResponse ackAnnouncement(AnnouncementActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);

        // Same visibility rule as the list route (TS).
        boolean visible = "ALL".equals(announcement.getAudience())
                || ("DEPARTMENT".equals(announcement.getAudience())
                        && announcement.getDepartmentId() != null
                        && announcement.getDepartmentId().equals(ctx.actorDepartmentId()));
        if (!visible) {
            throw forbidden("You cannot acknowledge an announcement that is not visible to you.");
        }
        if (ctx.actorUserId() == null || ctx.actorUserId().isBlank()) {
            throw validation("actorUserId is required.");
        }

        // Idempotent (TS upsert with empty update): an existing ack is
        // returned as the fresh count without writing a second row.
        if (!ackRepository.existsByAnnouncementIdAndUserId(announcement.getId(), ctx.actorUserId())) {
            AnnouncementAck ack = new AnnouncementAck();
            ack.setTenantId(tenantId);
            ack.setAnnouncementId(announcement.getId());
            ack.setUserId(ctx.actorUserId());
            ack.setCreatedAt(Instant.now());
            ackRepository.save(ack);
        }
        return new AckResponse(ackRepository.countByAnnouncementId(announcement.getId()));
    }

    private Announcement findVisible(AnnouncementActorContext ctx, String tenantId, String id) {
        return announcementRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> notFound("Announcement not found."));
    }

    private void requireAuthorOrWrite(AnnouncementActorContext ctx, Announcement announcement, String verb) {
        boolean isAuthor = announcement.getPublishedBy() != null
                && announcement.getPublishedBy().equals(ctx.actorEmail());
        boolean canWrite = ctx.permissions() != null && ctx.permissions().contains(WRITE_PERMISSION);
        if (!isAuthor && !canWrite) {
            throw forbidden("Only the author or an announcements manager can " + verb + " this.");
        }
    }

    private AnnouncementDTO toDTOForActor(Announcement announcement, String actorUserId) {
        long ackCount = announcement.getId() != null
                ? ackRepository.countByAnnouncementId(announcement.getId())
                : 0L;
        boolean ackedByMe = announcement.getId() != null
                && actorUserId != null
                && ackRepository.existsByAnnouncementIdAndUserId(announcement.getId(), actorUserId);
        return toDTO(announcement, ackCount, ackedByMe);
    }

    private AnnouncementDTO toDTO(Announcement announcement, long ackCount, boolean ackedByMe) {
        return new AnnouncementDTO(
                announcement.getId(),
                announcement.getTitle(),
                announcement.getBody(),
                announcement.getAudience(),
                announcement.getDepartmentId(),
                announcement.getPriority(),
                announcement.isPinned(),
                announcement.getPublishedBy(),
                // TS falls back to the publisher email when the employees
                // name join misses; that join is deferred (see class docs).
                announcement.getPublishedBy(),
                announcement.getPublishedAt(),
                announcement.getExpiresAt(),
                ackCount,
                ackedByMe);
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

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }
}
