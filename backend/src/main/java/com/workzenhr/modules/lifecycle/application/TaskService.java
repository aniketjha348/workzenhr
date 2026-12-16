package com.workzenhr.modules.lifecycle.application;

/**
 * Port of {@code services/task.service.server.ts}. Interface only.
 * Exit-generated tasks become read-only once their exit is SETTLED/CANCELLED
 * (assertExitTaskMutable in TS) — impl enforces via ExitRecordRepository.
 */
public interface TaskService {

    /** GET /lifecycle/tasks — paginated board list with employee join. */
    TaskListResponseDto listTasks(LifecycleActorContext ctx, TaskListQueryDto query);

    /** POST /lifecycle/tasks (201) — ad-hoc task creation. */
    TaskResponseDto createTask(LifecycleActorContext ctx, TaskCreateRequestDto body);

    /** PATCH /lifecycle/tasks/{id} — update; DONE stamps completedAt/completedBy, reopening clears them. */
    TaskResponseDto patchTask(LifecycleActorContext ctx, String id, TaskPatchRequestDto body);

    /** DELETE /lifecycle/tasks/{id} — soft delete (deletedAt stamped in TS). */
    OkDto deleteTask(LifecycleActorContext ctx, String id);
}
