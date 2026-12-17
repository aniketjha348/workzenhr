package com.workzenhr.modules;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProviderImpl;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.communications.api.PollController;
import com.workzenhr.modules.communications.application.PollActorContext;
import com.workzenhr.modules.communications.application.PollService;
import com.workzenhr.modules.recruitment.api.CandidateController;
import com.workzenhr.modules.recruitment.api.InterviewController;
import com.workzenhr.modules.recruitment.api.JobOpeningController;
import com.workzenhr.modules.recruitment.application.CandidateActorContext;
import com.workzenhr.modules.recruitment.application.CandidateService;
import com.workzenhr.modules.recruitment.application.InterviewActorContext;
import com.workzenhr.modules.recruitment.application.InterviewService;
import com.workzenhr.modules.recruitment.application.JobActorContext;
import com.workzenhr.modules.recruitment.application.JobService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Direct API authorization regression tests for read endpoints whose navigation
 * entries are permission-filtered. Hiding a menu item is not an API boundary.
 */
class TenantReadPermissionTest {

    @AfterEach
    void clearSession() {
        SessionContextHolder.clear();
    }

    private static void authenticate(List<String> permissions) {
        SessionContextHolder.set(new CurrentUser(
                "u-1", "tenant-a", "hr@acme.test", "HR", "CUSTOM",
                "ACTIVE", null, false, permissions, SessionScope.TENANT), "s-1");
    }

    private static MockMvc mvc(Object controller) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void candidateListRequiresRecruitmentRead() throws Exception {
        CandidateService service = mock(CandidateService.class);
        authenticate(List.of("recruitment:write"));

        mvc(new CandidateController(service, new CurrentUserProviderImpl()))
                .perform(get("/api/v1/tenant/recruitment/candidates"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        verifyNoInteractions(service);
    }

    @Test
    void candidateListAllowsRecruitmentRead() throws Exception {
        CandidateService service = mock(CandidateService.class);
        authenticate(List.of("recruitment:read"));

        mvc(new CandidateController(service, new CurrentUserProviderImpl()))
                .perform(get("/api/v1/tenant/recruitment/candidates"))
                .andExpect(status().isOk());

        verify(service).listCandidates(
                any(CandidateActorContext.class), isNull(), isNull(), isNull(), eq(1), eq(20));
    }

    @Test
    void jobListRequiresRecruitmentRead() throws Exception {
        JobService service = mock(JobService.class);
        authenticate(List.of("recruitment:write"));

        mvc(new JobOpeningController(service, new CurrentUserProviderImpl()))
                .perform(get("/api/v1/tenant/recruitment/jobs"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        verifyNoInteractions(service);
    }

    @Test
    void jobListAllowsRecruitmentRead() throws Exception {
        JobService service = mock(JobService.class);
        authenticate(List.of("recruitment:read"));

        mvc(new JobOpeningController(service, new CurrentUserProviderImpl()))
                .perform(get("/api/v1/tenant/recruitment/jobs"))
                .andExpect(status().isOk());

        verify(service).listJobs(
                any(JobActorContext.class), isNull(), eq(1), eq(50));
    }

    @Test
    void interviewListRequiresRecruitmentRead() throws Exception {
        InterviewService service = mock(InterviewService.class);
        authenticate(List.of("recruitment:write"));

        mvc(new InterviewController(service, new CurrentUserProviderImpl()))
                .perform(get("/api/v1/tenant/recruitment/interviews"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        verifyNoInteractions(service);
    }

    @Test
    void interviewListAllowsRecruitmentRead() throws Exception {
        InterviewService service = mock(InterviewService.class);
        authenticate(List.of("recruitment:read"));

        mvc(new InterviewController(service, new CurrentUserProviderImpl()))
                .perform(get("/api/v1/tenant/recruitment/interviews"))
                .andExpect(status().isOk());

        verify(service).listInterviews(
                any(InterviewActorContext.class), isNull(), eq(false), eq(1), eq(50));
    }

    @Test
    void pollListRequiresPollsVote() throws Exception {
        PollService service = mock(PollService.class);
        authenticate(List.of("polls:manage"));

        mvc(new PollController(service, new CurrentUserProviderImpl()))
                .perform(get("/api/v1/tenant/polls"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        verifyNoInteractions(service);
    }

    @Test
    void pollListAllowsPollsVote() throws Exception {
        PollService service = mock(PollService.class);
        authenticate(List.of("polls:vote"));

        mvc(new PollController(service, new CurrentUserProviderImpl()))
                .perform(get("/api/v1/tenant/polls"))
                .andExpect(status().isOk());

        verify(service).listPolls(any(PollActorContext.class));
    }
}
