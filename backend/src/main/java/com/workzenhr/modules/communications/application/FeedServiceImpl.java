package com.workzenhr.modules.communications.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.communications.domain.EngagementSetting;
import com.workzenhr.modules.communications.domain.FeedPost;
import com.workzenhr.modules.communications.domain.FeedPostReaction;
import com.workzenhr.modules.communications.infrastructure.EngagementSettingRepository;
import com.workzenhr.modules.communications.infrastructure.FeedPostReactionRepository;
import com.workzenhr.modules.communications.infrastructure.FeedPostRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link FeedService} (issue #117).
 *
 * <p>The feed is tenant-scoped by construction: every post and reaction query
 * carries the caller's tenant id and RLS backs it at the database layer.
 * Pinned announcements come from the existing {@link AnnouncementService} so
 * audience visibility (ALL / DEPARTMENT / CUSTOM) is never duplicated here.
 * Greeting cards are derived from live employee dates through the platform
 * {@link EmployeeDirectoryPort} and can be switched off per tenant in
 * {@code engagement_settings}; the default is on.
 */
@Service
@Transactional(readOnly = true)
public class FeedServiceImpl implements FeedService {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;
    private static final int GREETING_WINDOW_DAYS = 14;
    private static final int MAX_GREETINGS = 12;
    private static final int MAX_PINNED = 5;
    private static final Set<String> REACTION_EMOJIS = Set.of("\uD83D\uDC4D", "\uD83C\uDF89", "\u2764\uFE0F");
    private static final String WRITE_PERMISSION = "announcements:write";

    private final FeedPostRepository postRepository;
    private final FeedPostReactionRepository reactionRepository;
    private final EngagementSettingRepository settingRepository;
    private final AnnouncementService announcementService;
    private EmployeeDirectoryPort employeeDirectory;

    public FeedServiceImpl(FeedPostRepository postRepository,
                           FeedPostReactionRepository reactionRepository,
                           EngagementSettingRepository settingRepository,
                           AnnouncementService announcementService) {
        this.postRepository = postRepository;
        this.reactionRepository = reactionRepository;
        this.settingRepository = settingRepository;
        this.announcementService = announcementService;
    }

    @Autowired(required = false)
    public void setEmployeeDirectory(EmployeeDirectoryPort employeeDirectory) {
        this.employeeDirectory = employeeDirectory;
    }

    @Override
    public FeedResponse getFeed(FeedActorContext ctx, Integer page, Integer pageSize) {
        String tenantId = requireTenantId(ctx.tenantId());
        int resolvedPage = page == null ? 1 : page;
        int resolvedPageSize = pageSize == null ? DEFAULT_PAGE_SIZE : pageSize;
        if (resolvedPage < 1) {
            throw validation("page must be at least 1.");
        }
        if (resolvedPageSize < 1 || resolvedPageSize > MAX_PAGE_SIZE) {
            throw validation("pageSize must be between 1 and " + MAX_PAGE_SIZE + ".");
        }

        Page<FeedPost> result = postRepository
                .findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                        tenantId, PageRequest.of(resolvedPage - 1, resolvedPageSize));

        List<String> postIds = result.getContent().stream().map(FeedPost::getId).toList();
        Map<String, List<FeedPostReaction>> reactionsByPost = new HashMap<>();
        if (!postIds.isEmpty()) {
            for (FeedPostReaction reaction : reactionRepository.findByTenantIdAndPostIdIn(tenantId, postIds)) {
                reactionsByPost.computeIfAbsent(reaction.getPostId(), key -> new ArrayList<>()).add(reaction);
            }
        }
        Map<String, String> names = resolveAuthorNames(tenantId, result.getContent());
        List<FeedPostDTO> posts = result.getContent().stream()
                .map(post -> toDTO(post, reactionsByPost.getOrDefault(post.getId(), List.of()),
                        ctx.actorUserId(), names))
                .toList();

        boolean greetingsEnabled = isGreetingsEnabled(tenantId);
        List<FeedGreetingDTO> greetings = List.of();
        if (greetingsEnabled && employeeDirectory != null) {
            try {
                greetings = employeeDirectory
                        .upcomingGreetings(tenantId, LocalDate.now(ZoneOffset.UTC), GREETING_WINDOW_DAYS)
                        .stream()
                        .limit(MAX_GREETINGS)
                        .map(row -> new FeedGreetingDTO(row.employeeId(), row.displayName(), row.kind(),
                                row.date(), row.count(), row.today()))
                        .toList();
            } catch (RuntimeException ignored) {
                greetings = List.of();
            }
        }

        List<AnnouncementDTO> pinned = List.of();
        if (announcementService != null) {
            try {
                AnnouncementListResponse visible = announcementService.listAnnouncements(
                        new AnnouncementActorContext(ctx.tenantId(), ctx.actorEmail(), ctx.actorRole(),
                                ctx.actorUserId(), ctx.actorDepartmentId(), ctx.permissions(),
                                ctx.actorLocationId(), ctx.actorDesignationId()), 1, 15);
                pinned = visible.rows().stream()
                        .filter(AnnouncementDTO::pinned)
                        .limit(MAX_PINNED)
                        .toList();
            } catch (RuntimeException ignored) {
                pinned = List.of();
            }
        }

        return new FeedResponse(posts, pinned, greetings, greetingsEnabled,
                resolvedPage, resolvedPageSize, result.getTotalElements());
    }

    @Override
    @Transactional
    public FeedPostDTO createPost(FeedActorContext ctx, CreateFeedPostRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        String body = request == null || request.body() == null ? "" : request.body().trim();
        if (body.isEmpty() || body.length() > 2000) {
            throw validation("Post must be between 1 and 2000 characters.");
        }
        Instant now = Instant.now();
        FeedPost post = new FeedPost();
        post.setTenantId(tenantId);
        post.setAuthorEmail(ctx.actorEmail());
        post.setAuthorUserId(ctx.actorUserId());
        post.setAuthorEmployeeId(ctx.actorEmployeeId());
        post.setBody(body);
        post.setCreatedAt(now);
        post.setUpdatedAt(now);
        post = postRepository.save(post);
        return toDTO(post, List.of(), ctx.actorUserId(), resolveAuthorNames(tenantId, List.of(post)));
    }

    @Override
    @Transactional
    public FeedPostDTO toggleReaction(FeedActorContext ctx, String postId, ToggleReactionRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        FeedPost post = findPost(tenantId, postId);
        if (ctx.actorUserId() == null || ctx.actorUserId().isBlank()) {
            throw validation("actorUserId is required.");
        }
        String emoji = request == null || request.emoji() == null ? "" : request.emoji().trim();
        if (emoji.isEmpty() || emoji.length() > 16) {
            throw validation("A single emoji is required.");
        }
        if (!REACTION_EMOJIS.contains(emoji)) {
            throw validation("Unsupported reaction emoji.");
        }
        reactionRepository.findByPostIdAndUserIdAndEmoji(post.getId(), ctx.actorUserId(), emoji)
                .ifPresentOrElse(reactionRepository::delete, () -> {
                    FeedPostReaction reaction = new FeedPostReaction();
                    reaction.setTenantId(tenantId);
                    reaction.setPostId(post.getId());
                    reaction.setUserId(ctx.actorUserId());
                    reaction.setEmoji(emoji);
                    reaction.setCreatedAt(Instant.now());
                    reactionRepository.save(reaction);
                });
        List<FeedPostReaction> reactions = reactionRepository.findByTenantIdAndPostId(tenantId, post.getId());
        return toDTO(post, reactions, ctx.actorUserId(), resolveAuthorNames(tenantId, List.of(post)));
    }

    @Override
    @Transactional
    public DeleteResponse deletePost(FeedActorContext ctx, String postId) {
        String tenantId = requireTenantId(ctx.tenantId());
        FeedPost post = findPost(tenantId, postId);
        boolean author = post.getAuthorEmail() != null && post.getAuthorEmail().equals(ctx.actorEmail());
        boolean canWrite = ctx.permissions() != null
                && (ctx.permissions().contains(WRITE_PERMISSION) || ctx.permissions().contains("*"));
        if (!author && !canWrite) {
            throw forbidden("Only the author or an announcements manager can delete this post.");
        }
        Instant now = Instant.now();
        post.setDeletedAt(now);
        post.setUpdatedAt(now);
        postRepository.save(post);
        return new DeleteResponse(true);
    }

    @Override
    @Transactional
    public FeedSettingsResponse updateSettings(FeedActorContext ctx, UpdateFeedSettingsRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        boolean canWrite = ctx.permissions() != null
                && (ctx.permissions().contains(WRITE_PERMISSION) || ctx.permissions().contains("*"));
        if (!canWrite) {
            throw forbidden("You need the announcements:write permission to change feed settings.");
        }
        if (request == null || request.greetingsEnabled() == null) {
            throw validation("greetingsEnabled is required.");
        }
        EngagementSetting setting = settingRepository.findById(tenantId)
                .orElseGet(() -> new EngagementSetting(tenantId, true, Instant.now()));
        setting.setGreetingsEnabled(request.greetingsEnabled());
        setting.setUpdatedAt(Instant.now());
        settingRepository.save(setting);
        return new FeedSettingsResponse(setting.isGreetingsEnabled());
    }

    private boolean isGreetingsEnabled(String tenantId) {
        if (settingRepository == null) {
            return true;
        }
        return settingRepository.findById(tenantId)
                .map(EngagementSetting::isGreetingsEnabled)
                .orElse(true);
    }

    private FeedPost findPost(String tenantId, String postId) {
        return postRepository.findByIdAndTenantIdAndDeletedAtIsNull(postId, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Post not found."));
    }

    private Map<String, String> resolveAuthorNames(String tenantId, List<FeedPost> posts) {
        Map<String, String> names = new HashMap<>();
        if (employeeDirectory == null || posts == null || posts.isEmpty()) {
            return names;
        }
        Set<String> employeeIds = new LinkedHashSet<>();
        for (FeedPost post : posts) {
            if (post.getAuthorEmployeeId() != null && !post.getAuthorEmployeeId().isBlank()) {
                employeeIds.add(post.getAuthorEmployeeId());
            }
        }
        if (employeeIds.isEmpty()) {
            return names;
        }
        try {
            employeeDirectory.summariesById(tenantId, employeeIds)
                    .forEach((id, summary) -> names.put(id, summary.displayName()));
        } catch (RuntimeException ignored) {
            // Fall back to the author email; never fail the feed on a directory lookup.
        }
        return names;
    }

    private FeedPostDTO toDTO(FeedPost post, List<FeedPostReaction> reactions,
                              String actorUserId, Map<String, String> names) {
        String authorName = post.getAuthorEmployeeId() == null ? null : names.get(post.getAuthorEmployeeId());
        if (authorName == null || authorName.isBlank()) {
            authorName = post.getAuthorEmail();
        }
        return new FeedPostDTO(
                post.getId(),
                post.getAuthorEmail(),
                authorName,
                post.getBody(),
                post.getCreatedAt(),
                summarize(reactions, actorUserId));
    }

    private List<AnnouncementReactionDTO> summarize(List<FeedPostReaction> rows, String actorUserId) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<String, Long> counts = new LinkedHashMap<>();
        Map<String, Boolean> mine = new HashMap<>();
        for (FeedPostReaction reaction : rows) {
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

    private static BusinessException forbidden(String message) {
        return new BusinessException(ErrorCodes.FORBIDDEN, 403, message);
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }
}
