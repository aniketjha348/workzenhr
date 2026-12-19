package com.workzenhr.modules.approvals.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.approvals.domain.ApprovalDelegation;
import com.workzenhr.modules.approvals.domain.ApprovalModule;
import com.workzenhr.modules.approvals.infrastructure.ApprovalDelegationRepository;
import com.workzenhr.modules.approvals.infrastructure.ApprovalsDirectoryReadModel;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for out-of-office delegation rules (issue #111). */
class ApprovalDelegationServiceImplTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-18T04:30:00Z"), ZONE); // 10:00 IST

    private ApprovalDelegationRepository repository;
    private ApprovalsDirectoryReadModel directory;
    private ApprovalDelegationServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(ApprovalDelegationRepository.class);
        directory = mock(ApprovalsDirectoryReadModel.class);
        service = new ApprovalDelegationServiceImpl(repository, directory, CLOCK);
    }

    @Test
    void createPersistsTheHandoverWithResolvedDelegateEmail() {
        when(directory.user("tenant-1", "u2")).thenReturn(Optional.of(
                new ApprovalsDirectoryReadModel.DirectoryUser("u2", "delegate@acme.test", "MANAGER")));
        when(repository.findByTenantIdAndDelegatorUserIdAndRevokedAtIsNullOrderByStartsAtAsc(
                "tenant-1", "u1")).thenReturn(List.of());
        when(repository.save(any(ApprovalDelegation.class))).thenAnswer(inv -> inv.getArgument(0));

        ApprovalDelegationRow row = service.createDelegation("tenant-1", "u1", "manager@acme.test",
                new CreateApprovalDelegationRequest("u2", "LEAVE", "  Conference week  ",
                        LocalDateTime.of(2026, 12, 19, 0, 0),
                        LocalDateTime.of(2026, 12, 24, 0, 0)));

        assertThat(row.delegateUserId()).isEqualTo("u2");
        assertThat(row.delegateEmail()).isEqualTo("delegate@acme.test");
        assertThat(row.delegatorEmail()).isEqualTo("manager@acme.test");
        assertThat(row.module()).isEqualTo("LEAVE");
        assertThat(row.moduleLabel()).isEqualTo("Leave");
        assertThat(row.note()).isEqualTo("Conference week");
        assertThat(row.active()).isFalse(); // starts tomorrow
    }

    @Test
    void createRejectsSelfDelegation() {
        assertThatThrownBy(() -> service.createDelegation("tenant-1", "u1", "a@b.test",
                new CreateApprovalDelegationRequest("u1", null, null, null,
                        LocalDateTime.of(2026, 12, 24, 0, 0))))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(422));
    }

    @Test
    void createRejectsAnUnknownDelegate() {
        when(directory.user("tenant-1", "ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createDelegation("tenant-1", "u1", "a@b.test",
                new CreateApprovalDelegationRequest("ghost", null, null, null,
                        LocalDateTime.of(2026, 12, 24, 0, 0))))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(422));
    }

    @Test
    void createRejectsAWindowThatEndsBeforeItStartsOrInThePast() {
        when(directory.user("tenant-1", "u2")).thenReturn(Optional.of(
                new ApprovalsDirectoryReadModel.DirectoryUser("u2", "delegate@acme.test", "MANAGER")));

        assertThatThrownBy(() -> service.createDelegation("tenant-1", "u1", "a@b.test",
                new CreateApprovalDelegationRequest("u2", null, null,
                        LocalDateTime.of(2026, 12, 24, 0, 0),
                        LocalDateTime.of(2026, 12, 19, 0, 0))))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createDelegation("tenant-1", "u1", "a@b.test",
                new CreateApprovalDelegationRequest("u2", null, null,
                        LocalDateTime.of(2026, 12, 1, 0, 0),
                        LocalDateTime.of(2026, 12, 2, 0, 0))))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void createRejectsAnOverlappingHandoverForTheSameScope() {
        when(directory.user("tenant-1", "u2")).thenReturn(Optional.of(
                new ApprovalsDirectoryReadModel.DirectoryUser("u2", "delegate@acme.test", "MANAGER")));
        ApprovalDelegation existing = delegation("d-1", "u1", "u2", null,
                LocalDateTime.of(2026, 12, 18, 0, 0), LocalDateTime.of(2026, 12, 22, 0, 0));
        when(repository.findByTenantIdAndDelegatorUserIdAndRevokedAtIsNullOrderByStartsAtAsc(
                "tenant-1", "u1")).thenReturn(List.of(existing));

        assertThatThrownBy(() -> service.createDelegation("tenant-1", "u1", "a@b.test",
                new CreateApprovalDelegationRequest("u2", "LEAVE", null, null,
                        LocalDateTime.of(2026, 12, 20, 0, 0))))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(409));
    }

    @Test
    void activeWindowFiltersRevokedAndExpiredRows() {
        ApprovalDelegation active = delegation("d-1", "u1", "u2", null,
                LocalDateTime.of(2026, 12, 18, 0, 0), LocalDateTime.of(2026, 12, 22, 0, 0));
        ApprovalDelegation expired = delegation("d-2", "u3", "u2", null,
                LocalDateTime.of(2026, 12, 1, 0, 0), LocalDateTime.of(2026, 12, 2, 0, 0));
        ApprovalDelegation revoked = delegation("d-3", "u4", "u2", null,
                LocalDateTime.of(2026, 12, 18, 0, 0), LocalDateTime.of(2026, 12, 22, 0, 0));
        revoked.setRevokedAt(LocalDateTime.of(2026, 12, 17, 0, 0));
        when(repository.findByTenantIdAndDelegateUserIdAndRevokedAtIsNullOrderByStartsAtAsc(
                "tenant-1", "u2")).thenReturn(List.of(active, expired, revoked));

        List<ApprovalDelegation> incoming = service.activeIncoming(
                "tenant-1", "u2", LocalDateTime.now(CLOCK));

        assertThat(incoming).extracting(ApprovalDelegation::getId).containsExactly("d-1");
    }

    @Test
    void canActForRequiresMatchingDelegatorAndModuleCoverage() {
        ApprovalDelegation leaveOnly = delegation("d-1", "u1", "u2", "LEAVE",
                LocalDateTime.of(2026, 12, 18, 0, 0), LocalDateTime.of(2026, 12, 22, 0, 0));
        when(repository.findByTenantIdAndDelegateUserIdAndRevokedAtIsNullOrderByStartsAtAsc(
                "tenant-1", "u2")).thenReturn(List.of(leaveOnly));

        LocalDateTime now = LocalDateTime.now(CLOCK);
        assertThat(service.canActFor("tenant-1", "u1", "u2", ApprovalModule.LEAVE, now)).isTrue();
        assertThat(service.canActFor("tenant-1", "u1", "u2", ApprovalModule.EXPENSE, now)).isFalse();
        assertThat(service.canActFor("tenant-1", "u9", "u2", ApprovalModule.LEAVE, now)).isFalse();
        assertThat(service.canActFor("tenant-1", "u1", "u1", ApprovalModule.LEAVE, now)).isFalse();
    }

    @Test
    void onlyTheDelegatorCanRevoke() {
        ApprovalDelegation row = delegation("d-1", "u1", "u2", null,
                LocalDateTime.of(2026, 12, 18, 0, 0), LocalDateTime.of(2026, 12, 22, 0, 0));
        when(repository.findByIdAndTenantId("d-1", "tenant-1")).thenReturn(Optional.of(row));

        assertThatThrownBy(() -> service.revokeDelegation("tenant-1", "d-1", "u2"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.status()).isEqualTo(403));

        when(repository.save(any(ApprovalDelegation.class))).thenAnswer(inv -> inv.getArgument(0));
        ApprovalDelegationDeleteResponse response = service.revokeDelegation("tenant-1", "d-1", "u1");
        assertThat(response.revoked()).isTrue();
        assertThat(row.getRevokedAt()).isNotNull();
    }

    private static ApprovalDelegation delegation(String id, String delegator, String delegate,
                                                String module, LocalDateTime start, LocalDateTime end) {
        ApprovalDelegation row = new ApprovalDelegation();
        row.setId(id);
        row.setTenantId("tenant-1");
        row.setDelegatorUserId(delegator);
        row.setDelegatorEmail(delegator + "@acme.test");
        row.setDelegateUserId(delegate);
        row.setDelegateEmail(delegate + "@acme.test");
        row.setModule(module);
        row.setStartsAt(start);
        row.setEndsAt(end);
        return row;
    }
}
