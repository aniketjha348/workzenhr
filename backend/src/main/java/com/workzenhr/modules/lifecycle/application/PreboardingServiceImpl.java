package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.infrastructure.TenantRlsBinder;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.domain.HrTaskTemplate;
import com.workzenhr.modules.lifecycle.domain.PreboardingFieldReview;
import com.workzenhr.modules.lifecycle.domain.PreboardingRecord;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import com.workzenhr.modules.lifecycle.infrastructure.PreboardingFieldReviewRepository;
import com.workzenhr.modules.lifecycle.infrastructure.PreboardingRecordRepository;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.PreboardingHirePort;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Preboarding capture + field review + conversion (V14).
 *
 * <p>Invite-token semantics mirror auth email verification: raw token once
 * (invite/reinvite responses only), SHA-256 hash at rest, constant-time
 * compare. Delivery is out-of-band (no mail sender wired in this slice) —
 * HR hands the token to the candidate. The public candidate endpoints
 * (B10, {@code /api/v1/public/preboarding/**}) REQUIRE that token via the
 * {@code X-Preboarding-Token} header and share the {@link #submitOnRecord}
 * core with the HR-recorded submit under {@code lifecycle:manage} (which
 * MAY also carry the token, verified when supplied).</p>
 *
 * <p>Conversion goes through {@link PreboardingHirePort} (employees-owned
 * adapter, integration point): no adapter or a declined hire fails honestly
 * with 503 and the record stays VERIFIED (CandidateHirePort precedent). On
 * success the scoped ONBOARDING templates seed the new employee's checklist
 * with version/mandatory/reminder snapshots frozen onto each task. Pure
 * decisions live in the package-private supports instantiated below; this
 * facade keeps the transactions and every repository write, in order.</p>
 */
@Service
public class PreboardingServiceImpl implements PreboardingService {

    static final int DEFAULT_INVITE_VALIDITY_DAYS = 7;

    /** Payload fields HR may flag for correction (allowlist: {@link PreboardingReviewSupport}). */
    static final Set<String> FLAGABLE_FIELDS = PreboardingReviewSupport.FLAGABLE_FIELDS;

    private final PreboardingRecordRepository recordRepository;
    private final PreboardingFieldReviewRepository reviewRepository;
    private final HrTaskRepository taskRepository;
    private final HrTaskTemplateRepository templateRepository;
    private final PreboardingHirePort hirePort;
    private final PreboardingReviewSupport reviewSupport;
    private final PreboardingConvertSupport convertSupport;
    private final PreboardingViewSupport viewSupport;
    /** Optional RLS binder: present in production, null in plain unit tests. */
    private final TenantRlsBinder rlsBinder;
    /** Optional invitation mail; absent in minimal/test wiring. */
    private MailPort mailPort;
    private String appBaseUrl = "";
    private static final Logger log = LoggerFactory.getLogger(PreboardingServiceImpl.class);

    @Autowired
    public PreboardingServiceImpl(PreboardingRecordRepository recordRepository,
                                  PreboardingFieldReviewRepository reviewRepository,
                                  HrTaskRepository taskRepository,
                                  HrTaskTemplateRepository templateRepository,
                                  ObjectProvider<PreboardingHirePort> hirePortProvider,
                                  ObjectProvider<TenantRlsBinder> rlsBinderProvider) {
        this(recordRepository, reviewRepository, taskRepository, templateRepository,
                hirePortProvider == null ? null : hirePortProvider.getIfAvailable(), rlsBinderProvider);
    }

    /** Test/legacy construction: hire port may be null (= conversion answers 503). */
    public PreboardingServiceImpl(PreboardingRecordRepository recordRepository,
                                  PreboardingFieldReviewRepository reviewRepository,
                                  HrTaskRepository taskRepository,
                                  HrTaskTemplateRepository templateRepository,
                                  PreboardingHirePort hirePort) {
        this(recordRepository, reviewRepository, taskRepository, templateRepository, hirePort, null);
    }

    private PreboardingServiceImpl(PreboardingRecordRepository recordRepository,
                                   PreboardingFieldReviewRepository reviewRepository,
                                   HrTaskRepository taskRepository,
                                   HrTaskTemplateRepository templateRepository,
                                   PreboardingHirePort hirePort,
                                   ObjectProvider<TenantRlsBinder> rlsBinderProvider) {
        this.recordRepository = recordRepository;
        this.reviewRepository = reviewRepository;
        this.taskRepository = taskRepository;
        this.templateRepository = templateRepository;
        this.hirePort = hirePort;
        this.reviewSupport = new PreboardingReviewSupport();
        this.convertSupport = new PreboardingConvertSupport();
        this.viewSupport = new PreboardingViewSupport();
        this.rlsBinder = rlsBinderProvider == null ? null : rlsBinderProvider.getIfAvailable();
    }

    @Override
    @Transactional(readOnly = true)
    public PreboardingListResponseDto listPreboarding(LifecycleActorContext ctx) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        List<PreboardingRecord> rows = recordRepository
                .findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenantId, Pageable.ofSize(100));
        List<PreboardingDto> dtos = new ArrayList<>();
        if (rows != null) {
            for (PreboardingRecord row : rows) {
                if (row != null) {
                    dtos.add(toDTO(row, tenantId));
                }
            }
        }
        return new PreboardingListResponseDto(dtos);
    }

    @Override
    @Transactional(readOnly = true)
    public PreboardingDetailResponseDto getPreboarding(LifecycleActorContext ctx, String id) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        PreboardingRecord record = findById(id, tenantId);
        List<PreboardingFieldReview> reviews = reviewRepository == null ? List.of()
                : reviewRepository.findByTenantIdAndPreboardingIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                        tenantId, record.getId());
        List<FieldReviewDto> dtos = new ArrayList<>();
        if (reviews != null) {
            for (PreboardingFieldReview review : reviews) {
                if (review != null) {
                    dtos.add(viewSupport.toReviewDTO(review));
                }
            }
        }
        return new PreboardingDetailResponseDto(toDTO(record, tenantId), dtos);
    }

    /** Optional invitation mail transport (foundation MailPort). */
    @Autowired(required = false)
    public void setMailPort(MailPort mailPort) {
        this.mailPort = mailPort;
    }

    /** Public app origin used for the one-time preboarding link ("" = token-only mail). */
    @Value("${workzenhr.mail.verification.base-url:}")
    public void setAppBaseUrl(String appBaseUrl) {
        this.appBaseUrl = appBaseUrl == null ? "" : appBaseUrl.trim();
    }

    /**
     * Best-effort invitation mail carrying the one-time token (link uses the
     * URL fragment, so the token never reaches server logs). The raw token is
     * never logged; a mail failure never fails the invite.
     */
    private void sendInviteMail(PreboardingRecord record, String rawToken) {
        if (mailPort == null || record == null || record.getEmail() == null
                || record.getEmail().isBlank() || rawToken == null) {
            return;
        }
        try {
            String base = appBaseUrl;
            while (base.endsWith("/")) {
                base = base.substring(0, base.length() - 1);
            }
            String link = base.isEmpty()
                    ? null
                    : base + "/preboarding/" + record.getId() + "#t="
                            + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
            String name = record.getFirstName() == null || record.getFirstName().isBlank()
                    ? "there" : record.getFirstName().trim();
            String text = "Hi " + name + ",\n\n"
                    + "WorkZen HR has invited you to complete your preboarding details.\n\n"
                    + (link == null
                            ? "Use this one-time token:\n" + rawToken + "\n"
                            : "Open this one-time link:\n" + link + "\n\nOr use this token:\n"
                                    + rawToken + "\n")
                    + "\nThis invitation is valid until " + record.getInviteExpiresAt()
                    + ". Do not share it.";
            MailPort.MailResult result = mailPort.send(new MailPort.MailRequest(
                    record.getTenantId(), record.getEmail(),
                    "Complete your WorkZenHR preboarding", null, text, MailPort.INVITATION));
            if (result == null || !result.isSent()) {
                log.warn("Preboarding invitation mail not sent tenant={} record={} status={}",
                        record.getTenantId(), record.getId(),
                        result == null ? "NO_RESULT" : result.status());
            }
        } catch (RuntimeException ex) {
            log.warn("Preboarding invitation mail failed tenant={} record={} error={}",
                    record.getTenantId(), record.getId(), ex.getClass().getSimpleName());
        }
    }

    @Override
    @Transactional
    public PreboardingInviteResponseDto invite(LifecycleActorContext ctx, PreboardingInviteRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        if (body == null || body.firstName() == null || body.firstName().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Candidate first name is required.");
        }
        PreboardingRecord record = new PreboardingRecord();
        record.setTenantId(tenantId);
        record.setCandidateRef(body.candidateRef());
        record.setFirstName(body.firstName().trim());
        record.setLastName(body.lastName());
        record.setEmail(body.email());
        record.setPhone(body.phone());
        record.setStatus("INVITED");
        record.setBgvStatus("NOT_STARTED");
        record.setCountry("India");
        // Org placement carried over from the hiring handoff (all optional):
        // the candidate should not re-enter what the opening already knows.
        record.setEmploymentType(body.employmentType() != null ? body.employmentType() : "FULL_TIME");
        record.setDepartmentId(body.departmentId());
        record.setDesignationId(body.designationId());
        record.setManagerId(body.managerId());
        record.setLocationId(body.locationId());
        record.setJoiningDate(body.joiningDate());
        record.setSalaryMonthly(body.salaryMonthly());
        record.setHrPartner(body.hrPartner() != null ? body.hrPartner() : ctx.actorEmail());
        String rawToken = PreboardingInviteTokens.generateRawToken();
        record.setInviteTokenHash(PreboardingInviteTokens.hash(rawToken));
        int days = body.expiresInDays() != null ? body.expiresInDays() : DEFAULT_INVITE_VALIDITY_DAYS;
        record.setInviteExpiresAt(Instant.now().plus(Duration.ofDays(days)));
        PreboardingRecord saved = recordRepository.save(record);
        PreboardingRecord persisted = saved != null ? saved : record;
        sendInviteMail(persisted, rawToken);
        return new PreboardingInviteResponseDto(toDTO(persisted, tenantId), rawToken);
    }

    @Override
    @Transactional
    public PreboardingInviteResponseDto reinvite(LifecycleActorContext ctx, String id) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        PreboardingRecord record = findById(id, tenantId);
        if ("VERIFIED".equals(record.getStatus()) || "CONVERTED".equals(record.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A " + record.getStatus() + " preboarding record cannot be re-invited.");
        }
        boolean wasExpired = "EXPIRED".equals(viewSupport.effectiveStatus(record, Instant.now()));
        String rawToken = PreboardingInviteTokens.generateRawToken();
        record.setInviteTokenHash(PreboardingInviteTokens.hash(rawToken));
        record.setInviteExpiresAt(Instant.now().plus(Duration.ofDays(DEFAULT_INVITE_VALIDITY_DAYS)));
        if (wasExpired) {
            record.setStatus("INVITED");
        }
        PreboardingRecord saved = recordRepository.save(record);
        PreboardingRecord persisted = saved != null ? saved : record;
        sendInviteMail(persisted, rawToken);
        return new PreboardingInviteResponseDto(toDTO(persisted, tenantId), rawToken);
    }

    @Override
    @Transactional
    public PreboardingResponseDto submit(LifecycleActorContext ctx, String id, PreboardingSubmitRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        PreboardingRecord record = findById(id, tenantId);
        return submitOnRecord(record, tenantId, body);
    }

    /**
     * Shared submit core for the HR-recorded and public paths: materializes
     * lazy EXPIRED, accepts only INVITED/SUBMITTED (409 otherwise), verifies
     * a supplied invite token when present (403), applies the payload and
     * stamps SUBMITTED. The public path additionally REQUIRES the header
     * token before reaching this core (see {@link #submitPublic}).
     */
    PreboardingResponseDto submitOnRecord(PreboardingRecord record, String tenantId,
                                          PreboardingSubmitRequestDto body) {
        materializeIfExpired(record);
        if (!"INVITED".equals(record.getStatus()) && !"SUBMITTED".equals(record.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Submissions are only accepted while INVITED/SUBMITTED (current status: "
                            + record.getStatus() + ").");
        }
        viewSupport.verifySuppliedInviteToken(record, body != null ? body.inviteToken() : null);
        if (body != null) {
            viewSupport.applySubmitPayload(record, body);
        }
        record.setStatus("SUBMITTED");
        record.setSubmittedAt(Instant.now());
        PreboardingRecord saved = recordRepository.save(record);
        PreboardingRecord persisted = saved != null ? saved : record;
        applyCandidateResponses(tenantId, persisted, body);
        return new PreboardingResponseDto(toDTO(persisted, tenantId));
    }

    /**
     * Public candidate submit (B10): the record is resolved by id alone (no
     * session/tenant) and the {@code X-Preboarding-Token} header is REQUIRED
     * — blank or mismatched tokens answer 403 before any state disclosure.
     * The verified header token is then carried into the shared
     * {@link #submitOnRecord} core as the body's invite token.
     */
    @Transactional
    public PublicPreboardingView submitPublic(String id, String rawToken, PreboardingSubmitRequestDto body) {
        PreboardingRecord record = findByIdUnscoped(id);
        viewSupport.verifyRequiredInviteToken(record, rawToken);
        // Credential verified: every subsequent query/write is RLS-restricted to the record's tenant.
        bindTenantRls(record.getTenantId());
        submitOnRecord(record, record.getTenantId(), viewSupport.withInviteToken(body, rawToken));
        return viewSupport.toPublicView(record, publicReviews(record));
    }

    /**
     * Public candidate view (B10): the fields the candidate needs to render
     * and pre-fill the form. Sensitive bank/PAN values appear ONLY as the
     * same last-4 display values the HR DTO exposes; internal ids
     * (candidateRef, department/designation/manager/location ids,
     * linkedEmployeeId, hrPartner) are excluded.
     */
    @Transactional(readOnly = true)
    public PublicPreboardingView viewPublicPreboarding(String id, String rawToken) {
        PreboardingRecord record = findByIdUnscoped(id);
        viewSupport.verifyRequiredInviteToken(record, rawToken);
        bindTenantRls(record.getTenantId());
        return viewSupport.toPublicView(record, publicReviews(record));
    }

    /** Field reviews for the candidate-facing public view (never null). */
    private List<PreboardingFieldReview> publicReviews(PreboardingRecord record) {
        if (reviewRepository == null) {
            return List.of();
        }
        return reviewRepository.findByTenantIdAndPreboardingIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                record.getTenantId(), record.getId());
    }

    /** Switches the open transaction to the tenant's RLS scope (no-op without a binder in unit tests). */
    private void bindTenantRls(String tenantId) {
        if (rlsBinder != null) {
            rlsBinder.bindCurrentTransaction(tenantId);
        }
    }

    /** Minimal public preboarding view (masked sensitive fields — last-4 only; UAN/ESI/PF never returned, mirroring {@link PreboardingDto}). */
    public record PublicPreboardingView(
            String firstName,
            String lastName,
            String email,
            String phone,
            String dateOfBirth,
            String gender,
            String address,
            String city,
            String state,
            String country,
            String pincode,
            String emergencyContactName,
            String emergencyContactPhone,
            String employmentType,
            String joiningDate,
            java.math.BigDecimal salaryMonthly,
            String bankName,
            String bankAccountLast4,
            String ifscCode,
            String panLast4,
            String status,
            Instant inviteExpiresAt,
            Instant submittedAt,
            List<PublicFieldReviewDto> reviews) {
    }

    @Override
    @Transactional
    public FieldReviewResponseDto flagField(LifecycleActorContext ctx, String id,
                                            PreboardingFlagFieldRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        PreboardingRecord record = findById(id, tenantId);
        materializeIfExpired(record);
        reviewSupport.assertSubmittedForFlag(record);
        reviewSupport.assertFlaggableField(body);
        if (reviewRepository != null) {
            List<PreboardingFieldReview> open = reviewRepository
                    .findByTenantIdAndPreboardingIdAndStatusAndDeletedAtIsNull(tenantId, record.getId(), "OPEN");
            reviewSupport.assertNoOpenDuplicate(body.fieldName(), open);
        }
        PreboardingFieldReview review = reviewSupport.newOpenReview(tenantId, record.getId(),
                body.fieldName(), body.comment(), ctx.actorEmail());
        PreboardingFieldReview saved = reviewRepository == null ? review : reviewRepository.save(review);
        return new FieldReviewResponseDto(viewSupport.toReviewDTO(saved != null ? saved : review));
    }

    @Override
    @Transactional
    public FieldReviewResponseDto resolveReview(LifecycleActorContext ctx, String reviewId,
                                                PreboardingResolveReviewRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        if (reviewId == null || reviewId.isBlank() || reviewRepository == null) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Field review not found.");
        }
        PreboardingFieldReview review = reviewRepository.findByIdAndTenantIdAndDeletedAtIsNull(reviewId, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Field review not found."));
        reviewSupport.assertOpen(review);
        reviewSupport.applyResolution(review, ctx.actorEmail(), body != null ? body.comment() : null);
        PreboardingFieldReview saved = reviewRepository.save(review);
        return new FieldReviewResponseDto(viewSupport.toReviewDTO(saved != null ? saved : review));
    }

    @Override
    @Transactional
    public PreboardingResponseDto verify(LifecycleActorContext ctx, String id) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        PreboardingRecord record = findById(id, tenantId);
        materializeIfExpired(record);
        convertSupport.assertSubmittedForVerify(record);
        long open = openReviewCount(tenantId, record.getId());
        convertSupport.assertNoOpenReviews(open, "verify");
        convertSupport.assertCandidateIdentityPresent(record);
        record.setStatus("VERIFIED");
        record.setVerifiedAt(Instant.now());
        record.setVerifiedBy(ctx.actorEmail());
        PreboardingRecord saved = recordRepository.save(record);
        return new PreboardingResponseDto(toDTO(saved != null ? saved : record, tenantId));
    }

    @Override
    @Transactional
    public PreboardingResponseDto convert(LifecycleActorContext ctx, String id) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        PreboardingRecord record = findById(id, tenantId);
        convertSupport.assertVerifiedForConvert(record);
        long open = openReviewCount(tenantId, record.getId());
        convertSupport.assertNoOpenReviews(open, "convert");
        if (hirePort == null) {
            throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 503,
                    "Converting a verified preboarding record to an employee is not configured "
                            + "in this deployment (employees adapter for PreboardingHirePort missing).");
        }
        String employeeId = hirePort.hireFromPreboarding(convertSupport.toHireNotice(record))
                .orElseThrow(() -> new BusinessException(ErrorCodes.INTERNAL_ERROR, 503,
                        "The employee record could not be created for this preboarding record "
                                + "(duplicate email or invalid candidate details)."));
        record.setLinkedEmployeeId(employeeId);
        record.setStatus("CONVERTED");
        record.setConvertedAt(Instant.now());
        PreboardingRecord saved = recordRepository.save(record);
        PreboardingRecord persisted = saved != null ? saved : record;
        seedOnboardingTasks(tenantId, persisted);
        return new PreboardingResponseDto(toDTO(persisted, tenantId));
    }

    /** Seed scoped ONBOARDING tasks for the converted employee (snapshot semantics). */
    private void seedOnboardingTasks(String tenantId, PreboardingRecord record) {
        if (templateRepository == null || taskRepository == null || record.getLinkedEmployeeId() == null) {
            return;
        }
        List<HrTaskTemplate> templates = templateRepository
                .findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(tenantId, "ONBOARDING");
        if (templates == null || templates.isEmpty()) {
            return;
        }
        PreboardingConvertSupport.OnboardingSeedPlan plan = convertSupport.newSeedPlan(tenantId, record, templates);
        PreboardingConvertSupport.PlannedSeedTask planned;
        while ((planned = plan.nextTask()) != null) {
            HrTask saved = taskRepository.save(planned.task());
            plan.registerSaved(planned, saved);
        }
    }

    /** Resubmit: store the candidate response on OPEN reviews for the corrected fields. */
    private void applyCandidateResponses(String tenantId, PreboardingRecord record,
                                         PreboardingSubmitRequestDto body) {
        if (reviewRepository == null || !reviewSupport.carriesCandidateResponse(body)) {
            return;
        }
        List<PreboardingFieldReview> open = reviewRepository
                .findByTenantIdAndPreboardingIdAndStatusAndDeletedAtIsNull(tenantId, record.getId(), "OPEN");
        for (PreboardingFieldReview review : reviewSupport.matchingOpenReviews(open, body.updatedFields())) {
            review.setCandidateResponse(body.candidateResponse());
            reviewRepository.save(review);
        }
    }

    private void materializeIfExpired(PreboardingRecord record) {
        if ("EXPIRED".equals(viewSupport.effectiveStatus(record, Instant.now()))
                && !"EXPIRED".equals(record.getStatus())) {
            record.setStatus("EXPIRED");
            recordRepository.save(record);
        }
    }

    private long openReviewCount(String tenantId, String preboardingId) {
        if (reviewRepository == null || preboardingId == null) {
            return 0;
        }
        return reviewRepository.countByTenantIdAndPreboardingIdAndStatusAndDeletedAtIsNull(
                tenantId, preboardingId, "OPEN");
    }

    private PreboardingRecord findById(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Preboarding record not found.");
        }
        return recordRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Preboarding record not found."));
    }

    /** Public lookup by id alone (invite-token possession is the credential); soft-deleted rows read as absent. */
    private PreboardingRecord findByIdUnscoped(String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Preboarding record not found.");
        }
        return recordRepository.findById(id)
                .filter(record -> record.getDeletedAt() == null)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Preboarding record not found."));
    }

    PreboardingDto toDTO(PreboardingRecord r, String tenantId) {
        return viewSupport.toDTO(r, openReviewCount(tenantId, r.getId()));
    }
}
