package com.workzenhr.modules.recruitment.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.workzenhr.common.api.GlobalExceptionHandler;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProviderImpl;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.recruitment.application.CandidatePatchResponseDTO;
import com.workzenhr.modules.recruitment.application.CandidateService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * TS SEC-04: PATCH /recruitment/candidates/{id} with {@code createEmployee=true}
 * hires the candidate into an employee profile, so it requires
 * {@code employees:write} on top of {@code recruitment:write}.
 */
class CandidateControllerPermissionTest {

    private static final String URL = "/api/v1/tenant/recruitment/candidates/cand-1";

    @AfterEach
    void clearSession() {
        SessionContextHolder.clear();
    }

    private static MockMvc mvc(CandidateService service, List<String> permissions) {
        SessionContextHolder.set(new CurrentUser("u-1", "tenant-a", "hr@acme.test", "HR",
                "HR_ADMIN", "ACTIVE", null, false, permissions, SessionScope.TENANT), "s-1");
        CandidateController controller = new CandidateController(service, new CurrentUserProviderImpl());
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void createEmployeeWithoutEmployeesWritePermissionIsForbidden() throws Exception {
        CandidateService service = mock(CandidateService.class);
        MockMvc mvc = mvc(service, List.of("recruitment:write"));

        mvc.perform(patch(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stage\":\"HIRED\",\"createEmployee\":true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        verify(service, never()).patchCandidate(any(), any(), any());
    }

    @Test
    void createEmployeeWithEmployeesWritePermissionDelegates() throws Exception {
        CandidateService service = mock(CandidateService.class);
        when(service.patchCandidate(any(), eq("cand-1"), any()))
                .thenReturn(new CandidatePatchResponseDTO(null, "emp-9"));
        MockMvc mvc = mvc(service, List.of("recruitment:write", "employees:write"));

        mvc.perform(patch(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stage\":\"HIRED\",\"createEmployee\":true}"))
                .andExpect(status().isOk());

        verify(service).patchCandidate(any(), eq("cand-1"), any());
    }

    @Test
    void plainPatchStillNeedsOnlyRecruitmentWrite() throws Exception {
        CandidateService service = mock(CandidateService.class);
        when(service.patchCandidate(any(), eq("cand-1"), any()))
                .thenReturn(new CandidatePatchResponseDTO(null, null));
        MockMvc mvc = mvc(service, List.of("recruitment:write"));

        mvc.perform(patch(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":4}"))
                .andExpect(status().isOk());

        verify(service).patchCandidate(any(), eq("cand-1"), any());
    }
}
