package com.workzenhr.modules.recruitment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.recruitment.domain.JobOpening;
import com.workzenhr.modules.recruitment.domain.JobRequisition;
import com.workzenhr.modules.recruitment.infrastructure.JobOpeningRepository;
import com.workzenhr.modules.recruitment.infrastructure.JobRequisitionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RequisitionServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final Instant NOW = Instant.parse("2026-06-15T04:00:00Z");

    @Mock
    private JobRequisitionRepository requisitionRepository;

    @Mock
    private JobOpeningRepository jobRepository;

    private RequisitionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new RequisitionServiceImpl(
                requisitionRepository, jobRepository, Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    private JobActorContext ctx() {
        return new JobActorContext(TENANT, "hr@example.com", "HR");
    }

    private JobRequisition requisition(String status) {
        JobRequisition r = new JobRequisition();
        r.setId("r1");
        r.setTenantId(TENANT);
        r.setTitle("Backend Engineer");
        r.setDepartmentId("dept-1");
        r.setHeadcount(2);
        r.setBudgetMax(150000);
        r.setStatus(status);
        r.setCreatedAt(NOW);
        r.setUpdatedAt(NOW);
        return r;
    }

    @Test
    void createStartsPendingWithRequesterAndDefaults() {
        when(requisitionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RequisitionDTO dto = service.createRequisition(
                ctx(), new RequisitionCreateRequest("  Backend Engineer ", "dept-1", null, 120000, "  urgent "));

        ArgumentCaptor<JobRequisition> captor = ArgumentCaptor.forClass(JobRequisition.class);
        verify(requisitionRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("PENDING");
        assertThat(captor.getValue().getHeadcount()).isEqualTo(1);
        assertThat(captor.getValue().getTitle()).isEqualTo("Backend Engineer");
        assertThat(captor.getValue().getRequestedBy()).isEqualTo("hr@example.com");
        assertThat(captor.getValue().getNotes()).isEqualTo("urgent");
        assertThat(dto.status()).isEqualTo("PENDING");
    }

    @Test
    void approveCreatesOpenOpeningFromTheRequest() {
        JobRequisition requisition = requisition("PENDING");
        when(requisitionRepository.findByIdAndTenantId("r1", TENANT))
                .thenReturn(Optional.of(requisition));
        when(jobRepository.save(any())).thenAnswer(inv -> {
            JobOpening opening = inv.getArgument(0);
            opening.setId("job-9");
            return opening;
        });
        when(requisitionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RequisitionDTO dto = service.approveRequisition(
                ctx(), "r1", new RequisitionPatchRequest(null, null, null, null, "Budget ok", null));

        ArgumentCaptor<JobOpening> openingCaptor = ArgumentCaptor.forClass(JobOpening.class);
        verify(jobRepository).save(openingCaptor.capture());
        JobOpening opening = openingCaptor.getValue();
        assertThat(opening.getTenantId()).isEqualTo(TENANT);
        assertThat(opening.getTitle()).isEqualTo("Backend Engineer");
        assertThat(opening.getDepartmentId()).isEqualTo("dept-1");
        assertThat(opening.getOpenings()).isEqualTo(2);
        assertThat(opening.getMaxSalary()).isEqualTo(150000);
        assertThat(opening.getStatus()).isEqualTo("OPEN");

        assertThat(requisition.getStatus()).isEqualTo("APPROVED");
        assertThat(requisition.getJobOpeningId()).isEqualTo("job-9");
        assertThat(requisition.getDecidedBy()).isEqualTo("hr@example.com");
        assertThat(requisition.getDecidedAt()).isEqualTo(NOW);
        assertThat(requisition.getDecisionNote()).isEqualTo("Budget ok");
        assertThat(dto.status()).isEqualTo("APPROVED");
    }

    @Test
    void aDecidedRequisitionCannotBeApprovedTwice() {
        when(requisitionRepository.findByIdAndTenantId("r1", TENANT))
                .thenReturn(Optional.of(requisition("APPROVED")));

        assertThatThrownBy(() -> service.approveRequisition(ctx(), "r1", null))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(409);
                    assertThat(ex).hasMessageContaining("pending requisition");
                });
        verify(jobRepository, never()).save(any());
    }

    @Test
    void rejectRecordsTheDecisionAndNote() {
        JobRequisition requisition = requisition("PENDING");
        when(requisitionRepository.findByIdAndTenantId("r1", TENANT))
                .thenReturn(Optional.of(requisition));
        when(requisitionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.rejectRequisition(
                ctx(), "r1", new RequisitionPatchRequest(null, null, null, null, "Hiring freeze", null));

        assertThat(requisition.getStatus()).isEqualTo("REJECTED");
        assertThat(requisition.getDecisionNote()).isEqualTo("Hiring freeze");
        assertThat(requisition.getDecidedBy()).isEqualTo("hr@example.com");
    }

    @Test
    void onlyApprovedRequisitionsCanClose() {
        when(requisitionRepository.findByIdAndTenantId("r1", TENANT))
                .thenReturn(Optional.of(requisition("PENDING")));

        assertThatThrownBy(() -> service.closeRequisition(ctx(), "r1"))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.status()).isEqualTo(409));
    }

    @Test
    void unknownRequisitionIs404() {
        when(requisitionRepository.findByIdAndTenantId("r1", TENANT))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.patchRequisition(
                ctx(), "r1", new RequisitionPatchRequest("x", null, null, null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.status()).isEqualTo(404));
    }

    @Test
    void pendingRequisitionEditsRequestFields() {
        JobRequisition requisition = requisition("PENDING");
        when(requisitionRepository.findByIdAndTenantId("r1", TENANT))
                .thenReturn(Optional.of(requisition));
        when(requisitionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.patchRequisition(
                ctx(), "r1", new RequisitionPatchRequest("Staff Engineer", null, 3, 200000, null, "note"));

        assertThat(requisition.getTitle()).isEqualTo("Staff Engineer");
        assertThat(requisition.getHeadcount()).isEqualTo(3);
        assertThat(requisition.getBudgetMax()).isEqualTo(200000);
        assertThat(requisition.getNotes()).isEqualTo("note");
    }
}
