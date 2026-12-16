package com.workzenhr.modules.lifecycle.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.ProbationCandidate;
import com.workzenhr.platform.tenant.ProbationConfirmOutcome;
import com.workzenhr.platform.tenant.ProbationConfirmResult;
import com.workzenhr.platform.tenant.ProbationDirectoryPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Probation list + confirmation — port of
 * {@code probation.service.server.ts}.
 *
 * <p>There is no probation table: the projection reads the employees module's
 * live {@code PROBATION} rows through {@link ProbationDirectoryPort} (the
 * employees module owns the adapter) and computes
 * {@code probationEndDate = joiningDate + probationMonths} and
 * {@code daysRemaining} from the tenant clock here, soonest-ending first.
 *
 * <p>Confirmation is the TS status-guarded claim: 404 when the employee is not
 * in the tenant, 422 {@code NOT_ON_PROBATION} when it is not currently on
 * probation (including a lost concurrent claim), otherwise the transition
 * stamps {@code confirmedAt} (the effective date when supplied, else now),
 * appends the employee {@code STATUS_CHANGE} event in the same transaction,
 * notifies the employee's login through the foundation port, and writes a
 * tenant audit row. No cross-module import is involved.
 */
@Service
public class ProbationServiceImpl implements ProbationService {

    /** TS {@code ApiError(422, "NOT_ON_PROBATION", ...)}. */
    static final String NOT_ON_PROBATION = "NOT_ON_PROBATION";

    private final ProbationDirectoryPort probationDirectoryPort;
    private final EmployeeNotificationPort employeeNotificationPort;
    private final TenantAuditPort tenantAuditPort;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public ProbationServiceImpl(ProbationDirectoryPort probationDirectoryPort,
                                EmployeeNotificationPort employeeNotificationPort,
                                TenantAuditPort tenantAuditPort,
                                ObjectMapper objectMapper,
                                Clock clock) {
        this.probationDirectoryPort = probationDirectoryPort;
        this.employeeNotificationPort = employeeNotificationPort;
        this.tenantAuditPort = tenantAuditPort;
        this.objectMapper = objectMapper;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /** Testing/legacy constructor: UTC clock, no audit/notification side effects. */
    public ProbationServiceImpl(ProbationDirectoryPort probationDirectoryPort) {
        this(probationDirectoryPort, null, null, new ObjectMapper(), Clock.systemUTC());
    }

    @Override
    @Transactional(readOnly = true)
    public ProbationListResponseDto listProbation(LifecycleActorContext ctx) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        List<ProbationCandidate> candidates = probationDirectoryPort.findOnProbation(tenantId);
        LocalDate today = LocalDate.now(clock);
        List<ProbationDto> rows = new ArrayList<>();
        if (candidates != null) {
            for (ProbationCandidate candidate : candidates) {
                if (candidate == null) {
                    continue;
                }
                Integer probationMonths = candidate.probationMonths() == null ? 0 : candidate.probationMonths();
                LocalDate endDate = probationEndDate(candidate.joiningDate(), probationMonths);
                Long daysRemaining = endDate == null ? null : ChronoUnit.DAYS.between(today, endDate);
                rows.add(new ProbationDto(
                        candidate.employeeId(),
                        candidate.employeeName(),
                        candidate.employeeCode(),
                        candidate.designationTitle(),
                        candidate.departmentName(),
                        candidate.joiningDate(),
                        probationMonths,
                        endDate == null ? candidate.joiningDate() : endDate.toString(),
                        daysRemaining,
                        candidate.confirmed()));
            }
        }
        // TS sorts by daysRemaining ascending: overdue first, then soonest.
        rows.sort(Comparator
                .comparing((ProbationDto row) -> row.daysRemaining() == null ? Long.MAX_VALUE : row.daysRemaining())
                .thenComparing(row -> row.employeeName() == null ? "" : row.employeeName()));
        return new ProbationListResponseDto(rows);
    }

    @Override
    @Transactional
    public ProbationConfirmResponseDto confirmProbation(LifecycleActorContext ctx, ProbationConfirmRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        if (body == null || body.employeeId() == null || body.employeeId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "employeeId is required.");
        }
        String employeeId = body.employeeId().trim();
        String effectiveDate = body.effectiveDate() == null || body.effectiveDate().isBlank()
                ? null : body.effectiveDate().trim();
        Instant confirmedAt = effectiveDate == null ? Instant.now(clock) : parseEffectiveDate(effectiveDate);

        String detail = "Confirmed from probation"
                + (body.note() == null || body.note().isBlank() ? "" : " — " + body.note().trim())
                + (effectiveDate == null ? "" : " (effective " + effectiveDate + ")");

        ProbationConfirmResult result = probationDirectoryPort.confirmProbation(
                tenantId, employeeId, confirmedAt, detail, ctx.actorEmail());
        if (result == null || result.outcome() == ProbationConfirmOutcome.NOT_FOUND) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Employee not found.");
        }
        if (result.outcome() != ProbationConfirmOutcome.CONFIRMED) {
            throw new BusinessException(NOT_ON_PROBATION, 422,
                    "Only employees on probation can be confirmed.");
        }

        notifyEmployee(tenantId, employeeId);
        writeAudit(ctx, tenantId, employeeId, result, effectiveDate, body.note());
        return new ProbationConfirmResponseDto(new ProbationConfirmedEmployeeDto(employeeId));
    }

    /** Best-effort: a notification failure must never undo a committed transition. */
    private void notifyEmployee(String tenantId, String employeeId) {
        if (employeeNotificationPort == null) {
            return;
        }
        try {
            employeeNotificationPort.notifyEmployee(new EmployeeNotification(
                    tenantId, employeeId, "Probation confirmed",
                    "Congratulations — your probation has been confirmed.", null, null));
        } catch (RuntimeException ignored) {
            // in-app delivery is best-effort, exactly like the notifications module
        }
    }

    private void writeAudit(LifecycleActorContext ctx, String tenantId, String employeeId,
                            ProbationConfirmResult result, String effectiveDate, String note) {
        if (tenantAuditPort == null) {
            return;
        }
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("effectiveDate", effectiveDate);
        metadata.put("note", note == null || note.isBlank() ? null : note.trim());
        tenantAuditPort.write(tenantId, ctx.actorEmail(), ctx.actorRole(),
                "lifecycle.probation.confirmed", "EMPLOYEE", employeeId,
                "Confirmed " + safe(result.employeeName()) + " (" + safe(result.employeeCode())
                        + ") from probation.",
                toJson(metadata));
    }

    private String toJson(Map<String, Object> metadata) {
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static Instant parseEffectiveDate(String effectiveDate) {
        try {
            return LocalDate.parse(effectiveDate).atStartOfDay(ZoneOffset.UTC).toInstant();
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "effectiveDate must be a real date (YYYY-MM-DD).");
        }
    }

    /** {@code addMonthsStr}: joining date plus the configured months, or null when unparsable. */
    private static LocalDate probationEndDate(String joiningDate, int probationMonths) {
        if (joiningDate == null || joiningDate.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(joiningDate.trim()).plusMonths(probationMonths);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
