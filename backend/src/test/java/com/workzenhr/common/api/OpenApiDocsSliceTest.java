package com.workzenhr.common.api;

import com.workzenhr.modules.auth.api.AuthRateLimitFilter;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.api.AuthSessionFilter;
import com.workzenhr.modules.reports.api.OverviewController;
import com.workzenhr.modules.reports.application.OverviewService;
import com.workzenhr.platform.tenant.api.TenantResolutionFilter;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Minimal {@code @WebMvcTest} slice proving springdoc serves the generated
 * document in a web-layer-only context (no DB / full application context).
 * {@link OverviewController} is the simplest controller in the codebase —
 * a single method depending on the single-method {@link OverviewService}
 * interface — so exactly one mock is needed.
 */
@WebMvcTest(
        controllers = OverviewController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {AuthSessionFilter.class, AuthRateLimitFilter.class, TenantResolutionFilter.class}))
@Import(OpenApiConfiguration.class)
// springdoc's own auto-configurations are not part of the @WebMvcTest
// auto-configuration subset, so its /v3/api-docs controller must be imported
// explicitly for the document to be reachable in this slice.
@ImportAutoConfiguration({
        SpringDocConfigProperties.class,
        SpringDocConfiguration.class,
        SpringDocWebMvcConfiguration.class
})
class OpenApiDocsSliceTest {

    @MockitoBean
    @SuppressWarnings("unused")
    private OverviewService overviewService;

    @MockitoBean
    @SuppressWarnings("unused")
    private CurrentUserProvider currentUserProvider;

    @MockitoBean
    @SuppressWarnings("unused")
    private TenantApiEntitlementPort tenantApiEntitlementPort;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser
    void apiDocsReturns200ContainingWorkZenHR() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("WorkZenHR")));
    }
}
