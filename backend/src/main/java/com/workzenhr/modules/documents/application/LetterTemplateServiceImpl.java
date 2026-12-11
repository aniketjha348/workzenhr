package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.LetterTemplate;
import com.workzenhr.modules.documents.infrastructure.LetterRequestRepository;
import com.workzenhr.modules.documents.infrastructure.LetterTemplateRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link LetterTemplateService} �?" port of TS
 * {@code letter-template.service.server.ts}.
 *
 * <p>Rules mirrored from TS: list shows managers ({@code letters:manage}) all
 * templates and other members active ones only; create/patch validate per the
 * zod schemas (name 2..80 trimmed, kind enum, body 10..8000 with at least one
 * {@code {{placeholder}}}, patch requires at least one field), with
 * {@code requiresApproval}/{@code active} defaulting to true; duplicate names
 * per tenant surface as {@code DUPLICATE_NAME} (409) �?" TS relies on the
 * partial unique index {@code (tenantId, name) WHERE deletedAt IS NULL} and
 * maps {@code P2002}, here the name is checked against the tenant's live
 * templates (finder/exists query plus the ordered list as backstop) and a
 * {@link DataIntegrityViolationException} from {@code save} (concurrent
 * create racing the partial index) maps to the same 409.
 *
 * <p>Delete is a soft delete ({@code deletedAt}) refused with
 * {@code TEMPLATE_IN_USE} (409) while any letter request references the
 * template, exactly as TS (an FK violation racing the count maps to the same
 * conflict). The {@code letters:manage} gate is enforced in the controller
 * ({@code requireTenantUser("letters:manage")}) and again at the top of
 * create/patch/delete here, so a session without the permission cannot
 * mutate templates even if a route is miswired (audit C-1); tenant audits
 * are deferred to the audit module.
 */
@Service
public class LetterTemplateServiceImpl implements LetterTemplateService {

    private static final Set<String> LETTER_KINDS = Set.of(
            "EXPERIENCE", "RELIEVING", "EMPLOYMENT_PROOF", "ADDRESS_PROOF", "SALARY_PROOF", "CUSTOM");

    private final LetterTemplateRepository letterTemplateRepository;
    private final LetterRequestRepository letterRequestRepository;

    public LetterTemplateServiceImpl(LetterTemplateRepository letterTemplateRepository,
                                     LetterRequestRepository letterRequestRepository) {
        this.letterTemplateRepository = letterTemplateRepository;
        this.letterRequestRepository = letterRequestRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LetterTemplateDTO> listLetterTemplates(LetterActorContext ctx) {
        String tenantId = requireTenant(ctx);
        boolean manage = hasPermission(ctx, "letters:manage");
        List<LetterTemplate> rows = manage
                ? letterTemplateRepository.findByTenantIdAndDeletedAtIsNullOrderByActiveDescNameAsc(tenantId)
                : letterTemplateRepository.findByTenantIdAndDeletedAtIsNullAndActiveTrueOrderByActiveDescNameAsc(tenantId);
        List<LetterTemplateDTO> dtos = new ArrayList<>();
        if (rows != null) {
            for (LetterTemplate row : rows) {
                if (row != null) {
                    dtos.add(toDTO(row));
                }
            }
        }
        return dtos;
    }

    @Override
    @Transactional
    public LetterTemplateDTO createLetterTemplate(LetterActorContext ctx, LetterTemplateCreateInput input) {
        requireLettersManage(ctx);
        String tenantId = requireTenant(ctx);
        if (input == null) {
            throw new BusinessException("Letter template details are required.");
        }
        String name = requireName(input.name());
        String kind = requireKind(input.kind());
        String body = requireBody(input.body());

        assertNameAvailable(tenantId, name, null);

        LetterTemplate template = new LetterTemplate();
        template.setTenantId(tenantId);
        template.setName(name);
        template.setKind(kind);
        template.setBody(body);
        template.setRequiresApproval(input.requiresApproval() == null ? Boolean.TRUE : input.requiresApproval());
        template.setActive(input.active() == null ? Boolean.TRUE : input.active());
        Instant now = Instant.now();
        template.setCreatedAt(now);
        template.setUpdatedAt(now);
        try {
            LetterTemplate saved = letterTemplateRepository.save(template);
            if (saved != null) {
                template = saved;
            }
        } catch (DataIntegrityViolationException e) {
            throw duplicateName(name);
        }
        return toDTO(template);
    }

    @Override
    @Transactional
    public LetterTemplateDTO patchLetterTemplate(LetterActorContext ctx, String id, LetterTemplatePatchInput input) {
        requireLettersManage(ctx);
        String tenantId = requireTenant(ctx);
        LetterTemplate existing = findTemplate(id, tenantId);
        if (input == null
                || (input.name() == null && input.kind() == null && input.body() == null
                        && input.requiresApproval() == null && input.active() == null)) {
            throw new BusinessException("Provide at least one field to update.");
        }

        if (input.name() != null) {
            String newName = requireName(input.name());
            if (!newName.equals(existing.getName())) {
                assertNameAvailable(tenantId, newName, existing.getId());
            }
            existing.setName(newName);
        }
        if (input.kind() != null) {
            existing.setKind(requireKind(input.kind()));
        }
        if (input.body() != null) {
            existing.setBody(requireBody(input.body()));
        }
        if (input.requiresApproval() != null) {
            existing.setRequiresApproval(input.requiresApproval());
        }
        if (input.active() != null) {
            existing.setActive(input.active());
        }
        existing.setUpdatedAt(Instant.now());
        try {
            LetterTemplate saved = letterTemplateRepository.save(existing);
            if (saved != null) {
                existing = saved;
            }
        } catch (DataIntegrityViolationException e) {
            throw duplicateName(input.name() == null ? existing.getName() : input.name().trim());
        }
        return toDTO(existing);
    }

    @Override
    @Transactional
    public void deleteLetterTemplate(LetterActorContext ctx, String id) {
        requireLettersManage(ctx);
        String tenantId = requireTenant(ctx);
        LetterTemplate existing = findTemplate(id, tenantId);

        long inUse = letterRequestRepository.countByTenantIdAndTemplateId(tenantId, existing.getId());
        if (inUse > 0) {
            throw new BusinessException("TEMPLATE_IN_USE", 409,
                    "This letter template has existing requests and cannot be deleted.");
        }

        Instant now = Instant.now();
        existing.setDeletedAt(now);
        existing.setUpdatedAt(now);
        try {
            letterTemplateRepository.save(existing);
        } catch (DataIntegrityViolationException e) {
            // A request created between the in-use check and this delete wins
            // the race �?" surface the same 409 instead of an FK violation (TS P2003).
            throw new BusinessException("TEMPLATE_IN_USE", 409,
                    "This letter template has existing requests and cannot be deleted.");
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /**
     * Duplicate-name guard for the TS partial unique index over live rows:
     * name finder first, then the exists query, then the tenant list as a
     * backstop; {@code excludeId} spares the template being patched.
     */
    private void assertNameAvailable(String tenantId, String name, String excludeId) {
        var byName = letterTemplateRepository.findByTenantIdAndNameAndDeletedAtIsNull(tenantId, name);
        if (byName != null && byName.isPresent()) {
            LetterTemplate clash = byName.get();
            if (excludeId == null || !excludeId.equals(clash.getId())) {
                throw duplicateName(name);
            }
            return;
        }
        if (letterTemplateRepository.existsByTenantIdAndNameAndDeletedAtIsNull(tenantId, name)) {
            // The finder above resolves the owning row (and the self-exclusion
            // for patches); a positive exists with no finder row can only be a
            // distinct live template holding this name.
            throw duplicateName(name);
        }
        List<LetterTemplate> rows =
                letterTemplateRepository.findByTenantIdAndDeletedAtIsNullOrderByActiveDescNameAsc(tenantId);
        if (rows != null) {
            for (LetterTemplate row : rows) {
                if (row != null && name.equals(row.getName())
                        && (excludeId == null || !excludeId.equals(row.getId()))) {
                    throw duplicateName(name);
                }
            }
        }
    }

    private LetterTemplate findTemplate(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("NOT_FOUND", 404, "Letter template not found.");
        }
        return letterTemplateRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Letter template not found."));
    }

    private static BusinessException duplicateName(String name) {
        return new BusinessException("DUPLICATE_NAME", 409,
                "A letter template named \"" + name + "\" already exists.");
    }

    private static String requireName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.length() < 2 || trimmed.length() > 80) {
            throw new BusinessException("Letter template name must be between 2 and 80 characters.");
        }
        return trimmed;
    }

    private static String requireKind(String kind) {
        String value = kind == null ? "" : kind.trim();
        if (!LETTER_KINDS.contains(value)) {
            throw new BusinessException("Unsupported letter kind: " + kind);
        }
        return value;
    }

    private static String requireBody(String body) {
        String trimmed = body == null ? "" : body.trim();
        if (trimmed.length() < 10 || trimmed.length() > 8000
                || !trimmed.matches("(?s).*\\{\\{\\w+\\}\\}.*")) {
            throw new BusinessException(
                    "Template body must be between 10 and 8000 characters and contain at least one {{placeholder}}.");
        }
        return trimmed;
    }

    /** TS {@code hasPerm}: exact permission or the {@code *} wildcard. */
    static boolean hasPermission(LetterActorContext ctx, String permission) {
        return ctx != null && ctx.permissions() != null
                && (ctx.permissions().contains("*") || ctx.permissions().contains(permission));
    }

    /**
     * letters:manage gate for template mutations and letter act
     * (approve/reject/issue) — defence in depth behind the controller
     * {@code requireTenantUser("letters:manage")} check (audit C-1).
     */
    static void requireLettersManage(LetterActorContext ctx) {
        if (!hasPermission(ctx, "letters:manage")) {
            throw new BusinessException("FORBIDDEN", 403,
                    "You do not have permission to perform this action.");
        }
    }

    static String requireTenant(LetterActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw new BusinessException("Tenant context is required.");
        }
        return ctx.tenantId();
    }

    static LetterTemplateDTO toDTO(LetterTemplate template) {
        return new LetterTemplateDTO(
                template.getId(),
                template.getName(),
                template.getKind(),
                template.getBody(),
                template.getRequiresApproval(),
                template.getActive());
    }
}
