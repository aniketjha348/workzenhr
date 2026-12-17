package com.workzenhr.modules.communications.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProviderImpl;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.communications.application.AnnouncementActorContext;
import com.workzenhr.modules.communications.application.AnnouncementListResponse;
import com.workzenhr.modules.communications.application.AnnouncementService;
import com.workzenhr.modules.communications.application.PollActorContext;
import com.workzenhr.modules.communications.application.PollListResponse;
import com.workzenhr.modules.communications.application.PollService;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class DepartmentAudienceControllerTest {

    @AfterEach
    void clearSession() {
        SessionContextHolder.clear();
    }

    private static void authenticate(String employeeId) {
        SessionContextHolder.set(new CurrentUser(
                "user-1", "tenant-1", "person@example.test", "Person", "EMPLOYEE",
                "ACTIVE", employeeId, false, List.of("polls:vote"), SessionScope.TENANT), "session-1");
    }

    @Test
    void announcementListUsesDepartmentFromAuthenticatedEmployee() throws Exception {
        authenticate("employee-1");
        AnnouncementService service = mock(AnnouncementService.class);
        EmployeeDirectoryPort directory = mock(EmployeeDirectoryPort.class);
        when(directory.departmentIdOf("tenant-1", "employee-1")).thenReturn(Optional.of("dept-7"));
        when(service.listAnnouncements(any(), any(), any()))
                .thenReturn(new AnnouncementListResponse(List.of(), 0, 1, 15));

        AnnouncementController controller =
                new AnnouncementController(service, new CurrentUserProviderImpl());
        controller.setEmployeeDirectoryPort(directory);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        mvc.perform(get("/api/v1/tenant/announcements")).andExpect(status().isOk());

        ArgumentCaptor<AnnouncementActorContext> actor = ArgumentCaptor.forClass(AnnouncementActorContext.class);
        verify(service).listAnnouncements(actor.capture(), any(), any());
        org.assertj.core.api.Assertions.assertThat(actor.getValue().actorDepartmentId()).isEqualTo("dept-7");
        verify(directory).departmentIdOf("tenant-1", "employee-1");
    }

    @Test
    void pollListUsesDepartmentFromAuthenticatedEmployee() throws Exception {
        authenticate("employee-1");
        PollService service = mock(PollService.class);
        EmployeeDirectoryPort directory = mock(EmployeeDirectoryPort.class);
        when(directory.departmentIdOf("tenant-1", "employee-1")).thenReturn(Optional.of("dept-7"));
        when(service.listPolls(any())).thenReturn(new PollListResponse(List.of()));

        PollController controller = new PollController(service, new CurrentUserProviderImpl());
        controller.setEmployeeDirectoryPort(directory);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        mvc.perform(get("/api/v1/tenant/polls")).andExpect(status().isOk());

        ArgumentCaptor<PollActorContext> actor = ArgumentCaptor.forClass(PollActorContext.class);
        verify(service).listPolls(actor.capture());
        org.assertj.core.api.Assertions.assertThat(actor.getValue().actorDepartmentId()).isEqualTo("dept-7");
        verify(directory).departmentIdOf("tenant-1", "employee-1");
    }

    @Test
    void departmentLookupIsSkippedForUnlinkedEmployeeAndRemainsFailClosed() throws Exception {
        authenticate(null);
        PollService service = mock(PollService.class);
        EmployeeDirectoryPort directory = mock(EmployeeDirectoryPort.class);
        when(service.listPolls(any())).thenReturn(new PollListResponse(List.of()));

        PollController controller = new PollController(service, new CurrentUserProviderImpl());
        controller.setEmployeeDirectoryPort(directory);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        mvc.perform(get("/api/v1/tenant/polls")).andExpect(status().isOk());

        ArgumentCaptor<PollActorContext> actor = ArgumentCaptor.forClass(PollActorContext.class);
        verify(service).listPolls(actor.capture());
        org.assertj.core.api.Assertions.assertThat(actor.getValue().actorDepartmentId()).isNull();
        verify(directory, never()).departmentIdOf(any(), any());
    }
}
