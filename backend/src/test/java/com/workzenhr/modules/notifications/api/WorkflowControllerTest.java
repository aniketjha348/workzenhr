package com.workzenhr.modules.notifications.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProviderImpl;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.application.TenantPermissions;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.notifications.workflow.application.UpsertWorkflowRuleRequest;
import com.workzenhr.modules.notifications.workflow.application.WorkflowExecutionView;
import com.workzenhr.modules.notifications.workflow.application.WorkflowRuleService;
import com.workzenhr.modules.notifications.workflow.application.WorkflowRuleView;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Session-gated workflow management surface. The REAL
 * {@link CurrentUserProviderImpl} + {@link SessionContextHolder} are used
 * (same style as {@link WebhookControllerTest}), so these tests also prove
 * the permission decision: {@code settings:manage} is held by HR_ADMIN /
 * HR_MANAGER (and OWNER via {@code "*"}) and genuinely absent for EMPLOYEE.
 */
class WorkflowControllerTest {

    private static final String BASE = "/api/v1/tenant/notifications/workflows";
    private static final String ACTIONS =
            "[{\"type\":\"EMAIL\",\"to\":\"hr@example.com\",\"subject\":\"Hi\"}]";

    private WorkflowRuleService workflowRuleService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        workflowRuleService = mock(WorkflowRuleService.class);
        WorkflowController controller = new WorkflowController(
                workflowRuleService, new CurrentUserProviderImpl());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        SessionContextHolder.clear();
    }

    private static CurrentUser sessionUser(String role) {
        return new CurrentUser("user-1", "tenant-1", "hr@example.com", "HR", role,
                "ACTIVE", "emp-1", false, TenantPermissions.resolve(role), SessionScope.TENANT);
    }

    private static WorkflowRuleView view(String id, boolean enabled) {
        Instant now = Instant.parse("2026-12-10T10:00:00Z");
        return new WorkflowRuleView(id, "Leave alerts", "leave.decided",
                "{\"status\":\"APPROVED\"}", ACTIONS, enabled, 2, "user-1", now, now);
    }

    @Test
    void settingsManageIsHeldByHrRolesAndOwnerButNotEmployee() {
        assertTrue(TenantPermissions.resolve("HR_ADMIN").contains("settings:manage"));
        assertTrue(TenantPermissions.resolve("HR_MANAGER").contains("settings:manage"));
        assertTrue(TenantPermissions.resolve("OWNER").contains("*"));
        assertFalse(TenantPermissions.resolve("EMPLOYEE").contains("settings:manage"));
    }

    @Test
    void employeeGets403OnListAndCreateAndServiceIsNeverCalled() throws Exception {
        SessionContextHolder.set(sessionUser("EMPLOYEE"), "sess-1");

        mockMvc.perform(get(BASE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.FORBIDDEN));
        mockMvc.perform(post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"eventType\":\"leave.decided\","
                                + "\"actionsJson\":\"" + ACTIONS.replace("\"", "\\\"") + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(BASE + "/executions"))
                .andExpect(status().isForbidden());

        verify(workflowRuleService, never()).listRules(anyString());
        verify(workflowRuleService, never()).createRule(
                anyString(), anyString(), any(UpsertWorkflowRuleRequest.class));
        verify(workflowRuleService, never()).listExecutions(anyString(), any(), any(), anyInt());
    }

    @Test
    void createUsesSessionTenantAndActorAndReturns201() throws Exception {
        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        when(workflowRuleService.createRule(anyString(), anyString(),
                any(UpsertWorkflowRuleRequest.class))).thenReturn(view("r1", true));

        mockMvc.perform(post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Leave alerts\",\"eventType\":\"leave.decided\","
                                + "\"conditionsJson\":\"{\\\"status\\\":\\\"APPROVED\\\"}\","
                                + "\"actionsJson\":\"" + ACTIONS.replace("\"", "\\\"") + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value("r1"))
                .andExpect(jsonPath("$.data.eventType").value("leave.decided"))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.versionNo").value(2));

        ArgumentCaptor<UpsertWorkflowRuleRequest> captor =
                ArgumentCaptor.forClass(UpsertWorkflowRuleRequest.class);
        verify(workflowRuleService).createRule(
                org.mockito.ArgumentMatchers.eq("tenant-1"),
                org.mockito.ArgumentMatchers.eq("user-1"), captor.capture());
        assertEquals("leave.decided", captor.getValue().eventType());
        assertEquals("Leave alerts", captor.getValue().name());
    }

    @Test
    void listAndExecutionsAreTenantScopedAndLimitPassesThrough() throws Exception {
        SessionContextHolder.set(sessionUser("HR_MANAGER"), "sess-1");
        when(workflowRuleService.listRules("tenant-1")).thenReturn(List.of(view("r1", true)));
        Instant now = Instant.parse("2026-12-10T11:00:00Z");
        when(workflowRuleService.listExecutions("tenant-1", null, null, 10)).thenReturn(List.of(
                new WorkflowExecutionView("x1", "r1", 2, "leave.decided", "ACTIONS_DONE",
                        "{\"status\":\"APPROVED\"}", "{\"matched\":true}", now)));
        when(workflowRuleService.listExecutions("tenant-1", null, null, 0)).thenReturn(List.of());

        mockMvc.perform(get(BASE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("r1"))
                .andExpect(jsonPath("$.data[0].name").value("Leave alerts"));
        mockMvc.perform(get(BASE + "/executions").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].status").value("ACTIONS_DONE"))
                .andExpect(jsonPath("$.data[0].ruleId").value("r1"))
                .andExpect(jsonPath("$.data[0].ruleVersionNo").value(2));
        mockMvc.perform(get(BASE + "/executions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", org.hamcrest.Matchers.hasSize(0)));

        verify(workflowRuleService).listExecutions("tenant-1", null, null, 10);
        verify(workflowRuleService).listExecutions("tenant-1", null, null, 0);
    }

    @Test
    void executionsFiltersPassRuleStatusAndLimitThrough() throws Exception {
        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        Instant now = Instant.parse("2026-12-10T12:00:00Z");
        when(workflowRuleService.listExecutions("tenant-1", "r1", "ACTIONS_DONE", 25))
                .thenReturn(List.of(new WorkflowExecutionView("x9", "r1", 3, "leave.decided",
                        "ACTIONS_DONE", "{}", "{}", now)));

        mockMvc.perform(get(BASE + "/executions")
                        .param("ruleId", "r1").param("status", "ACTIONS_DONE").param("limit", "25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("x9"))
                .andExpect(jsonPath("$.data[0].ruleId").value("r1"));

        verify(workflowRuleService).listExecutions("tenant-1", "r1", "ACTIONS_DONE", 25);
    }

    @Test
    void executionsUnknownStatusIs400() throws Exception {
        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        when(workflowRuleService.listExecutions(anyString(), any(), any(), anyInt()))
                .thenThrow(new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "status must be one of EVALUATED, SKIPPED_NO_MATCH, ACTIONS_DONE, PARTIAL_FAILURE."));

        mockMvc.perform(get(BASE + "/executions").param("status", "BOGUS"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED));
    }

    @Test
    void updateEnableDisableAndDeleteDispatchToService() throws Exception {
        SessionContextHolder.set(sessionUser("OWNER"), "sess-1");
        when(workflowRuleService.updateRule(anyString(), anyString(),
                any(UpsertWorkflowRuleRequest.class))).thenReturn(view("r1", false));
        when(workflowRuleService.setEnabled("tenant-1", "r1", true)).thenReturn(view("r1", true));
        when(workflowRuleService.setEnabled("tenant-1", "r1", false)).thenReturn(view("r1", false));
        when(workflowRuleService.deleteRule("tenant-1", "r1")).thenReturn(view("r1", false));

        mockMvc.perform(put(BASE + "/r1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Leave alerts\",\"eventType\":\"leave.decided\","
                                + "\"actionsJson\":\"" + ACTIONS.replace("\"", "\\\"") + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
        mockMvc.perform(post(BASE + "/r1/enable"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));
        mockMvc.perform(post(BASE + "/r1/disable"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
        mockMvc.perform(delete(BASE + "/r1"))
                .andExpect(status().isOk());

        verify(workflowRuleService).setEnabled("tenant-1", "r1", true);
        verify(workflowRuleService).setEnabled("tenant-1", "r1", false);
        verify(workflowRuleService).deleteRule("tenant-1", "r1");
    }

    @Test
    void foreignTenantRuleIs404OnUpdate() throws Exception {
        SessionContextHolder.set(sessionUser("HR_ADMIN"), "sess-1");
        when(workflowRuleService.updateRule(anyString(), anyString(),
                any(UpsertWorkflowRuleRequest.class)))
                .thenThrow(new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Workflow rule not found."));

        mockMvc.perform(put(BASE + "/r-other")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"eventType\":\"leave.decided\","
                                + "\"actionsJson\":\"" + ACTIONS.replace("\"", "\\\"") + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.NOT_FOUND));
    }
}
