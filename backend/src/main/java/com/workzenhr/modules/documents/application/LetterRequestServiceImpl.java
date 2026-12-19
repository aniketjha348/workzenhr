package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.LetterRequest;
import com.workzenhr.modules.documents.domain.LetterTemplate;
import com.workzenhr.modules.documents.domain.DocumentSignatureRequest;
import com.workzenhr.modules.documents.infrastructure.DocumentSignatureRequestRepository;
import com.workzenhr.modules.documents.infrastructure.LetterRequestRepository;
import com.workzenhr.modules.documents.infrastructure.LetterTemplateRepository;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link LetterRequestService} — port of TS
 * {@code letter-request.service.server.ts} plus the decision/issue flow in
 * {@code letter-issue.service.server.ts}.
 *
 * <p>Status flow (TS enums, mirrored exactly): create → {@code PENDING};
 * approve/reject only from {@code PENDING} via the guarded
 * {@code decidePending} update (concurrent approve+reject cannot both apply);
 * issue to {@code ISSUED} only from {@code PENDING} (templates that do not
 * require approval) or {@code APPROVED} (approval-required templates must be
 * approved first) via the guarded {@code issuePendingOrApproved} update.
 *
 * <p><b>Serial generation (TS, mirrored):</b> per-year serial
 * {@code LTR-YYYY-####} where {@code ####} is the count of this tenant's
 * {@code ISSUED} requests in the current year + 1, zero-padded to 4. The
 * count+guarded-update is race-prone, so a unique-constraint violation on
 * {@code (tenantId, serialNumber)} retries with a fresh count up to 5 times
 * before surfacing {@code SERIAL_CONFLICT} (409). The template body is
 * rendered into an immutable snapshot with {@code {{placeholders}}} resolved
 * (unknown placeholders left untouched, as TS).
 *
 * <p><b>Deferred cross-module data (documented, not faked):</b> employee
 * designation/department/manager/dates/salary/code and employee-name
 * enrichment need the employees module, which this module must not import.
 * Those placeholders fall back to the TS missing-value dash ({@code \u2014},
 * exit date {@code Present}) and DTO {@code employeeName}/{@code employeeCode}
 * stay {@code null}; template enrichment ({@code templateName}/{@code kind}/
 * {@code requiresApproval}) is resolved from the template repository when
 * present. Employee notification on issue and tenant audits are likewise
 * deferred. The {@code letters:manage} gate on act is enforced in the
 * controller and again at the top of {@code actOnLetterRequest} here
 * (audit C-1); service-level rules (mine/all scoping, requester-or-manager
 * reads, approve-first gating) are enforced here.
 */
@Service
public class LetterRequestServiceImpl implements LetterRequestService {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)\\}\\}");
    private static final String MISSING = "\u2014";
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final LetterRequestRepository letterRequestRepository;
    private final LetterTemplateRepository letterTemplateRepository;
    private final EmployeeNotificationPort employeeNotificationPort;
    private final DocumentSignatureRequestRepository signatureRequestRepository;
    /** Optional employees-module profile facts (names, designation, dates) for letter rendering. */
    private EmployeeProfilePort employeeProfilePort;

    /** Legacy/unit-test constructor: no notification sink. */
    public LetterRequestServiceImpl(LetterRequestRepository letterRequestRepository,
                                    LetterTemplateRepository letterTemplateRepository) {
        this(letterRequestRepository, letterTemplateRepository, null, null);
    }

    /** Unit-test constructor: notification sink, no signature enrichment. */
    public LetterRequestServiceImpl(LetterRequestRepository letterRequestRepository,
                                    LetterTemplateRepository letterTemplateRepository,
                                    EmployeeNotificationPort employeeNotificationPort) {
        this(letterRequestRepository, letterTemplateRepository, employeeNotificationPort, null);
    }

    @Autowired
    public LetterRequestServiceImpl(LetterRequestRepository letterRequestRepository,
                                    LetterTemplateRepository letterTemplateRepository,
                                    EmployeeNotificationPort employeeNotificationPort,
                                    DocumentSignatureRequestRepository signatureRequestRepository) {
        this.letterRequestRepository = letterRequestRepository;
        this.letterTemplateRepository = letterTemplateRepository;
        this.employeeNotificationPort = employeeNotificationPort;
        this.signatureRequestRepository = signatureRequestRepository;
    }

    @Autowired(required = false)
    public void setEmployeeProfilePort(EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    /**
     * Best-effort in-app notification to the requesting employee (letter
     * issued / approved / rejected). Text is deliberately generic and never
     * includes letter content.
     */
    private void notifyRequester(LetterActorContext ctx, LetterRequest request, String status) {
        if (employeeNotificationPort == null || request.getEmployeeId() == null) {
            return;
        }
        try {
            employeeNotificationPort.notifyEmployee(new EmployeeNotification(
                    ctx.tenantId(), request.getEmployeeId(),
                    "Letter request " + status.toLowerCase(Locale.ROOT),
                    "Your letter request is now " + status.toLowerCase(Locale.ROOT) + ".",
                    "DOCUMENTS", "#/app/documents"));
        } catch (RuntimeException ignored) {
            // Notification is best-effort.
        }
    }

    // ------------------------------------------------------------------
    // List
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public LetterRequestListResponse listLetterRequests(LetterActorContext ctx, LetterRequestListQuery query) {
        String tenantId = LetterTemplateServiceImpl.requireTenant(ctx);
        int page = query == null || query.page() == null || query.page() < 1 ? 1 : query.page();
        int pageSize = query == null || query.pageSize() == null || query.pageSize() < 1 ? 20 : query.pageSize();
        if (pageSize > 100) {
            pageSize = 100;
        }
        PageRequest pageable = PageRequest.of(page - 1, pageSize);
        String status = query == null || query.status() == null || query.status().isBlank()
                ? null : query.status().trim();

        boolean all = query != null && "all".equals(query.scope())
                && LetterTemplateServiceImpl.hasPermission(ctx, "letters:manage");
        if (!all && (ctx.employeeId() == null || ctx.employeeId().isBlank())) {
            // TS "mine" without an employee profile: empty page, not an error.
            return new LetterRequestListResponse(List.of(), 0, page, pageSize);
        }

        Page<LetterRequest> result;
        if (all) {
            result = status != null
                    ? letterRequestRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, status, pageable)
                    : letterRequestRepository.findByTenantIdOrderByCreatedAtDesc(tenantId, pageable);
        } else if (status != null) {
            result = letterRequestRepository.findByTenantIdAndEmployeeIdAndStatusOrderByCreatedAtDesc(
                    tenantId, ctx.employeeId(), status, pageable);
        } else {
            result = letterRequestRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                    tenantId, ctx.employeeId(), pageable);
        }

        List<LetterRequestDTO> rows = new ArrayList<>();
        if (result != null && result.getContent() != null) {
            List<String> employeeIds = new ArrayList<>();
            for (LetterRequest request : result.getContent()) {
                if (request != null && request.getEmployeeId() != null) {
                    employeeIds.add(request.getEmployeeId());
                }
            }
            Map<String, EmployeeProfilePort.EmployeeProfile> profiles =
                    profilesById(tenantId, employeeIds);
            Map<String, DocumentSignatureRequest> signatures = signaturesFor(tenantId, result.getContent());
            for (LetterRequest request : result.getContent()) {
                if (request != null) {
                    rows.add(toDTO(tenantId, request,
                            findTemplateQuietly(request.getTemplateId(), tenantId), profiles,
                            signatures.get(request.getId())));
                }
            }
        }
        long total = result == null ? 0 : result.getTotalElements();
        return new LetterRequestListResponse(rows, total, page, pageSize);
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public LetterRequestDTO createLetterRequest(LetterActorContext ctx, String employeeId,
                                                LetterRequestCreateInput input) {
        String tenantId = LetterTemplateServiceImpl.requireTenant(ctx);
        if (employeeId == null || employeeId.isBlank()) {
            throw new BusinessException("Your account is not linked to an employee profile.");
        }
        if (input == null || input.templateId() == null || input.templateId().isBlank()) {
            throw new BusinessException("NOT_FOUND", 404, "Letter template not found.");
        }
        String note = input.note() == null ? null : input.note().trim();
        if (note != null && note.length() > 300) {
            throw new BusinessException("Note must be at most 300 characters.");
        }

        LetterTemplate template = findTemplate(input.templateId().trim(), tenantId);
        if (Boolean.FALSE.equals(template.getActive())) {
            throw new BusinessException("TEMPLATE_INACTIVE", 409,
                    "This letter template is inactive and not accepting requests.");
        }

        LetterRequest request = new LetterRequest();
        request.setTenantId(tenantId);
        request.setEmployeeId(employeeId);
        request.setTemplateId(template.getId() != null ? template.getId() : input.templateId().trim());
        request.setStatus("PENDING");
        request.setNote(note);
        Instant now = Instant.now();
        request.setCreatedAt(now);
        request.setUpdatedAt(now);

        LetterRequest saved = letterRequestRepository.save(request);
        if (saved != null) {
            request = saved;
        }
        return toDTO(tenantId, request, template, profilesById(tenantId, List.of(employeeId)), null);
    }

    // ------------------------------------------------------------------
    // Get
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public LetterRequestDTO getLetterRequest(LetterActorContext ctx, String id) {
        String tenantId = LetterTemplateServiceImpl.requireTenant(ctx);
        LetterRequest request = findRequest(id, tenantId);
        boolean own = request.getEmployeeId() != null && request.getEmployeeId().equals(ctx.employeeId());
        if (!own && !LetterTemplateServiceImpl.hasPermission(ctx, "letters:manage")) {
            // Null-safe TS !== comparison (a null ctx employeeId matches nothing).
            throw new BusinessException("FORBIDDEN", 403, "You can only view your own letter requests.");
        }
        return toDTO(tenantId, request, findTemplateQuietly(request.getTemplateId(), tenantId),
                profilesById(tenantId, List.of(request.getEmployeeId() == null ? "" : request.getEmployeeId())),
                signatureFor(tenantId, request.getId()));
    }

    // ------------------------------------------------------------------
    // Act: approve / reject / issue
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public LetterRequestDTO actOnLetterRequest(LetterActorContext ctx, String id, LetterRequestActionInput input) {
        LetterTemplateServiceImpl.requireLettersManage(ctx);
        String tenantId = LetterTemplateServiceImpl.requireTenant(ctx);
        if (input == null || input.action() == null || input.action().isBlank()) {
            throw new BusinessException("An action (approve, reject or issue) is required.");
        }
        String action = input.action().trim().toLowerCase(Locale.ROOT);
        if (!action.equals("approve") && !action.equals("reject") && !action.equals("issue")) {
            throw new BusinessException("Unknown letter request action: " + input.action());
        }
        String reviewNote = input.reviewNote();
        if (reviewNote != null && reviewNote.length() > 300) {
            throw new BusinessException("Review note must be at most 300 characters.");
        }

        LetterRequest request = findRequest(id, tenantId);
        Instant now = Instant.now();

        if (action.equals("approve") || action.equals("reject")) {
            return decide(ctx, tenantId, request, action.equals("approve"), reviewNote, now);
        }
        return issue(ctx, tenantId, request, reviewNote, now);
    }

    /** PENDING-only approve/reject via the guarded {@code decidePending} update (TS). */
    private LetterRequestDTO decide(LetterActorContext ctx, String tenantId, LetterRequest request,
                                    boolean approved, String reviewNote, Instant now) {
        if (!"PENDING".equals(request.getStatus())) {
            throw new BusinessException("NOT_PENDING", 409,
                    "Only pending letter requests can be approved or rejected.");
        }
        int applied = letterRequestRepository.decidePending(
                request.getId(), tenantId, approved ? "APPROVED" : "REJECTED",
                ctx.actorEmail(), now, reviewNote);
        if (applied != 1) {
            throw new BusinessException("NOT_PENDING", 409,
                    "This request was already decided; refresh and retry.");
        }
        LetterRequest updated = refetch(request.getId(), tenantId, request);
        reflectDecisionIfUnchanged(updated, approved ? "APPROVED" : "REJECTED",
                ctx.actorEmail(), now, reviewNote);
        notifyRequester(ctx, updated, approved ? "APPROVED" : "REJECTED");
        return toDTO(tenantId, updated, findTemplateQuietly(updated.getTemplateId(), tenantId),
                profilesById(tenantId, List.of(updated.getEmployeeId() == null ? "" : updated.getEmployeeId())),
                signatureFor(tenantId, updated.getId()));
    }

    /** Issue from PENDING (direct-issue templates) or APPROVED, with per-year serial (TS). */
    private LetterRequestDTO issue(LetterActorContext ctx, String tenantId, LetterRequest request,
                                   String reviewNote, Instant now) {
        if (!"PENDING".equals(request.getStatus()) && !"APPROVED".equals(request.getStatus())) {
            throw new BusinessException("NOT_ISSUABLE", 409,
                    "Only pending or approved letter requests can be issued.");
        }
        LetterTemplate template = findTemplate(request.getTemplateId(), tenantId);
        if ("PENDING".equals(request.getStatus()) && Boolean.TRUE.equals(template.getRequiresApproval())) {
            throw new BusinessException("APPROVAL_REQUIRED", 409,
                    "This letter template requires approval before it can be issued.");
        }

        int year = LocalDate.ofInstant(now, ZoneOffset.UTC).getYear();
        Instant yearStart = LocalDate.of(year, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant nextYearStart = LocalDate.of(year + 1, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant();
        // TS only overwrites reviewNote when provided; the guarded issue query
        // always assigns it, so preserve the current value when none is given.
        String effectiveReviewNote = reviewNote != null ? reviewNote : request.getReviewNote();

        String serialNumber = null;
        String letterBody = null;
        boolean issued = false;
        for (int attempt = 0; attempt < 5 && !issued; attempt++) {
            long issuedThisYear = letterRequestRepository
                    .countByTenantIdAndStatusAndIssuedAtBetween(tenantId, "ISSUED", yearStart, nextYearStart);
            serialNumber = String.format(Locale.ROOT, "LTR-%d-%04d", year, issuedThisYear + 1);
            letterBody = renderTemplate(template.getBody(), placeholderValues(ctx, request, serialNumber, now));
            try {
                int applied = letterRequestRepository.issuePendingOrApproved(
                        request.getId(), tenantId, letterBody, serialNumber, now,
                        ctx.actorEmail(), now, effectiveReviewNote);
                if (applied != 1) {
                    throw new BusinessException("NOT_ISSUABLE", 409,
                            "This request was already decided; refresh and retry.");
                }
                issued = true;
            } catch (DataIntegrityViolationException e) {
                // Serial taken concurrently (unique (tenantId, serialNumber)):
                // recompute with a fresh count instead of surfacing a conflict.
            }
        }
        if (!issued) {
            throw new BusinessException("SERIAL_CONFLICT", 409,
                    "Could not assign a unique serial number; please retry.");
        }

        LetterRequest updated = refetch(request.getId(), tenantId, request);
        reflectIssueIfUnchanged(updated, letterBody, serialNumber, now,
                ctx.actorEmail(), effectiveReviewNote);
        notifyRequester(ctx, updated, "ISSUED");
        return toDTO(tenantId, updated, template,
                profilesById(tenantId, List.of(updated.getEmployeeId() == null ? "" : updated.getEmployeeId())),
                signatureFor(tenantId, updated.getId()));
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private LetterRequest findRequest(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("NOT_FOUND", 404, "Letter request not found.");
        }
        return letterRequestRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Letter request not found."));
    }

    private LetterTemplate findTemplate(String templateId, String tenantId) {
        if (templateId == null || templateId.isBlank()) {
            throw new BusinessException("NOT_FOUND", 404, "Letter template not found.");
        }
        return letterTemplateRepository.findByIdAndTenantIdAndDeletedAtIsNull(templateId, tenantId)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Letter template not found."));
    }

    /** Template enrichment is best-effort: a deleted/missing template yields null enrichment, never a failure. */
    private LetterTemplate findTemplateQuietly(String templateId, String tenantId) {
        if (templateId == null || templateId.isBlank()) {
            return null;
        }
        try {
            Optional<LetterTemplate> found =
                    letterTemplateRepository.findByIdAndTenantIdAndDeletedAtIsNull(templateId, tenantId);
            return found == null ? null : found.orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private LetterRequest refetch(String id, String tenantId, LetterRequest fallback) {
        Optional<LetterRequest> found = letterRequestRepository.findByIdAndTenantId(id, tenantId);
        return found == null || found.isEmpty() ? fallback : found.get();
    }

    /**
     * After a guarded update the row is re-fetched (TS {@code find...OrThrow}).
     * Overlaying is a no-op in the real DB (the row already shows the decision);
     * it only materializes the decision when a caller/stub returns the stale
     * pre-update row, keeping the returned DTO truthful.
     */
    private static void reflectDecisionIfUnchanged(LetterRequest updated, String status,
                                                   String decidedBy, Instant decidedAt, String reviewNote) {
        if ("PENDING".equals(updated.getStatus())) {
            updated.setStatus(status);
            updated.setDecidedBy(decidedBy);
            updated.setDecidedAt(decidedAt);
            updated.setReviewNote(reviewNote);
        }
    }

    private static void reflectIssueIfUnchanged(LetterRequest updated, String letterBody, String serialNumber,
                                                Instant issuedAt, String decidedBy, String reviewNote) {
        if ("PENDING".equals(updated.getStatus()) || "APPROVED".equals(updated.getStatus())) {
            updated.setStatus("ISSUED");
            updated.setLetterBody(letterBody);
            updated.setSerialNumber(serialNumber);
            updated.setIssuedAt(issuedAt);
            updated.setDecidedBy(decidedBy);
            updated.setDecidedAt(issuedAt);
            updated.setReviewNote(reviewNote);
        }
    }

    /**
     * TS {@code letter-issue} placeholder values. Employee-sourced fields are
     * employees-module data and fall back to the TS missing-value dash until
     * that integration lands; {@code exitDate} mirrors the TS {@code Present}
     * fallback for employees still with the organisation.
     */
    private Map<String, String> placeholderValues(LetterActorContext ctx, LetterRequest request,
                                                  String serialNumber, Instant now) {
        EmployeeProfilePort.EmployeeProfile profile = profileById(ctx.tenantId(), request.getEmployeeId());
        Map<String, String> values = new LinkedHashMap<>();
        values.put("employeeName", profileText(profile == null ? null : profile.displayName()));
        values.put("employeeCode", profileText(profile == null ? null : profile.employeeCode()));
        values.put("designation", profileText(profile == null ? null : profile.designation()));
        values.put("department", profileText(profile == null ? null : profile.departmentName()));
        values.put("joiningDate", profileText(profile == null ? null : profile.joiningDate()));
        values.put("exitDate", profile != null && notBlank(profile.exitDate())
                ? profile.exitDate() : "Present");
        values.put("managerName", profileText(profile == null ? null : profile.managerName()));
        values.put("companyName", ctx.tenantName() == null || ctx.tenantName().isBlank()
                ? MISSING : ctx.tenantName());
        values.put("date", LocalDate.ofInstant(now, ZoneOffset.UTC).format(DATE_FORMAT));
        values.put("salaryMonthly", profile == null || profile.salaryMonthly() == null
                ? MISSING : profile.salaryMonthly().stripTrailingZeros().toPlainString());
        values.put("serialNumber", serialNumber);
        return values;
    }

    private EmployeeProfilePort.EmployeeProfile profileById(String tenantId, String employeeId) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeId == null || employeeId.isBlank()) {
            return null;
        }
        try {
            return employeeProfilePort.profileById(tenantId, employeeId).orElse(null);
        } catch (RuntimeException ignored) {
            // Profile lookup is enrichment: a failing lookup degrades to the missing-value dash.
            return null;
        }
    }

    private Map<String, EmployeeProfilePort.EmployeeProfile> profilesById(String tenantId,
                                                                         Iterable<String> employeeIds) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank() || employeeIds == null) {
            return Map.of();
        }
        try {
            Map<String, EmployeeProfilePort.EmployeeProfile> found =
                    employeeProfilePort.profilesById(tenantId, employeeIds);
            return found == null ? Map.of() : found;
        } catch (RuntimeException ignored) {
            return Map.of();
        }
    }

    private static String profileText(String value) {
        return notBlank(value) ? value : MISSING;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    /** TS {@code body.replace(/\{\{(\w+)\}\}/g, ...)}: unknown placeholders are left untouched. */
    static String renderTemplate(String body, Map<String, String> values) {
        if (body == null) {
            return null;
        }
        Matcher matcher = PLACEHOLDER.matcher(body);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            String replacement = values != null && values.containsKey(key) ? values.get(key) : matcher.group(0);
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement == null ? "" : replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    static LetterRequestDTO toDTO(LetterRequest request, LetterTemplate template) {
        return toDTO(request, template, null, null);
    }

    private LetterRequestDTO toDTO(String tenantId, LetterRequest request, LetterTemplate template,
                                   Map<String, EmployeeProfilePort.EmployeeProfile> profiles,
                                   DocumentSignatureRequest signature) {
        EmployeeProfilePort.EmployeeProfile profile = request == null || request.getEmployeeId() == null
                ? null : profiles.get(request.getEmployeeId());
        return toDTO(request, template, profile, signature);
    }

    private static LetterRequestDTO toDTO(LetterRequest request, LetterTemplate template,
                                          EmployeeProfilePort.EmployeeProfile profile,
                                          DocumentSignatureRequest signature) {
        return new LetterRequestDTO(
                request.getId(),
                request.getEmployeeId(),
                profile == null || profile.displayName() == null || profile.displayName().isBlank()
                        ? null : profile.displayName(),
                profile == null ? null : profile.employeeCode(),
                request.getTemplateId(),
                template == null ? null : template.getName(),
                template == null ? null : template.getKind(),
                template == null ? null : template.getRequiresApproval(),
                request.getStatus(),
                request.getNote(),
                request.getDecidedBy(),
                request.getDecidedAt() == null ? null : request.getDecidedAt().toString(),
                request.getReviewNote(),
                request.getLetterBody(),
                request.getSerialNumber(),
                request.getIssuedAt() == null ? null : request.getIssuedAt().toString(),
                request.getCreatedAt() == null ? null : request.getCreatedAt().toString(),
                signature == null ? null : signature.getStatus(),
                signature == null ? null : signature.getId(),
                signature == null ? null : signature.getEnvelopeId());
    }

    /** Signature enrichment is best-effort: a missing envelope repo or row yields null fields. */
    private DocumentSignatureRequest signatureFor(String tenantId, String letterRequestId) {
        if (signatureRequestRepository == null || tenantId == null || letterRequestId == null) {
            return null;
        }
        try {
            return signatureRequestRepository
                    .findFirstByTenantIdAndLetterRequestIdOrderByCreatedAtDesc(tenantId, letterRequestId)
                    .orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Map<String, DocumentSignatureRequest> signaturesFor(String tenantId, List<LetterRequest> requests) {
        if (signatureRequestRepository == null || tenantId == null || requests == null || requests.isEmpty()) {
            return Map.of();
        }
        List<String> ids = requests.stream()
                .filter(request -> request != null && request.getId() != null)
                .map(LetterRequest::getId)
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, DocumentSignatureRequest> byLetter = new java.util.LinkedHashMap<>();
            for (DocumentSignatureRequest signature : signatureRequestRepository
                    .findByTenantIdAndLetterRequestIdInOrderByCreatedAtDesc(tenantId, ids)) {
                byLetter.putIfAbsent(signature.getLetterRequestId(), signature);
            }
            return byLetter;
        } catch (RuntimeException e) {
            return Map.of();
        }
    }
}
