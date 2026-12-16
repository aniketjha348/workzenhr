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
import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.infrastructure.ExitRecordRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class TaskServiceImplTest {

    private HrTaskRepository taskRepository;
    private ExitRecordRepository exitRepository;
    private TaskServiceImpl service;

    private static LifecycleActorContext ctx() {
        return new LifecycleActorContext("tenant-1", "hr@example.com", "HR_ADMIN");
    }

    @BeforeEach
    void setUp() {
        taskRepository = mock(HrTaskRepository.class);
        exitRepository = mock(ExitRecordRepository.class);
        service = new TaskServiceImpl(taskRepository, exitRepository);
        when(taskRepository.save(any(HrTask.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static HrTask task(String id, String status) {
        HrTask t = new HrTask();
        t.setId(id);
        t.setTenantId("tenant-1");
        t.setEmployeeId("emp-1");
        t.setKind("ONBOARDING");
        t.setTitle("Submit documents");
        t.setCategory("HR");
        t.setStatus(status);
        t.setCreatedAt(Instant.now());
        return t;
    }

    @Test
    void createUsesTenantFromActorAndTsDefaults() {
        TaskResponseDto response = service.createTask(ctx(),
                new TaskCreateRequestDto("emp-1", null, "Submit documents", null, null, null, null, null));

        ArgumentCaptor<HrTask> captor = ArgumentCaptor.forClass(HrTask.class);
        verify(taskRepository).save(captor.capture());
        HrTask saved = captor.getValue();
        assertEquals("tenant-1", saved.getTenantId());
        assertEquals("emp-1", saved.getEmployeeId());
        assertEquals("ONBOARDING", saved.getKind());
        assertEquals("HR", saved.getCategory());
        assertEquals("PENDING", saved.getStatus());
        assertNull(saved.getCompletedAt());
        // Employee join fields deferred (employees module) — never fabricated.
        assertNull(response.task().employeeName());
        assertNull(response.task().employeeCode());
    }

    @Test
    void createWithDoneStatusStampsCompletion() {
        service.createTask(ctx(),
                new TaskCreateRequestDto("emp-1", "EXIT", "Return laptop", null, "IT", null, null, "DONE"));

        ArgumentCaptor<HrTask> captor = ArgumentCaptor.forClass(HrTask.class);
        verify(taskRepository).save(captor.capture());
        assertNotNull(captor.getValue().getCompletedAt());
        assertEquals("hr@example.com", captor.getValue().getCompletedBy());
    }

    @Test
    void createWithoutEmployeeIdRejected() {
        assertThrows(BusinessException.class, () -> service.createTask(ctx(),
                new TaskCreateRequestDto(null, null, "Title", null, null, null, null, null)));
        verify(taskRepository, never()).save(any());
    }

    @Test
    void listAppliesPaginationDefaults() {
        when(taskRepository.search(eq("tenant-1"), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(task("k1", "PENDING"))));

        TaskListResponseDto response = service.listTasks(ctx(), new TaskListQueryDto(null, null, null, null, null));

        assertEquals(1, response.rows().size());
        assertEquals(1, response.page());
        assertEquals(20, response.pageSize());
        assertEquals(1L, response.total());
    }

    // ---- Task 15 (audit §9): pageSize clamp at 100 (mirror DocumentServiceImpl) ----

    private void stubSearch() {
        when(taskRepository.search(eq("tenant-1"), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(task("k1", "PENDING"))));
    }

    @Test
    void listClampsOversizedPageSizeTo100() {
        stubSearch();
        TaskListResponseDto response = service.listTasks(ctx(),
                new TaskListQueryDto(null, null, null, 1, 100000));
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(taskRepository).search(eq("tenant-1"), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(), captor.capture());
        assertEquals(100, captor.getValue().getPageSize());
        assertEquals(100, response.pageSize());
    }

    @Test
    void listPageSizeBelowOneDefaultsTo20() {
        stubSearch();
        TaskListResponseDto zero = service.listTasks(ctx(),
                new TaskListQueryDto(null, null, null, 1, 0));
        assertEquals(20, zero.pageSize());
        TaskListResponseDto negative = service.listTasks(ctx(),
                new TaskListQueryDto(null, null, null, 1, -5));
        assertEquals(20, negative.pageSize());
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(taskRepository, org.mockito.Mockito.times(2)).search(eq("tenant-1"),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), captor.capture());
        assertEquals(20, captor.getAllValues().get(0).getPageSize());
        assertEquals(20, captor.getAllValues().get(1).getPageSize());
    }

    @Test
    void listPageSizeBoundary100Unchanged() {
        stubSearch();
        TaskListResponseDto response = service.listTasks(ctx(),
                new TaskListQueryDto(null, null, null, 1, 100));
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(taskRepository).search(eq("tenant-1"), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(), captor.capture());
        assertEquals(100, captor.getValue().getPageSize());
        assertEquals(100, response.pageSize());
    }

    @Test
    void patchMarkingDoneStampsAndReopeningClears() {
        HrTask existing = task("k1", "PENDING");
        when(taskRepository.findByIdAndTenantIdAndDeletedAtIsNull("k1", "tenant-1"))
                .thenReturn(Optional.of(existing));

        service.patchTask(ctx(), "k1",
                new TaskPatchRequestDto("DONE", null, null, null, null, null, null));
        assertNotNull(existing.getCompletedAt());
        assertEquals("hr@example.com", existing.getCompletedBy());

        service.patchTask(ctx(), "k1",
                new TaskPatchRequestDto("IN_PROGRESS", null, null, null, null, null, null));
        assertNull(existing.getCompletedAt());
        assertNull(existing.getCompletedBy());
    }

    @Test
    void patchTaskOfSettledExitRejected() {
        HrTask existing = task("k1", "PENDING");
        existing.setExitRecordId("exit-1");
        ExitRecord settled = new ExitRecord();
        settled.setId("exit-1");
        settled.setTenantId("tenant-1");
        settled.setStatus("SETTLED");
        when(taskRepository.findByIdAndTenantIdAndDeletedAtIsNull("k1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        when(exitRepository.findByIdAndTenantId("exit-1", "tenant-1")).thenReturn(Optional.of(settled));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.patchTask(ctx(), "k1",
                new TaskPatchRequestDto("DONE", null, null, null, null, null, null)));

        assertEquals("CONFLICT", ex.errorCode());
        assertEquals(409, ex.status());
    }

    // ---- V14 completion gate ---------------------------------------------

    private static TaskPatchRequestDto patchDone(Boolean override, String reason) {
        return new TaskPatchRequestDto("DONE", null, null, null, null, null, null,
                null, null, null, override, reason);
    }

    private HrTask taskWithDependency(String id, String status, String dependsOnTaskId) {
        HrTask t = task(id, status);
        t.setDependsOnTaskId(dependsOnTaskId);
        return t;
    }

    private void stubDependency(HrTask dependency) {
        when(taskRepository.findByIdAndTenantIdAndDeletedAtIsNull(dependency.getId(), "tenant-1"))
                .thenReturn(Optional.of(dependency));
    }

    @Test
    void createStoresTemplateDependencyMandatoryAndReminderFields() {
        TaskResponseDto response = service.createTask(ctx(),
                new TaskCreateRequestDto("emp-1", "ONBOARDING", "Submit documents", null, null, null,
                        null, null, "tpl-1", "dep-1", true, 5));
        assertEquals("tpl-1", response.task().templateId());
        assertEquals("dep-1", response.task().dependsOnTaskId());
        assertEquals(Boolean.TRUE, response.task().mandatory());
        assertEquals(5, response.task().remindBeforeDays());
    }

    @Test
    void patchDoneBlockedWhileDependencyOpen() {
        HrTask existing = taskWithDependency("k1", "PENDING", "dep-1");
        when(taskRepository.findByIdAndTenantIdAndDeletedAtIsNull("k1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        stubDependency(task("dep-1", "IN_PROGRESS"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchTask(ctx(), "k1", patchDone(null, null)));
        assertEquals(422, ex.status());
        assertEquals("DEPENDENCY_OPEN", ex.errorCode());
        assertEquals("PENDING", existing.getStatus());
        assertNull(existing.getCompletedAt());
    }

    @Test
    void patchDoneWithOverrideFlagButNoReasonStillBlocked() {
        HrTask existing = taskWithDependency("k1", "PENDING", "dep-1");
        when(taskRepository.findByIdAndTenantIdAndDeletedAtIsNull("k1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        stubDependency(task("dep-1", "PENDING"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchTask(ctx(), "k1", patchDone(Boolean.TRUE, null)));
        assertEquals(422, ex.status());
    }

    @Test
    void patchDoneWithOverrideAndReasonAllowedAndStamped() {
        HrTask existing = taskWithDependency("k1", "PENDING", "dep-1");
        when(taskRepository.findByIdAndTenantIdAndDeletedAtIsNull("k1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        stubDependency(task("dep-1", "PENDING"));

        TaskResponseDto response = service.patchTask(ctx(), "k1",
                patchDone(Boolean.TRUE, "Prerequisite waived by HR lead"));
        assertEquals("DONE", response.task().status());
        assertEquals("Prerequisite waived by HR lead", existing.getCompletionOverrideReason());
        assertEquals("hr@example.com", existing.getCompletionOverrideBy());
        assertEquals("Prerequisite waived by HR lead", response.task().completionOverrideReason());
    }

    @Test
    void patchDoneAllowedWhenDependencyAlreadyDone() {
        HrTask existing = taskWithDependency("k1", "PENDING", "dep-1");
        when(taskRepository.findByIdAndTenantIdAndDeletedAtIsNull("k1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        stubDependency(task("dep-1", "DONE"));

        TaskResponseDto response = service.patchTask(ctx(), "k1", patchDone(null, null));
        assertEquals("DONE", response.task().status());
        assertNull(existing.getCompletionOverrideReason());
    }

    @Test
    void patchDoneWithoutDependencyUnaffectedByGate() {
        HrTask existing = task("k1", "PENDING");
        when(taskRepository.findByIdAndTenantIdAndDeletedAtIsNull("k1", "tenant-1"))
                .thenReturn(Optional.of(existing));
        TaskResponseDto response = service.patchTask(ctx(), "k1", patchDone(null, null));
        assertEquals("DONE", response.task().status());
    }

    @Test
    void deleteSoftDeletes() {
        HrTask existing = task("k1", "PENDING");
        when(taskRepository.findByIdAndTenantIdAndDeletedAtIsNull("k1", "tenant-1"))
                .thenReturn(Optional.of(existing));

        OkDto response = service.deleteTask(ctx(), "k1");

        assertTrue(response.ok());
        assertNotNull(existing.getDeletedAt());
    }
}
