package com.workzenhr.modules.communications.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.communications.domain.Announcement;
import com.workzenhr.modules.communications.domain.AnnouncementAck;
import com.workzenhr.modules.communications.domain.AnnouncementAttachment;
import com.workzenhr.modules.communications.domain.AnnouncementComment;
import com.workzenhr.modules.communications.domain.AnnouncementReaction;
import com.workzenhr.modules.communications.domain.AnnouncementRead;
import com.workzenhr.modules.communications.domain.AudienceTarget;
import com.workzenhr.modules.communications.infrastructure.AnnouncementAckRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementAttachmentRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementCommentRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementReactionRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementReadRepository;
import com.workzenhr.modules.communications.infrastructure.AnnouncementRepository;
import com.workzenhr.modules.communications.infrastructure.AudienceTargetRepository;
import com.workzenhr.platform.tenant.BroadcastNotification;
import com.workzenhr.platform.tenant.BroadcastNotificationPort;
import com.workzenhr.platform.tenant.ObjectStoragePort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link AnnouncementService} - port of TS
 * {@code announcement.service.server.ts} extended with the engagement-depth
 * surface (issue #117).
 *
 * <p>Mirrored rules: visibility is tenant-scoped ALL audience, DEPARTMENT
 * targeting the caller's own department, or CUSTOM matching one of the
 * caller's org dimensions (department / location / designation); list
 * defaults page 1 / pageSize 15, pinned-first then newest published;
 * future-scheduled rows stay out of the feed; create defaults audience ALL,
 * priority NORMAL, pinned false; patch/delete are author-or-write; ack and
 * read are idempotent and only for members who can see the announcement.
 *
 * <p>Deferred (cross-module, documented - never faked): publisher display
 * names and department-existence checks (employees module; the publisher
 * email is the honest fallback), create fan-out for DEPARTMENT/CUSTOM
 * audiences (the directory has no user-to-audience mapping yet; ALL is wired
 * through {@link BroadcastNotificationPort}), notification fan-out for
 * scheduled announcements (a worker publish step is a follow-up), and tenant
 * audits (foundation writer).
 */
@Service
@Transactional(readOnly = true)
public class AnnouncementServiceImpl implements AnnouncementService {

    private static final String WRITE_PERMISSION = "announcements:write";
    private static final int MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024;
    private static final Set<String> REACTION_EMOJIS = Set.of("\uD83D\uDC4D", "\uD83C\uDF89", "\u2764\uFE0F");

    private final AnnouncementRepository announcementRepository;
    private final AnnouncementAckRepository ackRepository;
    private final BroadcastNotificationPort broadcastNotificationPort; // null = fan-out disabled (unit tests)

    // Engagement-depth collaborators. Optional so the legacy constructor keeps
    // working in unit tests that only exercise the original announcement rules.
    private AnnouncementReadRepository readRepository;
    private AnnouncementAttachmentRepository attachmentRepository;
    private AnnouncementCommentRepository commentRepository;
    private AnnouncementReactionRepository reactionRepository;
    private AudienceTargetRepository audienceTargetRepository;
    private ObjectStoragePort objectStorage;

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

    @Autowired(required = false)
    public void setReadRepository(AnnouncementReadRepository readRepository) {
        this.readRepository = readRepository;
    }

    @Autowired(required = false)
    public void setAttachmentRepository(AnnouncementAttachmentRepository attachmentRepository) {
        this.attachmentRepository = attachmentRepository;
    }

    @Autowired(required = false)
    public void setCommentRepository(AnnouncementCommentRepository commentRepository) {
        this.commentRepository = commentRepository;
    }

    @Autowired(required = false)
    public void setReactionRepository(AnnouncementReactionRepository reactionRepository) {
        this.reactionRepository = reactionRepository;
    }

    @Autowired(required = false)
    public void setAudienceTargetRepository(AudienceTargetRepository audienceTargetRepository) {
        this.audienceTargetRepository = audienceTargetRepository;
    }

    @Autowired(required = false)
    public void setObjectStorage(ObjectStoragePort objectStorage) {
        this.objectStorage = objectStorage;
    }

    // ------------------------------------------------------------------ feed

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
                tenantId, ctx.actorDepartmentId(), ctx.actorLocationId(), ctx.actorDesignationId(),
                Instant.now(), PageRequest.of(resolvedPage - 1, resolvedPageSize));

        List<String> ids = result.getContent().stream().map(Announcement::getId).toList();
        Map<String, Long> ackCountById = new HashMap<>();
        Map<String, Long> readCountById = new HashMap<>();
        Set<String> ackedByMe = new HashSet<>();
        Set<String> readByMe = new HashSet<>();
        Map<String, List<AnnouncementAttachmentDTO>> attachmentsById = new HashMap<>();
        Map<String, Long> commentCountById = new HashMap<>();
        Map<String, List<AnnouncementReactionDTO>> reactionsById = new HashMap<>();
        Map<String, List<AudienceTargetDTO>> targetsById = new HashMap<>();
        if (!ids.isEmpty()) {
            for (AnnouncementAck ack : ackRepository.findByTenantIdAndAnnouncementIdIn(tenantId, ids)) {
                ackCountById.merge(ack.getAnnouncementId(), 1L, Long::sum);
                if (ack.getUserId() != null && ack.getUserId().equals(ctx.actorUserId())) {
                    ackedByMe.add(ack.getAnnouncementId());
                }
            }
            if (readRepository != null) {
                for (AnnouncementRead read : readRepository.findByTenantIdAndAnnouncementIdIn(tenantId, ids)) {
                    readCountById.merge(read.getAnnouncementId(), 1L, Long::sum);
                    if (read.getUserId() != null && read.getUserId().equals(ctx.actorUserId())) {
                        readByMe.add(read.getAnnouncementId());
                    }
                }
            }
            if (attachmentRepository != null) {
                for (AnnouncementAttachment attachment :
                        attachmentRepository.findByTenantIdAndAnnouncementIdInOrderByCreatedAtAsc(tenantId, ids)) {
                    attachmentsById.computeIfAbsent(attachment.getAnnouncementId(), key -> new ArrayList<>())
                            .add(toAttachmentDTO(attachment));
                }
            }
            if (commentRepository != null) {
                for (Object[] row : commentRepository.countByAnnouncementIds(tenantId, ids)) {
                    if (row != null && row.length >= 2 && row[0] != null && row[1] instanceof Number count) {
                        commentCountById.put(String.valueOf(row[0]), count.longValue());
                    }
                }
            }
            if (reactionRepository != null) {
                Map<String, List<AnnouncementReaction>> reactionsByAnnouncement = new LinkedHashMap<>();
                for (AnnouncementReaction reaction :
                        reactionRepository.findByTenantIdAndAnnouncementIdIn(tenantId, ids)) {
                    reactionsByAnnouncement
                            .computeIfAbsent(reaction.getAnnouncementId(), key -> new ArrayList<>())
                            .add(reaction);
                }
                reactionsByAnnouncement.forEach((announcementId, rows) ->
                        reactionsById.put(announcementId, summarize(rows, ctx.actorUserId())));
            }
            if (audienceTargetRepository != null) {
                for (AudienceTarget target : audienceTargetRepository
                        .findByTenantIdAndOwnerTypeAndOwnerIdInOrderByCreatedAtAsc(
                                tenantId, AudienceTarget.OWNER_ANNOUNCEMENT, ids)) {
                    targetsById.computeIfAbsent(target.getOwnerId(), key -> new ArrayList<>())
                            .add(new AudienceTargetDTO(target.getTargetType(), target.getTargetId()));
                }
            }
        }

        List<AnnouncementDTO> rows = result.getContent().stream()
                .map(announcement -> new AnnouncementDTO(
                        announcement.getId(),
                        announcement.getTitle(),
                        announcement.getBody(),
                        announcement.getAudience(),
                        announcement.getDepartmentId(),
                        announcement.getPriority(),
                        announcement.isPinned(),
                        announcement.getPublishedBy(),
                        announcement.getPublishedBy(),
                        announcement.getPublishedAt(),
                        announcement.getExpiresAt(),
                        ackCountById.getOrDefault(announcement.getId(), 0L),
                        ackedByMe.contains(announcement.getId()),
                        announcement.getScheduledAt(),
                        readCountById.getOrDefault(announcement.getId(), 0L),
                        readByMe.contains(announcement.getId()),
                        attachmentsById.getOrDefault(announcement.getId(), List.of()),
                        commentCountById.getOrDefault(announcement.getId(), 0L),
                        reactionsById.getOrDefault(announcement.getId(), List.of()),
                        targetsById.getOrDefault(announcement.getId(), List.of())))
                .toList();
        return new AnnouncementListResponse(rows, result.getTotalElements(), resolvedPage, resolvedPageSize);
    }

    // ---------------------------------------------------------------- create

    @Override
    @Transactional
    public AnnouncementCreateResponse createAnnouncement(AnnouncementActorContext ctx, CreateAnnouncementRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        String audience = request.audience() != null ? request.audience() : "ALL";
        if ("DEPARTMENT".equals(audience)
                && (request.departmentId() == null || request.departmentId().isBlank())) {
            throw validation("departmentId is required for a DEPARTMENT announcement.");
        }
        List<AudienceTargetInput> targets = AudienceTargets.normalize(request.audienceTargets());
        if ("CUSTOM".equals(audience) && targets.isEmpty()) {
            throw validation("At least one audience target is required for a CUSTOM announcement.");
        }
        if (!"CUSTOM".equals(audience)) {
            targets = List.of();
        }
        if (request.expiresAt() != null && !request.expiresAt().matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw validation("expiresAt must be a YYYY-MM-DD date.");
        }
        Instant now = Instant.now();
        Instant scheduledAt = request.scheduledAt();
        if (scheduledAt != null && !scheduledAt.isAfter(now)) {
            throw validation("scheduledAt must be in the future.");
        }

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
        announcement.setScheduledAt(scheduledAt);
        announcement.setCreatedAt(now);
        announcement.setUpdatedAt(now);
        announcement = announcementRepository.save(announcement);

        if (!targets.isEmpty()) {
            if (audienceTargetRepository == null) {
                throw validation("Custom audiences are not available in this deployment.");
            }
            AudienceTargets.replace(tenantId, AudienceTarget.OWNER_ANNOUNCEMENT, announcement.getId(),
                    targets, audienceTargetRepository);
        }

        // Scheduled posts are not delivered yet: the publish worker is a
        // follow-up, so fan-out happens only for immediate announcements.
        long notified = scheduledAt == null ? notifyAudience(ctx, announcement, audience) : 0L;
        return new AnnouncementCreateResponse(
                toDTOForActor(announcement, ctx.actorUserId()), notified);
    }

    /**
     * TS fan-out: ALL-audience announcements reach every ACTIVE login except
     * the publisher. DEPARTMENT/CUSTOM audiences need a user-to-audience link
     * that is not reachable from this module, so those are reported honestly
     * as 0 recipients rather than broadcast to everyone.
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

    // ----------------------------------------------------------------- patch

    @Override
    @Transactional
    public AnnouncementPatchResponse patchAnnouncement(AnnouncementActorContext ctx, String id, PatchAnnouncementRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireAuthorOrWrite(ctx, announcement, "edit");

        boolean changed = false;
        if (request.pinned() != null) {
            announcement.setPinned(request.pinned());
            changed = true;
        }
        if (request.scheduledAt() != null) {
            if (!request.scheduledAt().isAfter(Instant.now())) {
                throw validation("scheduledAt must be in the future.");
            }
            announcement.setScheduledAt(request.scheduledAt());
            changed = true;
        }
        if (request.audienceTargets() != null) {
            List<AudienceTargetInput> targets = AudienceTargets.normalize(request.audienceTargets());
            if (audienceTargetRepository == null) {
                throw validation("Custom audiences are not available in this deployment.");
            }
            AudienceTargets.replace(tenantId, AudienceTarget.OWNER_ANNOUNCEMENT, announcement.getId(),
                    targets, audienceTargetRepository);
            if (!targets.isEmpty()) {
                announcement.setAudience("CUSTOM");
                announcement.setDepartmentId(null);
            } else if ("CUSTOM".equals(announcement.getAudience())) {
                announcement.setAudience("ALL");
            }
            changed = true;
        }
        if (changed) {
            announcement.setUpdatedAt(Instant.now());
            announcement = announcementRepository.save(announcement);
        }
        return new AnnouncementPatchResponse(toDTOForActor(announcement, ctx.actorUserId()));
    }

    // ---------------------------------------------------------------- delete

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

    // ------------------------------------------------------------ ack / read

    @Override
    @Transactional
    public AckResponse ackAnnouncement(AnnouncementActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireCanSee(ctx, announcement);
        if (ctx.actorUserId() == null || ctx.actorUserId().isBlank()) {
            throw validation("actorUserId is required.");
        }

        // An acknowledgement implies the announcement was read.
        recordRead(tenantId, announcement.getId(), ctx.actorUserId());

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

    @Override
    @Transactional
    public ReadResponse markRead(AnnouncementActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireCanSee(ctx, announcement);
        if (ctx.actorUserId() == null || ctx.actorUserId().isBlank()) {
            throw validation("actorUserId is required.");
        }
        recordRead(tenantId, announcement.getId(), ctx.actorUserId());
        long readCount = readRepository == null ? 0L : readRepository.countByAnnouncementId(announcement.getId());
        return new ReadResponse(readCount);
    }

    /** Idempotent read receipt; silently skipped when the repository is absent (legacy wiring). */
    private void recordRead(String tenantId, String announcementId, String userId) {
        if (readRepository == null) {
            return;
        }
        if (!readRepository.existsByAnnouncementIdAndUserId(announcementId, userId)) {
            AnnouncementRead read = new AnnouncementRead();
            read.setTenantId(tenantId);
            read.setAnnouncementId(announcementId);
            read.setUserId(userId);
            read.setCreatedAt(Instant.now());
            readRepository.save(read);
        }
    }

    // ----------------------------------------------------------- attachments

    @Override
    @Transactional
    public AnnouncementAttachmentDTO addAttachment(AnnouncementActorContext ctx, String id,
                                                   String fileName, String contentType, byte[] content) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireAuthorOrWrite(ctx, announcement, "attach files to");
        if (objectStorage == null || attachmentRepository == null) {
            throw new BusinessException("STORAGE_UNAVAILABLE", 503,
                    "File storage is not available in this deployment.");
        }
        if (fileName == null || fileName.isBlank()) {
            throw validation("A file name is required.");
        }
        if (content == null || content.length == 0) {
            throw validation("The file is empty.");
        }
        if (content.length > MAX_ATTACHMENT_BYTES) {
            throw new BusinessException(ErrorCodes.PAYLOAD_TOO_LARGE, 413,
                    "Attachments are limited to 5 MB.");
        }
        String safeName = fileName.trim();
        if (safeName.length() > 255) {
            safeName = safeName.substring(safeName.length() - 255);
        }
        String resolvedType = contentType == null || contentType.isBlank()
                ? "application/octet-stream" : contentType;

        String storageKey = objectStorage.generateKey(tenantId, safeName);
        objectStorage.put(storageKey, content, resolvedType);

        AnnouncementAttachment attachment = new AnnouncementAttachment();
        attachment.setTenantId(tenantId);
        attachment.setAnnouncementId(announcement.getId());
        attachment.setFileName(safeName);
        attachment.setContentType(resolvedType);
        attachment.setSizeBytes(content.length);
        attachment.setStorageKey(storageKey);
        attachment.setCreatedAt(Instant.now());
        return toAttachmentDTO(attachmentRepository.save(attachment));
    }

    @Override
    public AnnouncementAttachmentDownload downloadAttachment(AnnouncementActorContext ctx, String id, String attachmentId) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireCanSee(ctx, announcement);
        if (objectStorage == null || attachmentRepository == null) {
            throw new BusinessException("STORAGE_UNAVAILABLE", 503,
                    "File storage is not available in this deployment.");
        }
        AnnouncementAttachment attachment = attachmentRepository
                .findByIdAndTenantIdAndAnnouncementId(attachmentId, tenantId, announcement.getId())
                .orElseThrow(() -> notFound("Attachment not found."));
        byte[] bytes = objectStorage.get(attachment.getStorageKey());
        return new AnnouncementAttachmentDownload(bytes, attachment.getFileName(), attachment.getContentType());
    }

    @Override
    @Transactional
    public DeleteResponse deleteAttachment(AnnouncementActorContext ctx, String id, String attachmentId) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireAuthorOrWrite(ctx, announcement, "remove attachments from");
        if (attachmentRepository == null) {
            throw notFound("Attachment not found.");
        }
        AnnouncementAttachment attachment = attachmentRepository
                .findByIdAndTenantIdAndAnnouncementId(attachmentId, tenantId, announcement.getId())
                .orElseThrow(() -> notFound("Attachment not found."));
        if (objectStorage != null) {
            objectStorage.delete(attachment.getStorageKey());
        }
        attachmentRepository.delete(attachment);
        return new DeleteResponse(true);
    }

    // -------------------------------------------------------------- comments

    @Override
    public AnnouncementCommentListResponse listComments(AnnouncementActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireCanSee(ctx, announcement);
        if (commentRepository == null) {
            return new AnnouncementCommentListResponse(List.of());
        }
        boolean moderator = canManage(ctx, announcement);
        List<AnnouncementCommentDTO> comments = commentRepository
                .findByTenantIdAndAnnouncementIdOrderByCreatedAtAsc(tenantId, announcement.getId()).stream()
                .filter(comment -> moderator || !comment.isHidden())
                .map(comment -> toCommentDTO(comment, ctx.actorEmail()))
                .toList();
        return new AnnouncementCommentListResponse(comments);
    }

    @Override
    @Transactional
    public AnnouncementCommentDTO addComment(AnnouncementActorContext ctx, String id,
                                             CreateAnnouncementCommentRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireCanSee(ctx, announcement);
        if (commentRepository == null) {
            throw validation("Comments are not available in this deployment.");
        }
        String body = request == null || request.body() == null ? "" : request.body().trim();
        if (body.isEmpty() || body.length() > 2000) {
            throw validation("Comment must be between 1 and 2000 characters.");
        }
        Instant now = Instant.now();
        AnnouncementComment comment = new AnnouncementComment();
        comment.setTenantId(tenantId);
        comment.setAnnouncementId(announcement.getId());
        comment.setAuthorEmail(ctx.actorEmail());
        comment.setBody(body);
        comment.setHidden(false);
        comment.setCreatedAt(now);
        comment.setUpdatedAt(now);
        return toCommentDTO(commentRepository.save(comment), ctx.actorEmail());
    }

    @Override
    @Transactional
    public AnnouncementCommentDTO moderateComment(AnnouncementActorContext ctx, String id, String commentId,
                                                  ModerateCommentRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireCanSee(ctx, announcement);
        if (commentRepository == null) {
            throw notFound("Comment not found.");
        }
        AnnouncementComment comment = commentRepository
                .findByIdAndTenantIdAndAnnouncementId(commentId, tenantId, announcement.getId())
                .orElseThrow(() -> notFound("Comment not found."));
        boolean isAuthor = comment.getAuthorEmail() != null && comment.getAuthorEmail().equals(ctx.actorEmail());
        if (!isAuthor && !canManage(ctx, announcement)) {
            throw forbidden("Only the comment author or an announcements manager can moderate this.");
        }
        if (request == null || request.hidden() == null) {
            throw validation("hidden is required.");
        }
        comment.setHidden(request.hidden());
        comment.setUpdatedAt(Instant.now());
        return toCommentDTO(commentRepository.save(comment), ctx.actorEmail());
    }

    // ------------------------------------------------------------- reactions

    @Override
    @Transactional
    public ReactionSummaryResponse toggleReaction(AnnouncementActorContext ctx, String id, ToggleReactionRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        Announcement announcement = findVisible(ctx, tenantId, id);
        requireCanSee(ctx, announcement);
        if (ctx.actorUserId() == null || ctx.actorUserId().isBlank()) {
            throw validation("actorUserId is required.");
        }
        if (reactionRepository == null) {
            throw validation("Reactions are not available in this deployment.");
        }
        String emoji = request == null || request.emoji() == null ? "" : request.emoji().trim();
        if (emoji.isEmpty() || emoji.length() > 16) {
            throw validation("A single emoji is required.");
        }
        if (!REACTION_EMOJIS.contains(emoji)) {
            throw validation("Unsupported reaction emoji.");
        }
        reactionRepository.findByAnnouncementIdAndUserIdAndEmoji(announcement.getId(), ctx.actorUserId(), emoji)
                .ifPresentOrElse(reactionRepository::delete, () -> {
                    AnnouncementReaction reaction = new AnnouncementReaction();
                    reaction.setTenantId(tenantId);
                    reaction.setAnnouncementId(announcement.getId());
                    reaction.setUserId(ctx.actorUserId());
                    reaction.setEmoji(emoji);
                    reaction.setCreatedAt(Instant.now());
                    reactionRepository.save(reaction);
                });
        return new ReactionSummaryResponse(summarize(
                reactionRepository.findByTenantIdAndAnnouncementId(tenantId, announcement.getId()),
                ctx.actorUserId()));
    }

    // --------------------------------------------------------------- helpers

    private Announcement findVisible(AnnouncementActorContext ctx, String tenantId, String id) {
        return announcementRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> notFound("Announcement not found."));
    }

    private boolean canSee(AnnouncementActorContext ctx, Announcement announcement) {
        if ("ALL".equals(announcement.getAudience())) {
            return true;
        }
        if ("DEPARTMENT".equals(announcement.getAudience())) {
            return announcement.getDepartmentId() != null
                    && announcement.getDepartmentId().equals(ctx.actorDepartmentId());
        }
        if ("CUSTOM".equals(announcement.getAudience()) && audienceTargetRepository != null) {
            return AudienceTargets.matches(
                    audienceTargetRepository.findByTenantIdAndOwnerTypeAndOwnerIdOrderByCreatedAtAsc(
                            announcement.getTenantId(), AudienceTarget.OWNER_ANNOUNCEMENT, announcement.getId()),
                    ctx.actorDepartmentId(), ctx.actorLocationId(), ctx.actorDesignationId());
        }
        return false;
    }

    private void requireCanSee(AnnouncementActorContext ctx, Announcement announcement) {
        if (!canSee(ctx, announcement)) {
            throw forbidden("You cannot access an announcement that is not visible to you.");
        }
    }

    private boolean canManage(AnnouncementActorContext ctx, Announcement announcement) {
        boolean isAuthor = announcement.getPublishedBy() != null
                && announcement.getPublishedBy().equals(ctx.actorEmail());
        boolean canWrite = ctx.permissions() != null && ctx.permissions().contains(WRITE_PERMISSION);
        return isAuthor || canWrite;
    }

    private void requireAuthorOrWrite(AnnouncementActorContext ctx, Announcement announcement, String verb) {
        if (!canManage(ctx, announcement)) {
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
        long readCount = 0L;
        boolean readByMe = false;
        List<AnnouncementAttachmentDTO> attachments = List.of();
        long commentCount = 0L;
        List<AnnouncementReactionDTO> reactions = List.of();
        List<AudienceTargetDTO> targets = List.of();
        if (announcement.getId() != null) {
            if (readRepository != null) {
                readCount = readRepository.countByAnnouncementId(announcement.getId());
                readByMe = actorUserId != null
                        && readRepository.existsByAnnouncementIdAndUserId(announcement.getId(), actorUserId);
            }
            if (attachmentRepository != null) {
                attachments = attachmentRepository
                        .findByTenantIdAndAnnouncementIdOrderByCreatedAtAsc(
                                announcement.getTenantId(), announcement.getId()).stream()
                        .map(this::toAttachmentDTO)
                        .toList();
            }
            if (commentRepository != null) {
                commentCount = commentRepository.countByTenantIdAndAnnouncementId(
                        announcement.getTenantId(), announcement.getId());
            }
            if (reactionRepository != null) {
                reactions = summarize(reactionRepository.findByTenantIdAndAnnouncementId(
                        announcement.getTenantId(), announcement.getId()), actorUserId);
            }
            if (audienceTargetRepository != null) {
                targets = AudienceTargets.toDTOs(
                        audienceTargetRepository.findByTenantIdAndOwnerTypeAndOwnerIdOrderByCreatedAtAsc(
                                announcement.getTenantId(), AudienceTarget.OWNER_ANNOUNCEMENT, announcement.getId()));
            }
        }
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
                ackedByMe,
                announcement.getScheduledAt(),
                readCount,
                readByMe,
                attachments,
                commentCount,
                reactions,
                targets);
    }

    private AnnouncementAttachmentDTO toAttachmentDTO(AnnouncementAttachment attachment) {
        return new AnnouncementAttachmentDTO(
                attachment.getId(), attachment.getFileName(), attachment.getContentType(), attachment.getSizeBytes());
    }

    private AnnouncementCommentDTO toCommentDTO(AnnouncementComment comment, String actorEmail) {
        return new AnnouncementCommentDTO(
                comment.getId(),
                comment.getAnnouncementId(),
                comment.getAuthorEmail(),
                comment.getBody(),
                comment.isHidden(),
                comment.getAuthorEmail() != null && comment.getAuthorEmail().equals(actorEmail),
                comment.getCreatedAt());
    }

    /** Group reaction rows by emoji, preserving first-seen order. */
    private List<AnnouncementReactionDTO> summarize(List<AnnouncementReaction> rows, String actorUserId) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<String, Long> counts = new LinkedHashMap<>();
        Map<String, Boolean> mine = new HashMap<>();
        for (AnnouncementReaction reaction : rows) {
            if (reaction == null || reaction.getEmoji() == null) {
                continue;
            }
            counts.merge(reaction.getEmoji(), 1L, Long::sum);
            if (actorUserId != null && actorUserId.equals(reaction.getUserId())) {
                mine.put(reaction.getEmoji(), true);
            }
        }
        List<AnnouncementReactionDTO> result = new ArrayList<>(counts.size());
        counts.forEach((emoji, count) ->
                result.add(new AnnouncementReactionDTO(emoji, count, mine.getOrDefault(emoji, false))));
        return result;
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
