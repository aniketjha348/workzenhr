package com.workzenhr.modules.lifecycle.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.domain.HrTaskTemplate;
import com.workzenhr.modules.lifecycle.domain.PreboardingFieldReview;
import com.workzenhr.modules.lifecycle.domain.PreboardingRecord;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import com.workzenhr.modules.lifecycle.infrastructure.PreboardingFieldReviewRepository;
import com.workzenhr.modules.lifecycle.infrastructure.PreboardingRecordRepository;
import com.workzenhr.platform.tenant.PreboardingHirePort;
import com.workzenhr.platform.tenant.MailPort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Preboarding (V14): invite token semantics, field review loop, verify gate, convert + seeding. */
class PreboardingServiceImplTest {

    private PreboardingRecordRepository recordRepository;
    private PreboardingFieldReviewRepository reviewRepository;
    private HrTaskRepository taskRepository;
    private HrTaskTemplateRepository templateRepository;
    private PreboardingHirePort hirePort;
    private PreboardingServiceImpl service;

    private static LifecycleActorContext ctx() {
        return new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");
    }

    @BeforeEach
    void setUp() {
        recordRepository = mock(PreboardingRecordRepository.class);
        reviewRepository = mock(PreboardingFieldReviewRepository.class);
        taskRepository = mock(HrTaskRepository.class);
        templateRepository = mock(HrTaskTemplateRepository.class);
        hirePort = mock(PreboardingHirePort.class);
        service = new PreboardingServiceImpl(recordRepository, reviewRepository, taskRepository,
                templateRepository, hirePort);
        when(recordRepository.save(any(PreboardingRecord.class))).thenAnswer(inv -> {
            PreboardingRecord r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId("pre-1");
            }
            return r;
        });
        when(reviewRepository.save(any(PreboardingFieldReview.class))).thenAnswer(inv -> {
            PreboardingFieldReview r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId("rev-1");
            }
            return r;
        });
        when(taskRepository.save(any(HrTask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(templateRepository.findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(
                any(), eq("ONBOARDING"))).thenReturn(List.of());
    }

    private static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Minimal submit body: token + bank/pan + updatedFields/response knobs. */
    private static PreboardingSubmitRequestDto submitBody(String token, String bankAccountNumber,
                                                          String pan, List<String> updatedFields,
                                                          String candidateResponse) {
        return new PreboardingSubmitRequestDto(
                token, null, null, null, null, null, null, null, null, null, null,
                null, null, "dept-eng", null, null, null, "FULL_TIME", "2026-08-03", null,
                "HDFC", bankAccountNumber, "HDFC0001", pan, null, null, null, null,
                updatedFields, candidateResponse);
    }

    private static PreboardingRecord record(String status, Instant inviteExpiresAt) {
        PreboardingRecord r = new PreboardingRecord();
        r.setId("pre-1");
        r.setTenantId("tenant-1");
        r.setFirstName("Asha");
        r.setLastName("Rao");
        r.setEmail("asha@example.com");
        r.setStatus(status);
        r.setInviteTokenHash(sha256("raw-token"));
        r.setInviteExpiresAt(inviteExpiresAt);
        r.setDepartmentId("dept-eng");
        r.setJoiningDate("2026-08-01");
        r.setCreatedAt(Instant.now());
        r.setUpdatedAt(Instant.now());
        return r;
    }

    private void stubFind(PreboardingRecord r) {
        when(recordRepository.findByIdAndTenantIdAndDeletedAtIsNull(r.getId(), "tenant-1"))
                .thenReturn(Optional.of(r));
    }

    @Test
    void inviteStoresOnlyHashAndReturnsRawTokenOnce() {
        PreboardingInviteResponseDto response = service.invite(ctx(),
                new PreboardingInviteRequestDto(
                        "cand-7", "Asha", "Rao", "asha@example.com", null, null, null,
                        "dept-eng", "desig-1", "emp-head", "loc-1", "CONTRACT", "2026-08-01",
                        new java.math.BigDecimal("75000")));

        String raw = response.inviteToken();
        assertNotNull(raw);
        assertTrue(raw.length() >= 32);
        ArgumentCaptor<PreboardingRecord> captor = ArgumentCaptor.forClass(PreboardingRecord.class);
        verify(recordRepository).save(captor.capture());
        PreboardingRecord saved = captor.getValue();
        assertEquals(sha256(raw), saved.getInviteTokenHash());
        assertTrue(!raw.equals(saved.getInviteTokenHash()));
        assertEquals("INVITED", saved.getStatus());
        assertEquals("hr@example.com", saved.getHrPartner());
        assertNotNull(saved.getInviteExpiresAt());
        // Hiring-handoff prefill: the opening's placement lands on the record.
        assertEquals("dept-eng", saved.getDepartmentId());
        assertEquals("desig-1", saved.getDesignationId());
        assertEquals("emp-head", saved.getManagerId());
        assertEquals("loc-1", saved.getLocationId());
        assertEquals("CONTRACT", saved.getEmploymentType());
        assertEquals("2026-08-01", saved.getJoiningDate());
        assertEquals(new java.math.BigDecimal("75000"), saved.getSalaryMonthly());
        assertEquals("INVITED", response.record().status());
    }

    @Test
    void submitWithWrongInviteTokenRejected403() {
        stubFind(record("INVITED", Instant.now().plusSeconds(86400)));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.submit(ctx(), "pre-1",
                submitBody("wrong-token", null, null, null, null)));
        assertEquals(403, ex.status());
        assertEquals("FORBIDDEN", ex.errorCode());
    }

    @Test
    void submitWithCorrectTokenStoresSensitiveAndDtoMasksToLast4() {
        stubFind(record("INVITED", Instant.now().plusSeconds(86400)));
        PreboardingResponseDto response = service.submit(ctx(), "pre-1",
                submitBody("raw-token", "123456789012", "ABCDE1234F", null, null));

        assertEquals("SUBMITTED", response.record().status());
        assertEquals("9012", response.record().bankAccountLast4());
        assertEquals("234F", response.record().panLast4());
        ArgumentCaptor<PreboardingRecord> captor = ArgumentCaptor.forClass(PreboardingRecord.class);
        verify(recordRepository).save(captor.capture());
        assertEquals("123456789012", captor.getValue().getBankAccountNumber());
        assertEquals("ABCDE1234F", captor.getValue().getPan());
    }

    @Test
    void flagFieldCreatesOpenReviewAndVerifyIsBlockedWhileOpen() {
        PreboardingRecord submitted = record("SUBMITTED", Instant.now().plusSeconds(86400));
        stubFind(submitted);
        when(reviewRepository.findByTenantIdAndPreboardingIdAndStatusAndDeletedAtIsNull(
                "tenant-1", "pre-1", "OPEN")).thenReturn(List.of());

        FieldReviewResponseDto flagged = service.flagField(ctx(), "pre-1",
                new PreboardingFlagFieldRequestDto("bankAccountNumber", "IFSC mismatch, please re-check"));
        assertEquals("OPEN", flagged.review().status());
        assertEquals("bankAccountNumber", flagged.review().fieldName());
        assertEquals("hr@example.com", flagged.review().raisedBy());

        when(reviewRepository.countByTenantIdAndPreboardingIdAndStatusAndDeletedAtIsNull(
                "tenant-1", "pre-1", "OPEN")).thenReturn(1L);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.verify(ctx(), "pre-1"));
        assertEquals(409, ex.status());
        assertTrue(ex.getMessage().contains("OPEN"));
    }

    @Test
    void resubmitStoresCandidateResponseResolveThenVerifySucceeds() {
        PreboardingRecord submitted = record("SUBMITTED", Instant.now().plusSeconds(86400));
        stubFind(submitted);
        PreboardingFieldReview review = new PreboardingFieldReview();
        review.setId("rev-1");
        review.setTenantId("tenant-1");
        review.setPreboardingId("pre-1");
        review.setFieldName("bankAccountNumber");
        review.setComment("Please re-check");
        review.setStatus("OPEN");
        when(reviewRepository.findByTenantIdAndPreboardingIdAndStatusAndDeletedAtIsNull(
                "tenant-1", "pre-1", "OPEN")).thenReturn(List.of(review));
        when(reviewRepository.findByIdAndTenantIdAndDeletedAtIsNull("rev-1", "tenant-1"))
                .thenReturn(Optional.of(review));

        service.submit(ctx(), "pre-1",
                submitBody(null, "999988887777", null, List.of("bankAccountNumber"), "Corrected account"));
        assertEquals("Corrected account", review.getCandidateResponse());

        FieldReviewResponseDto resolved = service.resolveReview(ctx(), "rev-1",
                new PreboardingResolveReviewRequestDto("Checked against passbook"));
        assertEquals("RESOLVED", resolved.review().status());
        assertEquals("hr@example.com", resolved.review().resolvedBy());
        assertEquals("Checked against passbook", resolved.review().resolutionNote());

        when(reviewRepository.countByTenantIdAndPreboardingIdAndStatusAndDeletedAtIsNull(
                "tenant-1", "pre-1", "OPEN")).thenReturn(0L);
        PreboardingResponseDto verified = service.verify(ctx(), "pre-1");
        assertEquals("VERIFIED", verified.record().status());
        assertEquals("hr@example.com", verified.record().verifiedBy());
        assertNotNull(verified.record().verifiedAt());
    }

    @Test
    void flaggingUnknownFieldRejected() {
        stubFind(record("SUBMITTED", Instant.now().plusSeconds(86400)));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.flagField(ctx(), "pre-1",
                new PreboardingFlagFieldRequestDto("nickname", "??")));
        assertEquals(400, ex.status());
    }

    @Test
    void convertWithoutHirePortAdapterAnswers503AndStaysVerified() {
        PreboardingServiceImpl noPort = new PreboardingServiceImpl(recordRepository, reviewRepository,
                taskRepository, templateRepository, (PreboardingHirePort) null);
        PreboardingRecord verified = record("VERIFIED", Instant.now().plusSeconds(86400));
        stubFind(verified);
        BusinessException ex = assertThrows(BusinessException.class, () -> noPort.convert(ctx(), "pre-1"));
        assertEquals(503, ex.status());
        assertEquals("VERIFIED", verified.getStatus());
    }

    @Test
    void convertSuccessLinksEmployeeAndSeedsScopedOnboardingTasksWithSnapshots() {
        PreboardingRecord verified = record("VERIFIED", Instant.now().plusSeconds(86400));
        stubFind(verified);
        when(hirePort.hireFromPreboarding(any())).thenReturn(Optional.of("emp-9"));

        HrTaskTemplate scopedIn = template("tpl-1", "dept-eng", null, 3, true, 2, null);
        HrTaskTemplate scopedOut = template("tpl-2", "dept-sales", null, 0, false, null, null);
        HrTaskTemplate wildcardDep = template("tpl-3", null, null, 5, false, null, "tpl-1");
        when(templateRepository.findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(
                "tenant-1", "ONBOARDING")).thenReturn(List.of(scopedIn, scopedOut, wildcardDep));

        AtomicLong seq = new AtomicLong();
        when(taskRepository.save(any(HrTask.class))).thenAnswer(inv -> {
            HrTask t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId("task-" + seq.incrementAndGet());
            }
            return t;
        });

        PreboardingResponseDto converted = service.convert(ctx(), "pre-1");

        assertEquals("CONVERTED", converted.record().status());
        assertEquals("emp-9", converted.record().linkedEmployeeId());
        assertNotNull(converted.record().convertedAt());

        ArgumentCaptor<HrTask> taskCaptor = ArgumentCaptor.forClass(HrTask.class);
        verify(taskRepository, org.mockito.Mockito.times(2)).save(taskCaptor.capture());
        HrTask first = taskCaptor.getAllValues().get(0);
        assertEquals("emp-9", first.getEmployeeId());
        assertEquals("tpl-1", first.getTemplateId());
        assertEquals(3, first.getTemplateVersionNo());
        assertEquals(Boolean.TRUE, first.getMandatory());
        assertEquals(2, first.getRemindBeforeDays());
        assertEquals("2026-08-04", first.getDueDate()); // joining 2026-08-01 + 3d
        HrTask second = taskCaptor.getAllValues().get(1);
        assertEquals("tpl-3", second.getTemplateId());
        assertEquals(first.getId(), second.getDependsOnTaskId());
    }

    private static HrTaskTemplate template(String id, String dept, String designation, int offsetDays,
                                           boolean mandatory, Integer remind, String dependsOnTemplateId) {
        HrTaskTemplate t = new HrTaskTemplate();
        t.setId(id);
        t.setTenantId("tenant-1");
        t.setKind("ONBOARDING");
        t.setTitle("Step " + id);
        t.setCategory("HR");
        t.setOffsetDays(offsetDays);
        t.setActive(true);
        t.setVersionNo(3);
        t.setDepartmentId(dept);
        t.setDesignationId(designation);
        t.setMandatory(mandatory);
        t.setRemindBeforeDays(remind);
        t.setDependsOnTemplateId(dependsOnTemplateId);
        return t;
    }

    @Test
    void expiredInviteReadsExpiredAndSubmitRefused() {
        PreboardingRecord invited = record("INVITED", Instant.now().minusSeconds(3600));
        stubFind(invited);
        when(reviewRepository.findByTenantIdAndPreboardingIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                "tenant-1", "pre-1")).thenReturn(List.of());

        PreboardingDetailResponseDto detail = service.getPreboarding(ctx(), "pre-1");
        assertEquals("EXPIRED", detail.record().status());

        BusinessException ex = assertThrows(BusinessException.class, () -> service.submit(ctx(), "pre-1",
                submitBody(null, null, null, null, null)));
        assertEquals(409, ex.status());
        assertEquals("EXPIRED", invited.getStatus());
    }

    @Test
    void reinviteRotatesTokenHash() {
        PreboardingRecord invited = record("INVITED", Instant.now().plusSeconds(3600));
        String oldHash = invited.getInviteTokenHash();
        stubFind(invited);
        PreboardingInviteResponseDto response = service.reinvite(ctx(), "pre-1");
        assertEquals(sha256(response.inviteToken()), invited.getInviteTokenHash());
        assertTrue(!oldHash.equals(invited.getInviteTokenHash()));
        assertTrue(invited.getInviteExpiresAt().isAfter(Instant.now()));
    }

    @Test
    void inviteAndReinviteEmailTheOneTimeLink() {
        MailPort mail = mock(MailPort.class);
        when(mail.send(any(MailPort.MailRequest.class))).thenReturn(MailPort.MailResult.sent());
        service.setMailPort(mail);
        service.setAppBaseUrl("https://app.workzenhr.in/");

        PreboardingInviteResponseDto invited = service.invite(ctx(),
                new PreboardingInviteRequestDto(
                        null, "Asha", null, "asha@example.com", null, null, null,
                        null, null, null, null, null, null, null));

        ArgumentCaptor<MailPort.MailRequest> sent = ArgumentCaptor.forClass(MailPort.MailRequest.class);
        verify(mail).send(sent.capture());
        assertEquals("asha@example.com", sent.getValue().to());
        assertEquals(MailPort.INVITATION, sent.getValue().category());
        assertTrue(sent.getValue().textBody().contains(
                "https://app.workzenhr.in/preboarding/pre-1#t=" + invited.inviteToken()));

        PreboardingRecord invitedRecord = record("INVITED", Instant.now().plusSeconds(3600));
        stubFind(invitedRecord);
        PreboardingInviteResponseDto reinvited = service.reinvite(ctx(), "pre-1");

        verify(mail, org.mockito.Mockito.times(2)).send(sent.capture());
        assertTrue(sent.getAllValues().stream()
                .anyMatch(request -> request.textBody().contains(reinvited.inviteToken())));
    }

    @Test
    void invitationMailFailuresNeverFailTheInvite() {
        MailPort mail = mock(MailPort.class);
        when(mail.send(any(MailPort.MailRequest.class)))
                .thenThrow(new IllegalStateException("smtp down"));
        service.setMailPort(mail);

        PreboardingInviteResponseDto response = service.invite(ctx(),
                new PreboardingInviteRequestDto(
                        null, "Asha", null, "asha@example.com", null, null, null,
                        null, null, null, null, null, null, null));

        assertNotNull(response.inviteToken());
    }

    @Test
    void convertDeclinedByAdapterAnswers503() {
        stubFind(record("VERIFIED", Instant.now().plusSeconds(86400)));
        when(hirePort.hireFromPreboarding(any())).thenReturn(Optional.empty());
        BusinessException ex = assertThrows(BusinessException.class, () -> service.convert(ctx(), "pre-1"));
        assertEquals(503, ex.status());
        verify(recordRepository, never()).save(any(PreboardingRecord.class));
    }
}
