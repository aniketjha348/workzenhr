package com.workzenhr.modules.reports.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.reports.domain.SavedReport;
import com.workzenhr.modules.reports.infrastructure.SavedReportRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saved report library (issue #114).
 *
 * <p>Visibility: tenant owners (and wildcard holders) see every saved report;
 * everyone else sees their own plus reports shared with their role code.
 * Editing/deleting/pinning is limited to the creator and owners. The stored
 * definition is re-validated through {@link CustomReportService} on save and
 * on every run, so a saved row can never widen the field allowlist.
 */
@Service
@Transactional
public class SavedReportServiceImpl implements SavedReportService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_NAME = 160;

    /**
     * Role codes a report can be shared with (see {@link ReportSharingRoles}).
     */

    private final SavedReportRepository repository;
    private final CustomReportService customReportService;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public SavedReportServiceImpl(SavedReportRepository repository,
                                  CustomReportService customReportService) {
        this(repository, customReportService, Clock.systemUTC());
    }

    SavedReportServiceImpl(SavedReportRepository repository,
                           CustomReportService customReportService,
                           Clock clock) {
        this.repository = repository;
        this.customReportService = customReportService;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    @Override
    @Transactional(readOnly = true)
    public SavedReportListResponse list(CurrentUser actor) {
        String tenantId = tenant(actor);
        List<SavedReportRowDto> rows = repository
                .findByTenantIdOrderByPinnedDescUpdatedAtDesc(tenantId).stream()
                .filter(report -> canView(actor, report))
                .map(report -> row(actor, report))
                .toList();
        return new SavedReportListResponse(rows, ReportSharingRoles.CODES);
    }

    @Override
    public SavedReportRowDto create(CurrentUser actor, SavedReportRequest request) {
        String tenantId = tenant(actor);
        String name = name(request);
        if (repository.existsByTenantIdAndNameIgnoreCase(tenantId, name)) {
            throw conflict(name);
        }
        SavedReport report = new SavedReport();
        report.setTenantId(tenantId);
        report.setName(name);
        report.setDescription(trimToNull(request.description(), 500));
        report.setDefinitionJson(definitionJson(request));
        report.setSharedRoles(sharedRoles(request.sharedRoles()));
        report.setPinned(Boolean.TRUE.equals(request.pinned()));
        report.setCreatedByUserId(actor.userId());
        report.setCreatedByEmail(actor.email());
        LocalDateTime now = LocalDateTime.now(clock);
        report.setCreatedAt(now);
        report.setUpdatedAt(now);
        return row(actor, repository.save(report));
    }

    @Override
    public SavedReportRowDto update(CurrentUser actor, String id, SavedReportRequest request) {
        SavedReport report = find(tenant(actor), id);
        if (!canEdit(actor, report)) {
            throw forbidden("Only the creator or an owner can change this report.");
        }
        if (request.name() != null) {
            String name = name(request);
            if (!name.equalsIgnoreCase(report.getName())
                    && repository.existsByTenantIdAndNameIgnoreCase(report.getTenantId(), name)) {
                throw conflict(name);
            }
            report.setName(name);
        }
        if (request.description() != null) {
            report.setDescription(trimToNull(request.description(), 500));
        }
        if (request.sharedRoles() != null) {
            report.setSharedRoles(sharedRoles(request.sharedRoles()));
        }
        if (request.pinned() != null) {
            report.setPinned(request.pinned());
        }
        if (request.definition() != null) {
            report.setDefinitionJson(definitionJson(request));
        }
        report.setUpdatedAt(LocalDateTime.now(clock));
        return row(actor, repository.save(report));
    }

    @Override
    public SavedReportDeleteResponse delete(CurrentUser actor, String id) {
        SavedReport report = find(tenant(actor), id);
        if (!canEdit(actor, report)) {
            throw forbidden("Only the creator or an owner can delete this report.");
        }
        repository.delete(report);
        return new SavedReportDeleteResponse(id, true);
    }

    @Override
    @Transactional(readOnly = true)
    public CustomReportResultDto run(CurrentUser actor, String id) {
        return customReportService.run(visible(actor, id).toRequest());
    }

    @Override
    @Transactional(readOnly = true)
    public SavedReportExportDto exportCsv(CurrentUser actor, String id) {
        SavedReport report = find(tenant(actor), id);
        if (!canView(actor, report)) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Report not found.");
        }
        return new SavedReportExportDto(report.getId(), report.getName(),
                customReportService.exportCsv(definition(report).toRequest()));
    }

    /** A report the actor may view; anything else is 404 (no existence leak). */
    private SavedReportDefinitionDto visible(CurrentUser actor, String id) {
        SavedReport report = find(tenant(actor), id);
        if (!canView(actor, report)) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Report not found.");
        }
        return definition(report);
    }

    // ------------------------------------------------------------------ rules

    private static boolean canView(CurrentUser actor, SavedReport report) {
        if (isOwner(actor)) {
            return true;
        }
        if (actor.userId() != null && actor.userId().equals(report.getCreatedByUserId())) {
            return true;
        }
        return roleCodes(report.getSharedRoles()).contains(actor.role());
    }

    private static boolean canEdit(CurrentUser actor, SavedReport report) {
        return isOwner(actor)
                || (actor.userId() != null && actor.userId().equals(report.getCreatedByUserId()));
    }

    private static boolean isOwner(CurrentUser actor) {
        if (actor == null) {
            return false;
        }
        return "OWNER".equals(actor.role())
                || (actor.permissions() != null && actor.permissions().contains("*"));
    }

    private SavedReportRowDto row(CurrentUser actor, SavedReport report) {
        List<String> sharedRoles = roleCodes(report.getSharedRoles());
        boolean creator = actor.userId() != null && actor.userId().equals(report.getCreatedByUserId());
        return new SavedReportRowDto(
                report.getId(),
                report.getName(),
                report.getDescription(),
                definitionOrNull(report),
                sharedRoles,
                report.isPinned(),
                report.getCreatedByEmail(),
                report.getCreatedByUserId(),
                canEdit(actor, report),
                !creator && !isOwner(actor),
                report.getCreatedAt(),
                report.getUpdatedAt());
    }

    private static SavedReportDefinitionDto definitionOrNull(SavedReport report) {
        try {
            return definition(report);
        } catch (BusinessException ex) {
            return null;
        }
    }

    private static SavedReportDefinitionDto definition(SavedReport report) {
        try {
            SavedReportDefinitionDto definition = MAPPER.readValue(
                    report.getDefinitionJson(), SavedReportDefinitionDto.class);
            if (definition == null) {
                throw new IllegalStateException("empty definition");
            }
            return definition;
        } catch (Exception ex) {
            throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 500,
                    "This saved report's definition can no longer be read. Re-create it.");
        }
    }

    private String definitionJson(SavedReportRequest request) {
        SavedReportDefinitionDto definition = request.definition();
        if (definition == null) {
            throw bad("A report definition is required.");
        }
        // Allowlist validation happens here: an unknown field/operator must
        // never be persisted as a "valid" saved report.
        customReportService.validate(definition.toRequest());
        try {
            return MAPPER.writeValueAsString(definition);
        } catch (Exception ex) {
            throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 500,
                    "Could not store the report definition.");
        }
    }

    private SavedReport find(String tenantId, String id) {
        return repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Report not found."));
    }

    private static String tenant(CurrentUser actor) {
        if (actor == null || actor.tenantId() == null || actor.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return actor.tenantId().trim();
    }

    private static String name(SavedReportRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty()) {
            throw bad("Give the report a name.");
        }
        if (name.length() > MAX_NAME) {
            throw bad("Report names are at most " + MAX_NAME + " characters.");
        }
        return name;
    }

    private static String sharedRoles(List<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return null;
        }
        LinkedHashSet<String> kept = new LinkedHashSet<>();
        for (String role : roles) {
            if (role == null) {
                continue;
            }
            String code = role.trim().toUpperCase(Locale.ROOT);
            if (ReportSharingRoles.CODES.contains(code)) {
                kept.add(code);
            }
        }
        return kept.isEmpty() ? null : String.join(",", kept);
    }

    private static List<String> roleCodes(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        List<String> codes = new ArrayList<>();
        Arrays.stream(stored.split(","))
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .forEach(codes::add);
        return codes;
    }

    private static String trimToNull(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    private static BusinessException bad(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    private static BusinessException conflict(String name) {
        return new BusinessException(ErrorCodes.CONFLICT, 409,
                "A saved report named \"" + name + "\" already exists.");
    }

    private static BusinessException forbidden(String message) {
        return new BusinessException(ErrorCodes.FORBIDDEN, 403, message);
    }
}
