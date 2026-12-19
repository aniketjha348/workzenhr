package com.workzenhr.modules.employees.application;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.modules.employees.domain.EmployeeHistory;
import com.workzenhr.modules.employees.domain.EmployeeProfileChangeRequest;
import com.workzenhr.modules.employees.infrastructure.EmployeeEventRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeHistoryRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeProfileChangeRequestRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.ApprovalChainPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * ESS profile change requests (issue #108). The employee proposes edits to
 * self-maintained fields; nothing is written to the employee record until HR
 * approves. When the tenant has an EMPLOYEE_PROFILE approval workflow the
 * request starts a chain (entity type EMPLOYEE_PROFILE_CHANGE_REQUEST) and
 * each HR decision is recorded through {@link ApprovalChainPort}; the final
 * approval applies the changes, writes one {@code employee_history} row per
 * changed field and an employee event. Without a configured workflow the
 * request still waits for an explicit HR decision (never a direct write).
 *
 * <p>Self-guards: ESS endpoints use only the session employee id (a client id
 * is never trusted), and the requester cannot decide their own request even
 * when they hold {@code employees:write}.
 */
@Service
@Transactional
public class ProfileChangeRequestServiceImpl implements ProfileChangeRequestService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<LinkedHashMap<String, String>> CHANGES_TYPE = new TypeReference<>() { };

    static final String ENTITY_TYPE = "EMPLOYEE_PROFILE_CHANGE_REQUEST";
    static final String MODULE = "EMPLOYEE_PROFILE";

    private static final String PENDING = "PENDING";
    private static final String APPROVED = "APPROVED";
    private static final String REJECTED = "REJECTED";
    private static final String CANCELLED = "CANCELLED";

    private final EmployeeRepository employeeRepository;
    private final EmployeeProfileChangeRequestRepository changeRequestRepository;
    private final EmployeeHistoryRepository historyRepository;
    private final EmployeeEventRepository eventRepository;
    private final ObjectProvider<ApprovalChainPort> approvalChainPortProvider;

    public ProfileChangeRequestServiceImpl(
            EmployeeRepository employeeRepository,
            EmployeeProfileChangeRequestRepository changeRequestRepository,
            EmployeeHistoryRepository historyRepository,
            EmployeeEventRepository eventRepository,
            ObjectProvider<ApprovalChainPort> approvalChainPortProvider) {
        this.employeeRepository = employeeRepository;
        this.changeRequestRepository = changeRequestRepository;
        this.historyRepository = historyRepository;
        this.eventRepository = eventRepository;
        this.approvalChainPortProvider = approvalChainPortProvider;
    }

    // ---- ESS (self-scoped) ----

    @Override
    @Transactional(readOnly = true)
    public List<ProfileChangeRequestDTO> listOwn(EmployeeActorContext ctx) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee employee = requireOwnEmployee(ctx, tenantId);
        return toDTOs(changeRequestRepository
                .findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(tenantId, employee.getId()), employee);
    }

    @Override
    public ProfileChangeRequestDTO createOwn(EmployeeActorContext ctx, ProfileChangeRequestCreate request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee employee = requireOwnEmployee(ctx, tenantId);
        if (request == null || request.changes() == null || request.changes().isEmpty()) {
            throw new BusinessException("Select at least one field to change.");
        }
        Map<String, String> validated = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : request.changes().entrySet()) {
            ProfileChangeField field = ProfileChangeField.fromKey(entry.getKey());
            if (field == null) {
                throw new BusinessException(
                        "The field \"" + entry.getKey() + "\" cannot be changed through self-service.");
            }
            validated.put(field.key(), field.validate(entry.getValue()));
        }
        boolean changed = validated.entrySet().stream().anyMatch(entry ->
                !Objects.equals(entry.getValue(),
                        ProfileChangeField.fromKey(entry.getKey()).currentValue(employee)));
        if (!changed) {
            throw new BusinessException("The proposed values match the current profile.");
        }

        Instant now = Instant.now();
        EmployeeProfileChangeRequest row = new EmployeeProfileChangeRequest();
        row.setTenantId(tenantId);
        row.setEmployeeId(employee.getId());
        row.setRequestedByUserId(ctx.actorUserId());
        row.setRequestedByEmail(ctx.actorEmail());
        row.setChangesJson(writeChanges(validated));
        row.setNote(EmployeeMappingSupport.blankToNull(request.note()));
        row.setStatus(PENDING);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        EmployeeProfileChangeRequest saved = changeRequestRepository.save(row);

        ApprovalChainPort port = approvalChainPort();
        if (port != null) {
            port.start(new ApprovalChainPort.StartRequest(
                    tenantId, MODULE, ENTITY_TYPE, saved.getId(), employee.getId(),
                    null, null, employee.getDepartmentId()));
        }
        return toDTO(saved, employee);
    }

    @Override
    public ProfileChangeRequestDTO cancelOwn(EmployeeActorContext ctx, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee employee = requireOwnEmployee(ctx, tenantId);
        EmployeeProfileChangeRequest row = requireOwnRequest(tenantId, employee.getId(), id);
        if (!PENDING.equals(row.getStatus())) {
            throw new BusinessException("Only a pending request can be cancelled.");
        }
        row.setStatus(CANCELLED);
        row.setUpdatedAt(Instant.now());
        EmployeeProfileChangeRequest saved = changeRequestRepository.save(row);
        ApprovalChainPort port = approvalChainPort();
        if (port != null) {
            port.cancel(tenantId, ENTITY_TYPE, row.getId());
        }
        return toDTO(saved, employee);
    }

    // ---- HR ----

    @Override
    @Transactional(readOnly = true)
    public List<ProfileChangeRequestDTO> listForEmployee(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee employee = requireEmployee(tenantId, employeeId);
        return toDTOs(changeRequestRepository
                .findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(tenantId, employee.getId()), employee);
    }

    @Override
    public ProfileChangeRequestDTO decide(EmployeeActorContext ctx, String employeeId, String id,
                                          ProfileChangeDecisionRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee employee = requireEmployee(tenantId, employeeId);
        EmployeeProfileChangeRequest row = changeRequestRepository
                .findByIdAndTenantIdAndEmployeeId(id, tenantId, employee.getId())
                .orElseThrow(() -> new BusinessException("Profile change request not found."));
        if (!PENDING.equals(row.getStatus())) {
            throw new BusinessException("This request has already been decided.");
        }
        if (ctx.actorUserId() != null && ctx.actorUserId().equals(row.getRequestedByUserId())) {
            throw new BusinessException("You cannot decide your own profile change request.");
        }
        String action = request == null || request.action() == null
                ? "" : request.action().trim().toLowerCase(java.util.Locale.ROOT);
        if (!"approve".equals(action) && !"reject".equals(action)) {
            throw new BusinessException("Action must be \"approve\" or \"reject\".");
        }
        String note = request.note() == null ? null : request.note().trim();

        boolean approved = "approve".equals(action);
        ApprovalChainPort port = approvalChainPort();
        if (port != null && port.hasChain(tenantId, ENTITY_TYPE, row.getId())) {
            ApprovalChainPort.DecisionResult result = port.decide(new ApprovalChainPort.DecisionRequest(
                    tenantId, ENTITY_TYPE, row.getId(), ctx.actorUserId(), ctx.actorEmail(),
                    ctx.actorRole(), action, note));
            if (result.outcome() == ApprovalChainPort.Outcome.CONTINUE) {
                // Chain still has a later level: the request stays pending and
                // nothing is written to the employee yet.
                row.setUpdatedAt(Instant.now());
                return toDTO(changeRequestRepository.save(row), employee);
            }
            if (result.outcome() != ApprovalChainPort.Outcome.NONE) {
                // The engine's final answer wins over the requested action.
                approved = result.outcome() == ApprovalChainPort.Outcome.APPROVED;
            }
        }

        Instant now = Instant.now();
        row.setStatus(approved ? APPROVED : REJECTED);
        row.setDecidedByEmail(ctx.actorEmail());
        row.setDecisionNote(note);
        row.setDecidedAt(now);
        row.setUpdatedAt(now);
        EmployeeProfileChangeRequest saved = changeRequestRepository.save(row);
        if (approved) {
            applyChanges(saved, employee, ctx.actorEmail());
        } else {
            saveEvent(saved.getTenantId(), saved.getEmployeeId(), "PROFILE_CHANGE_REJECTED",
                    "Profile change request rejected" + (note == null || note.isBlank() ? "." : ": " + note),
                    ctx.actorEmail());
        }
        return toDTO(saved, employee);
    }

    // ---- write-back ----

    private void applyChanges(EmployeeProfileChangeRequest request, Employee employee, String actorEmail) {
        Map<String, String> changes = readChanges(request.getChangesJson());
        List<String> applied = new ArrayList<>();
        LocalDate effectiveFrom = LocalDate.now(ZoneOffset.UTC);
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            ProfileChangeField field = ProfileChangeField.fromKey(entry.getKey());
            if (field == null) {
                continue;
            }
            String value = field.validate(entry.getValue());
            String oldValue = field.currentValue(employee);
            if (Objects.equals(oldValue, value)) {
                continue;
            }
            field.apply(employee, value);
            applied.add(field.key());
            if (historyRepository != null) {
                EmployeeHistory history = new EmployeeHistory();
                history.setTenantId(request.getTenantId());
                history.setEmployeeId(employee.getId());
                history.setFieldName(field.key());
                history.setOldValue(oldValue);
                history.setNewValue(value);
                history.setEffectiveFrom(effectiveFrom);
                history.setChangedBy(actorEmail);
                history.setCreatedAt(Instant.now());
                historyRepository.save(history);
            }
        }
        employee.setUpdatedAt(Instant.now());
        employeeRepository.save(employee);
        if (!applied.isEmpty()) {
            saveEvent(request.getTenantId(), employee.getId(), "PROFILE_CHANGE",
                    "Profile updated from a self-service change request: " + String.join(", ", applied) + ".",
                    actorEmail);
        }
    }

    // ---- helpers ----

    private Employee requireOwnEmployee(EmployeeActorContext ctx, String tenantId) {
        if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            throw new BusinessException("An employee profile is required for this action.");
        }
        return requireEmployee(tenantId, ctx.employeeId());
    }

    private Employee requireEmployee(String tenantId, String employeeId) {
        if (employeeId == null || employeeId.isBlank()) {
            throw new BusinessException("Employee not found.");
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .orElseThrow(() -> new BusinessException("Employee not found."));
    }

    private EmployeeProfileChangeRequest requireOwnRequest(String tenantId, String employeeId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Profile change request not found.");
        }
        return changeRequestRepository.findByIdAndTenantIdAndEmployeeId(id, tenantId, employeeId)
                .orElseThrow(() -> new BusinessException("Profile change request not found."));
    }

    private ApprovalChainPort approvalChainPort() {
        return approvalChainPortProvider == null ? null : approvalChainPortProvider.getIfAvailable();
    }

    private void saveEvent(String tenantId, String employeeId, String type, String detail, String actorEmail) {
        EmployeeEvent event = EmployeeMappingSupport.newEvent(tenantId, employeeId, type, detail, actorEmail);
        eventRepository.save(event);
    }

    private static String writeChanges(Map<String, String> changes) {
        try {
            return MAPPER.writeValueAsString(changes);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new BusinessException("Could not store the requested changes.");
        }
    }

    private static Map<String, String> readChanges(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> parsed = MAPPER.readValue(json, CHANGES_TYPE);
            return parsed == null ? Map.of() : parsed;
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            // A corrupt row must not block the decision: nothing is applied.
            return Map.of();
        }
    }

    private static List<ProfileChangeRequestDTO> toDTOs(List<EmployeeProfileChangeRequest> rows, Employee employee) {
        List<ProfileChangeRequestDTO> out = new ArrayList<>();
        for (EmployeeProfileChangeRequest row : rows == null ? List.<EmployeeProfileChangeRequest>of() : rows) {
            out.add(toDTO(row, employee));
        }
        return out;
    }

    private static ProfileChangeRequestDTO toDTO(EmployeeProfileChangeRequest row, Employee employee) {
        return new ProfileChangeRequestDTO(
                row.getId(),
                row.getEmployeeId(),
                employee == null ? null : EmployeeMappingSupport.fullName(employee),
                row.getRequestedByEmail(),
                readChanges(row.getChangesJson()),
                row.getNote(),
                row.getStatus(),
                row.getDecidedByEmail(),
                row.getDecisionNote(),
                row.getDecidedAt() == null ? null : row.getDecidedAt().toString(),
                row.getCreatedAt() == null ? null : row.getCreatedAt().toString());
    }
}
