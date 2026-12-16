package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.lifecycle.application.LifecycleActorContext;
import com.workzenhr.modules.lifecycle.application.OkDto;
import com.workzenhr.modules.lifecycle.application.TaskCreateRequestDto;
import com.workzenhr.modules.lifecycle.application.TaskListQueryDto;
import com.workzenhr.modules.lifecycle.application.TaskListResponseDto;
import com.workzenhr.modules.lifecycle.application.TaskPatchRequestDto;
import com.workzenhr.modules.lifecycle.application.TaskResponseDto;
import com.workzenhr.modules.lifecycle.application.TaskService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/lifecycle/tasks — paginated list + ad-hoc create,
 * patch/delete one task. Port of
 * {@code modules/lifecycle/api/lifecycle/tasks/route.ts} and
 * {@code tasks/[id]/route.ts} (perm lifecycle:manage).
 */
@RestController
@RequestMapping("/api/v1/tenant/lifecycle/tasks")
public class TaskController {

    private final TaskService taskService;
    private final CurrentUserProvider currentUserProvider;

    public TaskController(TaskService taskService, CurrentUserProvider currentUserProvider) {
        this.taskService = taskService;
        this.currentUserProvider = currentUserProvider;
    }

    private LifecycleActorContext ctx() {
        CurrentUser actor = currentUserProvider.requireTenantUser("lifecycle:manage");
        return new LifecycleActorContext(actor.tenantId(), actor.email(), actor.role());
    }

    @GetMapping
    public ApiResponse<TaskListResponseDto> listTasks(
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        return ApiResponse.ok(taskService.listTasks(
                ctx(),
                new TaskListQueryDto(kind, status, employeeId, page, pageSize)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TaskResponseDto> createTask(
            @Valid @RequestBody TaskCreateRequestDto body) {
        return ApiResponse.ok(taskService.createTask(ctx(), body));
    }

    @PatchMapping("/{id}")
    public ApiResponse<TaskResponseDto> patchTask(
            @PathVariable String id,
            @Valid @RequestBody TaskPatchRequestDto body) {
        return ApiResponse.ok(taskService.patchTask(ctx(), id, body));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<OkDto> deleteTask(
            @PathVariable String id) {
        return ApiResponse.ok(taskService.deleteTask(ctx(), id));
    }
}
