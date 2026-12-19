package com.workzenhr.modules.communications.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.communications.domain.AudienceTarget;
import com.workzenhr.modules.communications.domain.Poll;
import com.workzenhr.modules.communications.domain.PollOption;
import com.workzenhr.modules.communications.domain.PollVote;
import com.workzenhr.modules.communications.infrastructure.PollOptionRepository;
import com.workzenhr.modules.communications.infrastructure.PollRepository;
import com.workzenhr.modules.communications.infrastructure.PollVoteRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link PollService} — port of TS
 * {@code poll-query / poll-lifecycle / poll-vote.service.server.ts}.
 *
 * <p>Mirrored TS rules: visibility is tenant-scoped ALL audience, or
 * DEPARTMENT targeting the caller's own department; list is capped at the
 * TS {@code MAX_LIST} of 50 and carries live per-option vote counts plus
 * the caller's own vote (grouped repository queries, no N+1 beyond the
 * per-poll option loads the flat repositories imply). Create defaults
 * audience ALL / anonymous false, forces {@code departmentId} to null
 * unless DEPARTMENT (which requires one), stores options at positions
 * 0..n, and rejects — exactly as the TS zod refine does — duplicate options
 * (case-insensitive) and a {@code closesAt} that is not in the future
 * within 30 days. Voting requires the poll to be OPEN and not past
 * {@code closesAt}, the option must belong to the poll, and — per the TS
 * upsert on {@code (pollId, userId)} mirrored exactly — a second vote by
 * the same user CHANGES their existing vote; a second vote row is never
 * created. Reopening a poll whose close date has elapsed clears
 * {@code closesAt} (TS). Delete is a soft delete; options and votes are
 * retained.
 *
 * <p>Deferred (cross-module, documented — never faked): department names
 * and the department-existence check (employees module —
 * {@code departmentName} stays null) and tenant audits (poll audits carry
 * pollId only in TS; the audit writer is a foundation contract).
 */
@Service
@Transactional(readOnly = true)
public class PollServiceImpl implements PollService {

    private static final int MAX_LIST = 50;
    private static final Duration MAX_CLOSE_WINDOW = Duration.ofDays(30);

    private final PollRepository pollRepository;
    private final PollOptionRepository optionRepository;
    private final PollVoteRepository voteRepository;
    /** Optional employees-module directory: resolves DEPARTMENT polls' departmentName. */
    private com.workzenhr.platform.tenant.EmployeeDirectoryPort employeeDirectory;
    /** Shared custom-audience table; absent only in older unit tests. */
    private com.workzenhr.modules.communications.infrastructure.AudienceTargetRepository audienceTargetRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEmployeeDirectory(com.workzenhr.platform.tenant.EmployeeDirectoryPort employeeDirectory) {
        this.employeeDirectory = employeeDirectory;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAudienceTargetRepository(
            com.workzenhr.modules.communications.infrastructure.AudienceTargetRepository audienceTargetRepository) {
        this.audienceTargetRepository = audienceTargetRepository;
    }

    private String departmentName(Poll poll) {
        if (employeeDirectory == null || poll == null || poll.getDepartmentId() == null
                || poll.getDepartmentId().isBlank() || poll.getTenantId() == null) {
            return null;
        }
        try {
            return employeeDirectory.departmentName(poll.getTenantId(), poll.getDepartmentId()).orElse(null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public PollServiceImpl(
            PollRepository pollRepository, PollOptionRepository optionRepository, PollVoteRepository voteRepository) {
        this.pollRepository = pollRepository;
        this.optionRepository = optionRepository;
        this.voteRepository = voteRepository;
    }

    @Override
    public PollListResponse listPolls(PollActorContext ctx) {
        String tenantId = requireTenantId(ctx.tenantId());
        List<Poll> polls = pollRepository.findVisiblePolls(
                tenantId, ctx.actorDepartmentId(), ctx.actorLocationId(), ctx.actorDesignationId(),
                PageRequest.of(0, MAX_LIST));
        if (polls.isEmpty()) {
            return new PollListResponse(List.of());
        }

        List<String> pollIds = polls.stream().map(Poll::getId).toList();
        Map<String, Long> countByOption = countsByOption(
                voteRepository.countVotesByOptionForPolls(tenantId, pollIds));
        Map<String, String> myVoteByPoll = new HashMap<>();
        if (ctx.actorUserId() != null) {
            for (PollVote vote : voteRepository.findByPollIdInAndUserId(pollIds, ctx.actorUserId())) {
                myVoteByPoll.put(vote.getPollId(), vote.getOptionId());
            }
        }

        List<PollDTO> dtos = new ArrayList<>(polls.size());
        for (Poll poll : polls) {
            dtos.add(toDTO(poll, optionsOf(tenantId, poll.getId()), countByOption, myVoteByPoll.get(poll.getId())));
        }
        return new PollListResponse(dtos);
    }

    @Override
    public PollResponse getPoll(PollActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        Poll poll = findPoll(id, tenantId);
        requireVisible(ctx, poll);
        return new PollResponse(loadDTO(tenantId, poll, ctx.actorUserId()));
    }

    @Override
    @Transactional
    public PollResponse createPoll(PollActorContext ctx, CreatePollRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        String audience = request.audience() != null ? request.audience() : "ALL";
        if ("DEPARTMENT".equals(audience)
                && (request.departmentId() == null || request.departmentId().isBlank())) {
            throw validation("departmentId is required for a DEPARTMENT poll.");
        }
        List<AudienceTargetInput> targets = AudienceTargets.normalize(request.audienceTargets());
        if ("CUSTOM".equals(audience) && targets.isEmpty()) {
            throw validation("At least one audience target is required for a CUSTOM poll.");
        }
        if (!"CUSTOM".equals(audience)) {
            targets = List.of();
        }

        List<String> labels = validatedLabels(request.options());

        Instant now = Instant.now();
        if (request.closesAt() != null
                && (!request.closesAt().isAfter(now) || request.closesAt().isAfter(now.plus(MAX_CLOSE_WINDOW)))) {
            throw validation("Close date must be in the future and within the next 30 days.");
        }

        Poll poll = new Poll();
        poll.setTenantId(tenantId);
        poll.setQuestion(request.question() != null ? request.question().trim() : null);
        poll.setDescription(
                request.description() != null && !request.description().isBlank()
                        ? request.description().trim()
                        : null);
        poll.setStatus("OPEN");
        poll.setAudience(audience);
        poll.setDepartmentId("DEPARTMENT".equals(audience) ? request.departmentId() : null);
        poll.setAnonymous(Boolean.TRUE.equals(request.anonymous()));
        poll.setCreatedByEmail(ctx.actorEmail());
        poll.setClosesAt(request.closesAt());
        poll.setCreatedAt(now);
        poll.setUpdatedAt(now);
        poll = pollRepository.save(poll);

        if (!targets.isEmpty()) {
            if (audienceTargetRepository == null) {
                throw validation("Custom audiences are not available in this deployment.");
            }
            AudienceTargets.replace(tenantId, AudienceTarget.OWNER_POLL, poll.getId(), targets,
                    audienceTargetRepository);
        }

        List<PollOption> options = new ArrayList<>(labels.size());
        for (int position = 0; position < labels.size(); position++) {
            PollOption option = new PollOption();
            option.setTenantId(tenantId);
            option.setPollId(poll.getId());
            option.setLabel(labels.get(position));
            option.setPosition(position);
            options.add(option);
        }
        List<PollOption> savedOptions = new ArrayList<>();
        optionRepository.saveAll(options).forEach(savedOptions::add);

        // A brand-new poll has zero votes and the creator has not voted yet.
        return new PollResponse(toDTO(poll, savedOptions, Map.of(), null));
    }

    @Override
    @Transactional
    public PollResponse patchPoll(PollActorContext ctx, String id, PatchPollRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        Poll poll = findPoll(id, tenantId);

        String action = request.action();
        if (!"close".equals(action) && !"reopen".equals(action)) {
            throw validation("action must be close or reopen.");
        }
        Instant now = Instant.now();
        if ("close".equals(action)) {
            if (!"OPEN".equals(poll.getStatus())) {
                throw conflict("This poll is already closed.");
            }
            poll.setStatus("CLOSED");
        } else {
            if (!"CLOSED".equals(poll.getStatus())) {
                throw conflict("This poll is already open.");
            }
            poll.setStatus("OPEN");
            // Reopening a poll whose close date has already passed would
            // leave it OPEN-but-ended; clear the elapsed date (TS).
            if (poll.getClosesAt() != null && !poll.getClosesAt().isAfter(now)) {
                poll.setClosesAt(null);
            }
        }
        poll.setUpdatedAt(now);
        poll = pollRepository.save(poll);
        return new PollResponse(loadDTO(tenantId, poll, ctx.actorUserId()));
    }

    @Override
    @Transactional
    public DeleteResponse deletePoll(PollActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        Poll poll = findPoll(id, tenantId);

        Instant now = Instant.now();
        poll.setDeletedAt(now);
        poll.setUpdatedAt(now);
        pollRepository.save(poll);
        // Soft delete: options and every vote row are retained (TS).
        return new DeleteResponse(true);
    }

    @Override
    @Transactional
    public PollResponse votePoll(PollActorContext ctx, String id, VotePollRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        Poll poll = findPoll(id, tenantId);
        requireVisible(ctx, poll);

        if (!"OPEN".equals(poll.getStatus())) {
            throw conflict("This poll is closed.");
        }
        Instant now = Instant.now();
        if (poll.getClosesAt() != null && !poll.getClosesAt().isAfter(now)) {
            throw conflict("Voting on this poll has ended.");
        }
        if (ctx.actorUserId() == null || ctx.actorUserId().isBlank()) {
            throw validation("actorUserId is required.");
        }

        List<PollOption> options = optionsOf(tenantId, poll.getId());
        PollOption chosen = options.stream()
                .filter(option -> option.getId() != null && option.getId().equals(request.optionId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        ErrorCodes.VALIDATION_FAILED, 422, "That option does not belong to this poll."));

        // TS upsert on (pollId, userId): the first vote creates the row, a
        // later vote switches the chosen option — never a second row.
        PollVote vote = voteRepository
                .findByPollIdAndUserId(poll.getId(), ctx.actorUserId())
                .orElseGet(() -> {
                    PollVote created = new PollVote();
                    created.setTenantId(tenantId);
                    created.setPollId(poll.getId());
                    created.setUserId(ctx.actorUserId());
                    created.setCreatedAt(now);
                    return created;
                });
        vote.setTenantId(tenantId);
        vote.setOptionId(chosen.getId());
        voteRepository.save(vote);

        Map<String, Long> countByOption = countsByOption(
                voteRepository.countVotesByOptionForPoll(tenantId, poll.getId()));
        return new PollResponse(toDTO(poll, options, countByOption, chosen.getId()));
    }

    private Poll findPoll(String id, String tenantId) {
        return pollRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> notFound("Poll not found."));
    }

    private void requireVisible(PollActorContext ctx, Poll poll) {
        boolean visible = "ALL".equals(poll.getAudience())
                || ("DEPARTMENT".equals(poll.getAudience())
                        && poll.getDepartmentId() != null
                        && poll.getDepartmentId().equals(ctx.actorDepartmentId()))
                || ("CUSTOM".equals(poll.getAudience())
                        && audienceTargetRepository != null
                        && AudienceTargets.matches(
                                audienceTargetRepository.findByTenantIdAndOwnerTypeAndOwnerIdOrderByCreatedAtAsc(
                                        poll.getTenantId(), AudienceTarget.OWNER_POLL, poll.getId()),
                                ctx.actorDepartmentId(), ctx.actorLocationId(), ctx.actorDesignationId()));
        if (!visible) {
            throw forbidden("This poll is not visible to you.");
        }
    }

    private List<PollOption> optionsOf(String tenantId, String pollId) {
        return optionRepository.findByTenantIdAndPollIdOrderByPositionAsc(tenantId, pollId);
    }

    private PollDTO loadDTO(String tenantId, Poll poll, String actorUserId) {
        Map<String, Long> countByOption = countsByOption(
                voteRepository.countVotesByOptionForPoll(tenantId, poll.getId()));
        String myVoteOptionId = null;
        if (actorUserId != null) {
            myVoteOptionId = voteRepository
                    .findByPollIdAndUserId(poll.getId(), actorUserId)
                    .map(PollVote::getOptionId)
                    .orElse(null);
        }
        return toDTO(poll, optionsOf(tenantId, poll.getId()), countByOption, myVoteOptionId);
    }

    private PollDTO toDTO(Poll poll, List<PollOption> options, Map<String, Long> countByOption, String myVoteOptionId) {
        List<PollOptionDTO> optionDtos = new ArrayList<>(options.size());
        long totalVotes = 0L;
        for (PollOption option : options) {
            long votes = countByOption.getOrDefault(option.getId(), 0L);
            totalVotes += votes;
            optionDtos.add(new PollOptionDTO(option.getId(), option.getLabel(), votes));
        }
        return new PollDTO(
                poll.getId(),
                poll.getQuestion(),
                poll.getDescription(),
                poll.getStatus(),
                poll.getAudience(),
                poll.getDepartmentId(),
                departmentName(poll),
                poll.isAnonymous(),
                poll.getCreatedByEmail(),
                poll.getClosesAt(),
                poll.getCreatedAt(),
                optionDtos,
                totalVotes,
                myVoteOptionId,
                poll.getId() == null || audienceTargetRepository == null
                        ? List.of()
                        : AudienceTargets.toDTOs(
                                audienceTargetRepository.findByTenantIdAndOwnerTypeAndOwnerIdOrderByCreatedAtAsc(
                                        poll.getTenantId(), AudienceTarget.OWNER_POLL, poll.getId())));
    }

    private List<String> validatedLabels(List<String> options) {
        if (options == null || options.size() < 2 || options.size() > 6) {
            throw validation("Poll must have between 2 and 6 options.");
        }
        List<String> labels = new ArrayList<>(options.size());
        for (String option : options) {
            String label = option != null ? option.trim() : null;
            if (label == null || label.isEmpty() || label.length() > 80) {
                throw validation("Poll options must be between 1 and 80 characters.");
            }
            labels.add(label);
        }
        long distinct = labels.stream().map(label -> label.toLowerCase(Locale.ROOT)).distinct().count();
        if (distinct != labels.size()) {
            throw validation("Poll options must be unique.");
        }
        return labels;
    }

    private static Map<String, Long> countsByOption(List<Object[]> rows) {
        Map<String, Long> counts = new HashMap<>();
        if (rows != null) {
            for (Object[] row : rows) {
                if (row != null && row.length >= 2 && row[0] != null && row[1] instanceof Number count) {
                    counts.put(String.valueOf(row[0]), count.longValue());
                }
            }
        }
        return counts;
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
}
