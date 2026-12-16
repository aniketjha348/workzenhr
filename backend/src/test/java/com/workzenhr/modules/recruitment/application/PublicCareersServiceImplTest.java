package com.workzenhr.modules.recruitment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.infrastructure.TenantRlsBinder;
import com.workzenhr.modules.recruitment.domain.Candidate;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.infrastructure.CandidateRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantRegistryPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class PublicCareersServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-06-15T04:00:00Z");

    @Mock
    private TenantRegistryPort tenantRegistry;

    @Mock
    private JobOpeningRepository jobRepository;

    @Mock
    private CandidateRepository candidateRepository;

    @Mock
    private TenantRlsBinder rlsBinder;

    @Mock
    private ObjectProvider<TenantRlsBinder> rlsBinderProvider;

    private PublicCareersServiceImpl service;

    @BeforeEach
    void setUp() {
        when(rlsBinderProvider.getIfAvailable()).thenReturn(rlsBinder);
        service = new PublicCareersServiceImpl(
                tenantRegistry,
                jobRepository,
                candidateRepository,
                Clock.fixed(NOW, ZoneId.of("UTC")),
                rlsBinderProvider);
    }

    private TenantContext tenant() {
        return new TenantContext(
                "tenant-1", "acme", "acme.example.com", ZoneId.of("UTC"), "ACTIVE");
    }

    private JobOpening openJob() {
        JobOpening job = new JobOpening();
        job.setId("job-1");
        job.setTenantId("tenant-1");
        job.setTitle("Backend Engineer");
        job.setStatus("OPEN");
        job.setEmploymentType("FULL_TIME");
        job.setWorkMode("REMOTE");
        job.setPostedAt(NOW);
        return job;
    }

    @Test
    void publicApplyCreatesCandidateWithTenantFromRegistry() {
        when(tenantRegistry.findBySlug("acme")).thenReturn(Optional.of(tenant()));
        when(jobRepository.findByIdAndTenantIdAndStatus("job-1", "tenant-1", "OPEN"))
                .thenReturn(Optional.of(openJob()));
        when(candidateRepository.existsByTenantIdAndJobOpeningIdAndEmail(
                        "tenant-1", "job-1", "asha@example.com"))
                .thenReturn(false);
        when(candidateRepository.save(any())).thenAnswer(inv -> {
            Candidate saved = inv.getArgument(0);
            saved.setId("cand-9");
            return saved;
        });

        CareersApplyResponseDTO response = service.applyToPublicCareers(
                new CareersApplyRequest(
                        "Acme", "job-1", "Asha Rao", "ASHA@Example.COM", "999", "cover note", null));

        ArgumentCaptor<Candidate> captor = ArgumentCaptor.forClass(Candidate.class);
        verify(candidateRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo("tenant-1");
        assertThat(captor.getValue().getJobOpeningId()).isEqualTo("job-1");
        assertThat(captor.getValue().getSource()).isEqualTo("careers_page");
        assertThat(captor.getValue().getStage()).isEqualTo("APPLIED");
        assertThat(captor.getValue().getEmail()).isEqualTo("asha@example.com");
        assertThat(captor.getValue().getSummary()).isEqualTo("cover note");
        assertThat(response.ok()).isTrue();
        assertThat(response.applicationId()).isEqualTo("cand-9");
        assertThat(response.throttled()).isNull();
        verify(rlsBinder).bindCurrentTransaction("tenant-1");
    }

    @Test
    void listCareersUnknownSlugIsNotFoundCoded() {
        when(tenantRegistry.findBySlug("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.listPublicCareers("nope"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.errorCode()).isEqualTo(ErrorCodes.NOT_FOUND);
                    assertThat(ex.status()).isEqualTo(404);
                    assertThat(ex).hasMessageContaining("No company found");
                });
    }

    @Test
    void listCareersReturnsOnlyOpenJobsForResolvedTenant() {
        when(tenantRegistry.findBySlug("acme")).thenReturn(Optional.of(tenant()));
        when(jobRepository.findAllByTenantIdAndStatusOrderByPostedAtDesc(
                        "tenant-1", "OPEN", PageRequest.of(0, 200)))
                .thenReturn(new PageImpl<>(List.of(openJob())));

        PublicCareersResponseDTO response = service.listPublicCareers("acme");

        assertThat(response.tenant().slug()).isEqualTo("acme");
        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0).title()).isEqualTo("Backend Engineer");
        assertThat(response.rows().get(0).workMode()).isEqualTo("REMOTE");
        assertThat(response.rows().get(0).postedAt()).isEqualTo(NOW.toString());
        verify(rlsBinder).bindCurrentTransaction("tenant-1");
    }

    @Test
    void publicApplyDuplicateEmailIsRejected() {
        when(tenantRegistry.findBySlug("acme")).thenReturn(Optional.of(tenant()));
        when(jobRepository.findByIdAndTenantIdAndStatus("job-1", "tenant-1", "OPEN"))
                .thenReturn(Optional.of(openJob()));
        when(candidateRepository.existsByTenantIdAndJobOpeningIdAndEmail(
                        "tenant-1", "job-1", "asha@example.com"))
                .thenReturn(true);

        assertThatThrownBy(() -> service.applyToPublicCareers(
                        new CareersApplyRequest(
                                "acme", "job-1", "Asha Rao", "asha@example.com", null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(409);
                    assertThat(ex).hasMessageContaining("already exists");
                });
        verify(candidateRepository, never()).save(any());
    }
}
