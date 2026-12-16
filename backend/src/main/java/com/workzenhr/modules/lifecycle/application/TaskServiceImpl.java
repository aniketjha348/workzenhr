package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.infrastructure.ExitRecordRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link TaskService} — port of TS
 * {@code services/task.service.server.ts}.
 *
 * <p>Rules mirrored: tenant taken ONLY from the actor context; create is
 * direct (no template expansion in this service — templates are expanded
 * only by exit initiation, see {@link ExitServiceImpl}); TS create defaults
 * ({@code kind ONBOARDING, category HR, status PENDING}); creating with
 * status DONE stamps {@code completedAt/completedBy}; patch marking DONE
 * stamps them and reopening (DONE -&gt; other) clears them; patch/delete of a
 * task generated for a SETTLED/CANCELLED exit is rejected
 * ({@code EXIT_FINALISED} -&gt; {@link ErrorCodes#CONFLICT}); delete is a soft
 * delete ({@code deletedAt}).
 *
 * <p>Patch null semantics: only non-null fields are applied (records cannot
 * distinguish absent from explicit null), so nullable fields are not cleared
 * by a null patch value — documented limitation.
 *
 * <p>Deferred (cross-module, not faked): TS verifies the employee exists and
 * is not EXITED on create, and joins {@code employeeName/employeeCode} into
 * the DTO. The employees module is off-limits here, so {@code employeeId}
 * is stored as the scalar FK supplied in the request and the DTO join fields
 * stay {@code null} until an employees contract lands. Tenant audit writes
 * are likewise deferred.
 */
@Service
public class TaskServiceImpl implements TaskService {

    private final HrTaskRepository taskRepository;
    private final ExitRecordRepository exitRecordRepository;

    /** Optional employees-module profile facts: enriches employeeName/employeeCode on task rows. */
    private com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEmployeeProfilePort(com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    private com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile(String tenantId, String employeeId) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeId == null || employeeId.isBlank()) {
            return null;
        }
        try {
            return employeeProfilePort.profileById(tenantId, employeeId).orElse(null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profilesById(
            String tenantId, java.util.List<String> employeeIds) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeIds == null || employeeIds.isEmpty()) {
            return java.util.Map.of();
        }
        try {
            java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> found =
                    employeeProfilePort.profilesById(tenantId, employeeIds);
            return found == null ? java.util.Map.of() : found;
        } catch (RuntimeException ignored) {
            return java.util.Map.of();
        }
    }

    public TaskServiceImpl(HrTaskRepository taskRepository, ExitRecordRepository exitRecordRepository) {
        this.taskRepository = taskRepository;
        this.exitRecordRepository = exitRecordRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public TaskListResponseDto listTasks(LifecycleActorContext ctx, TaskListQueryDto query) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        int page = query != null && query.page() != null ? query.page() : 1;
        int pageSize = query != null && query.pageSize() != null ? query.pageSize() : 20;
        if (page < 1) {
            page = 1;
        }
        if (pageSize < 1) {
            pageSize = 20;
        }
        if (pageSize > 100) {
            pageSize = 100;
        }
        Page<HrTask> result = taskRepository.search(
                tenantId,
                query != null ? query.kind() : null,
                query != null ? query.status() : null,
                query != null ? query.employeeId() : null,
                PageRequest.of(page - 1, pageSize));
        List<HrTaskDto> rows = new ArrayList<>();
        long total = 0;
        if (result != null) {
            total = result.getTotalElements();
            if (result.getContent() != null) {
                java.util.List<String> employeeIds = new ArrayList<>();
                for (HrTask row : result.getContent()) {
                    if (row != null && row.getEmployeeId() != null) {
                        employeeIds.add(row.getEmployeeId());
                    }
                }
                java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profiles =
                        profilesById(tenantId, employeeIds);
                for (HrTask row : result.getContent()) {
                    if (row != null) {
                        rows.add(toDTO(row, row.getEmployeeId() == null ? null : profiles.get(row.getEmployeeId())));
                    }
                }
            }
        }
        return new TaskListResponseDto(rows, total, page, pageSize);
    }

    @Override
    @Transactional
    public TaskResponseDto createTask(LifecycleActorContext ctx, TaskCreateRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        if (body == null || body.employeeId() == null || body.employeeId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Employee is required.");
        }
        if (body.title() == null || body.title().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Task title is required.");
        }

        HrTask entity = new HrTask();
        entity.setTenantId(tenantId);
        entity.setEmployeeId(body.employeeId());
        entity.setKind(body.kind() != null ? body.kind() : "ONBOARDING");
        entity.setTitle(body.title().trim());
        entity.setDescription(body.description());
        entity.setCategory(body.category() != null ? body.category() : "HR");
        entity.setStatus(body.status() != null ? body.status() : "PENDING");
        entity.setDueDate(body.dueDate());
        entity.setAssigneeEmail(body.assigneeEmail());
        entity.setTemplateId(body.templateId());
        entity.setDependsOnTaskId(body.dependsOnTaskId());
        entity.setMandatory(Boolean.TRUE.equals(body.mandatory()));
        entity.setRemindBeforeDays(body.remindBeforeDays());
        if ("DONE".equals(entity.getStatus())) {
            entity.setCompletedAt(Instant.now());
            entity.setCompletedBy(ctx.actorEmail());
        }

        HrTask saved = taskRepository.save(entity);
        HrTask persisted = saved != null ? saved : entity;
        return new TaskResponseDto(toDTO(persisted, profile(tenantId, persisted.getEmployeeId())));
    }

    @Override
    @Transactional
    public TaskResponseDto patchTask(LifecycleActorContext ctx, String id, TaskPatchRequestDto body) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        HrTask existing = findActive(id, tenantId);
        assertExitTaskMutable(tenantId, existing.getExitRecordId());

        if (body != null) {
            boolean markingDone = "DONE".equals(body.status());
            boolean reopened = body.status() != null && !"DONE".equals(body.status())
                    && "DONE".equals(existing.getStatus());
            // Completion gate (V14): a task whose prerequisite is still open cannot
            // be marked DONE unless the caller (already lifecycle:manage at the
            // controller) supplies overrideCompletionGate + a non-blank reason;
            // the override is stamped onto the task for audit.
            boolean completing = markingDone && !"DONE".equals(existing.getStatus());
            String effectiveDependsOn = body.dependsOnTaskId() != null
                    ? body.dependsOnTaskId() : existing.getDependsOnTaskId();
            boolean gateOverridden = false;
            if (completing && effectiveDependsOn != null && !effectiveDependsOn.isBlank()) {
                var dependency = taskRepository
                        .findByIdAndTenantIdAndDeletedAtIsNull(effectiveDependsOn, tenantId);
                boolean dependencyDone = dependency.isPresent()
                        && "DONE".equals(dependency.get().getStatus());
                if (!dependencyDone) {
                    boolean hasOverride = Boolean.TRUE.equals(body.overrideCompletionGate())
                            && body.completionOverrideReason() != null
                            && !body.completionOverrideReason().isBlank();
                    if (!hasOverride) {
                        String depTitle = dependency.map(HrTask::getTitle).orElse(effectiveDependsOn);
                        throw new BusinessException("DEPENDENCY_OPEN", 422,
                                "Cannot complete this task while its prerequisite '" + depTitle
                                        + "' is still open. Complete the prerequisite first, or pass "
                                        + "overrideCompletionGate with a completionOverrideReason.");
                    }
                    gateOverridden = true;
                }
            }
            if (body.status() != null) {
                existing.setStatus(body.status());
            }
            if (body.title() != null) {
                existing.setTitle(body.title().trim());
            }
            if (body.description() != null) {
                existing.setDescription(body.description());
            }
            if (body.category() != null) {
                existing.setCategory(body.category());
            }
            if (body.dueDate() != null) {
                existing.setDueDate(body.dueDate());
            }
            if (body.assigneeEmail() != null) {
                existing.setAssigneeEmail(body.assigneeEmail());
            }
            if (body.note() != null) {
                existing.setNote(body.note());
            }
            if (body.dependsOnTaskId() != null) {
                existing.setDependsOnTaskId(body.dependsOnTaskId());
            }
            if (body.mandatory() != null) {
                existing.setMandatory(body.mandatory());
            }
            if (body.remindBeforeDays() != null) {
                existing.setRemindBeforeDays(body.remindBeforeDays());
            }
            if (markingDone) {
                existing.setCompletedAt(Instant.now());
                existing.setCompletedBy(ctx.actorEmail());
                if (gateOverridden) {
                    existing.setCompletionOverrideReason(body.completionOverrideReason());
                    existing.setCompletionOverrideBy(ctx.actorEmail());
                }
            } else if (reopened) {
                existing.setCompletedAt(null);
                existing.setCompletedBy(null);
                existing.setCompletionOverrideReason(null);
                existing.setCompletionOverrideBy(null);
            }
        }
        HrTask saved = taskRepository.save(existing);
        return new TaskResponseDto(toDTO(saved != null ? saved : existing));
    }

    @Override
    @Transactional
    public OkDto deleteTask(LifecycleActorContext ctx, String id) {
        String tenantId = TemplateServiceImpl.requireTenant(ctx);
        HrTask existing = findActive(id, tenantId);
        assertExitTaskMutable(tenantId, existing.getExitRecordId());
        existing.setDeletedAt(Instant.now());
        taskRepository.save(existing);
        return new OkDto(true);
    }

    /** Exit-generated tasks are read-only once the exit is SETTLED/CANCELLED (TS assertExitTaskMutable). */
    private void assertExitTaskMutable(String tenantId, String exitRecordId) {
        if (exitRecordId == null || exitRecordId.isBlank()) {
            return;
        }
        exitRecordRepository.findByIdAndTenantId(exitRecordId, tenantId).ifPresent(exit -> {
            String status = exit.getStatus();
            if (!"INITIATED".equals(status) && !"IN_PROGRESS".equals(status)) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "Tasks of a " + (status != null ? status.toLowerCase() : status) + " exit cannot be changed.");
            }
        });
    }

    private HrTask findActive(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Task not found.");
        }
        return taskRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Task not found."));
    }

    static HrTaskDto toDTO(HrTask t) {
        return toDTO(t, null);
    }

    static HrTaskDto toDTO(HrTask t, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile) {
        return new HrTaskDto(
                t.getId(), t.getEmployeeId(),
                profile == null || profile.displayName() == null || profile.displayName().isBlank()
                        ? null : profile.displayName(),
                profile == null ? null : profile.employeeCode(), t.getExitRecordId(), t.getKind(),
                t.getTemplateId(), t.getTitle(), t.getDescription(), t.getCategory(), t.getStatus(),
                t.getDueDate(), t.getAssigneeEmail(), t.getNote(), t.getCompletedAt(),
                t.getCompletedBy(), t.getCreatedAt(), t.getDependsOnTaskId(), t.getMandatory(),
                t.getRemindBeforeDays(), t.getTemplateVersionNo(), t.getCompletionOverrideReason());
    }
}
