package com.workzenhr.modules.approvals.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.approvals.domain.ApprovalDelegation;
import com.workzenhr.modules.approvals.domain.ApprovalModule;
import com.workzenhr.modules.approvals.infrastructure.ApprovalDelegationRepository;
import com.workzenhr.modules.approvals.infrastructure.ApprovalsDirectoryReadModel;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link ApprovalDelegationService}.
 *
 * <p>Rules: a delegation is for another active tenant user, ends after it
 * starts, ends in the future and lasts at most 90 days. A delegator cannot have
 * two overlapping handovers that cover the same module (that would make "who is
 * covering me?" ambiguous). Revocation is a soft stamp and idempotent.
 */
@Service
@Transactional(readOnly = true)
public class ApprovalDelegationServiceImpl implements ApprovalDelegationService {

    private static final int MAX_DAYS = 90;
    private static final int NOTE_MAX = 500;

    private final ApprovalDelegationRepository repository;
    private final ApprovalsDirectoryReadModel directory;
    private final Clock clock;

    @Autowired
    public ApprovalDelegationServiceImpl(ApprovalDelegationRepository repository,
                                         ApprovalsDirectoryReadModel directory) {
        this(repository, directory, Clock.systemDefaultZone());
    }

    /** Fixed-clock constructor for tests. */
    public ApprovalDelegationServiceImpl(ApprovalDelegationRepository repository,
                                         ApprovalsDirectoryReadModel directory,
                                         Clock clock) {
        this.repository = repository;
        this.directory = directory;
        this.clock = clock;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    @Override
    public ApprovalDelegationListResponse listDelegations(String tenantId, String userId) {
        LocalDateTime now = now();
        List<ApprovalDelegationRow> outgoing = repository
                .findByTenantIdAndDelegatorUserIdAndRevokedAtIsNullOrderByStartsAtAsc(tenantId, userId)
                .stream().map(row -> toRow(row, now)).toList();
        List<ApprovalDelegationRow> incoming = repository
                .findByTenantIdAndDelegateUserIdAndRevokedAtIsNullOrderByStartsAtAsc(tenantId, userId)
                .stream().map(row -> toRow(row, now)).toList();
        return new ApprovalDelegationListResponse(outgoing, incoming);
    }

    @Override
    public ApprovalDelegationOptions delegationOptions(String tenantId, String userId) {
        List<ApproverOptionUser> users = new ArrayList<>();
        for (ApprovalsDirectoryReadModel.DirectoryUser user : directory.activeUsers(tenantId)) {
            if (!user.id().equals(userId)) {
                users.add(new ApproverOptionUser(user.id(), user.email(), user.role()));
            }
        }
        List<ModuleOption> modules = new ArrayList<>();
        for (ApprovalModule module : ApprovalModule.values()) {
            modules.add(new ModuleOption(module.name(), ApprovalModuleLabels.of(module)));
        }
        return new ApprovalDelegationOptions(users, modules);
    }

    @Override
    @Transactional
    public ApprovalDelegationRow createDelegation(String tenantId, String actorUserId, String actorEmail,
                                                  CreateApprovalDelegationRequest request) {
        if (request == null || request.delegateUserId() == null || request.delegateUserId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422, "Choose who should cover your approvals.");
        }
        String delegateUserId = request.delegateUserId().trim();
        if (delegateUserId.equals(actorUserId)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "You cannot delegate approvals to yourself.");
        }
        ApprovalsDirectoryReadModel.DirectoryUser delegate = directory.user(tenantId, delegateUserId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                        "The selected delegate is not an active user in this workspace."));

        LocalDateTime now = now();
        LocalDateTime startsAt = request.startsAt() == null ? now : request.startsAt();
        LocalDateTime endsAt = request.endsAt();
        if (endsAt == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422, "Choose when the delegation ends.");
        }
        if (!endsAt.isAfter(startsAt)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "The delegation must end after it starts.");
        }
        if (!endsAt.isAfter(now)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "The delegation must end in the future.");
        }
        if (Duration.between(startsAt, endsAt).toDays() > MAX_DAYS) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "A delegation can last at most " + MAX_DAYS + " days.");
        }

        String module = normalizeModule(request.module());
        String note = trimToNull(request.note());
        if (note != null && note.length() > NOTE_MAX) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "The handover note must be at most " + NOTE_MAX + " characters.");
        }

        for (ApprovalDelegation existing : repository
                .findByTenantIdAndDelegatorUserIdAndRevokedAtIsNullOrderByStartsAtAsc(tenantId, actorUserId)) {
            boolean overlaps = existing.getStartsAt() != null && existing.getEndsAt() != null
                    && startsAt.isBefore(existing.getEndsAt()) && existing.getStartsAt().isBefore(endsAt);
            boolean sameScope = existing.getModule() == null || module == null
                    || existing.getModule().equals(module);
            if (overlaps && sameScope) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "You already have a delegation covering that window.");
            }
        }

        ApprovalDelegation row = new ApprovalDelegation();
        row.setTenantId(tenantId);
        row.setDelegatorUserId(actorUserId);
        row.setDelegatorEmail(actorEmail);
        row.setDelegateUserId(delegate.id());
        row.setDelegateEmail(delegate.email());
        row.setModule(module);
        row.setNote(note);
        row.setStartsAt(startsAt);
        row.setEndsAt(endsAt);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        return toRow(repository.save(row), now);
    }

    @Override
    @Transactional
    public ApprovalDelegationDeleteResponse revokeDelegation(String tenantId, String id, String actorUserId) {
        ApprovalDelegation row = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Delegation not found."));
        if (!actorUserId.equals(row.getDelegatorUserId())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Only the person who delegated can revoke it.");
        }
        if (row.getRevokedAt() != null) {
            return new ApprovalDelegationDeleteResponse(row.getId(), false);
        }
        row.setRevokedAt(now());
        row.setUpdatedAt(now());
        repository.save(row);
        return new ApprovalDelegationDeleteResponse(row.getId(), true);
    }

    @Override
    public List<ApprovalDelegation> activeIncoming(String tenantId, String userId, LocalDateTime at) {
        if (userId == null || userId.isBlank()) {
            return List.of();
        }
        return repository.findByTenantIdAndDelegateUserIdAndRevokedAtIsNullOrderByStartsAtAsc(tenantId, userId)
                .stream().filter(row -> row.isActiveAt(at)).toList();
    }

    @Override
    public List<ApprovalDelegation> activeOutgoing(String tenantId, String userId, LocalDateTime at) {
        if (userId == null || userId.isBlank()) {
            return List.of();
        }
        return repository.findByTenantIdAndDelegatorUserIdAndRevokedAtIsNullOrderByStartsAtAsc(tenantId, userId)
                .stream().filter(row -> row.isActiveAt(at)).toList();
    }

    @Override
    public boolean canActFor(String tenantId, String approverUserId, String delegateUserId,
                             ApprovalModule module, LocalDateTime at) {
        if (approverUserId == null || delegateUserId == null || approverUserId.equals(delegateUserId)) {
            return false;
        }
        return activeIncoming(tenantId, delegateUserId, at).stream()
                .anyMatch(row -> approverUserId.equals(row.getDelegatorUserId())
                        && row.coversModule(module));
    }

    private ApprovalDelegationRow toRow(ApprovalDelegation row, LocalDateTime now) {
        return new ApprovalDelegationRow(
                row.getId(),
                row.getDelegatorUserId(),
                row.getDelegatorEmail(),
                row.getDelegateUserId(),
                row.getDelegateEmail(),
                row.getModule(),
                ApprovalModuleLabels.ofName(row.getModule()),
                row.getNote(),
                row.getStartsAt(),
                row.getEndsAt(),
                row.isActiveAt(now),
                row.getRevokedAt());
    }

    /** Null/blank = every module; an unknown name is rejected (400). */
    private static String normalizeModule(String module) {
        String value = trimToNull(module);
        if (value == null) {
            return null;
        }
        try {
            return ApprovalModule.valueOf(value).name();
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "Unknown approval module: " + value);
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
