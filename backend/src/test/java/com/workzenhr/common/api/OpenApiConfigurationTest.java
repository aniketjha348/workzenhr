package com.workzenhr.common.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.Test;
import org.springdoc.core.models.GroupedOpenApi;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plain-unit checks for {@link OpenApiConfiguration} (no Spring context):
 * document info, security scheme definitions, the four route groups and
 * their per-group security (secured groups gain bearerAuth/sessionCookie;
 * the public group — and the root document — gain none).
 */
class OpenApiConfigurationTest {

    private final OpenApiConfiguration config = new OpenApiConfiguration();

    @Test
    void openApiInfoNamesTheEnvelopeAndPerGroupAuth() {
        OpenAPI openApi = config.openAPI();

        assertNotNull(openApi.getInfo());
        assertEquals("WorkZenHR API", openApi.getInfo().getTitle());
        assertEquals("1.0", openApi.getInfo().getVersion());
        assertTrue(openApi.getInfo().getDescription().contains("{success, data, error, errorCode}"));
        assertTrue(openApi.getInfo().getDescription().contains("errorCode"));
        assertTrue(openApi.getInfo().getDescription().contains("bearerAuth"));
        assertTrue(openApi.getInfo().getDescription().contains("workzenhr_session"));
    }

    @Test
    void openApiDefinesBearerAndSessionCookieSchemesWithoutGlobalSecurity() {
        OpenAPI openApi = config.openAPI();

        assertNotNull(openApi.getComponents());
        assertEquals(2, openApi.getComponents().getSecuritySchemes().size());

        SecurityScheme bearer = openApi.getComponents().getSecuritySchemes()
                .get(OpenApiConfiguration.BEARER_AUTH_SCHEME);
        assertNotNull(bearer);
        assertEquals(SecurityScheme.Type.HTTP, bearer.getType());
        assertEquals("bearer", bearer.getScheme());
        assertTrue(bearer.getDescription().contains("Authorization: Bearer"));

        SecurityScheme cookie = openApi.getComponents().getSecuritySchemes()
                .get(OpenApiConfiguration.SESSION_COOKIE_SCHEME);
        assertNotNull(cookie);
        assertEquals(SecurityScheme.Type.APIKEY, cookie.getType());
        assertEquals(SecurityScheme.In.COOKIE, cookie.getIn());
        assertEquals("workzenhr_session", cookie.getName());
        assertEquals(OpenApiConfiguration.SESSION_COOKIE_NAME, cookie.getName());

        // No global requirement on the root document: the public group must
        // not inherit one — security is added per secured group instead.
        assertNull(openApi.getSecurity());
    }

    @Test
    void groupsMatchTheirRoutePrefixes() {
        assertGroup(config.platformApi(), "platform", "/api/v1/platform/**");
        assertGroup(config.tenantApi(), "tenant", "/api/v1/tenant/**");
        assertGroup(config.publicApi(), "public", "/api/v1/public/**");
        assertGroup(config.authApi(), "auth", "/api/v1/auth/**");
    }

    @Test
    void securedGroupsRequireBearerOrSessionCookiePublicGroupRequiresNothing() {
        assertSecured(config.platformApi());
        assertSecured(config.tenantApi());
        assertSecured(config.authApi());

        GroupedOpenApi publicGroup = config.publicApi();
        assertTrue(publicGroup.getOpenApiCustomizers().isEmpty(),
                "public group must not add any security requirement");
    }

    private void assertGroup(GroupedOpenApi group, String name, String pathPattern) {
        assertEquals(name, group.getGroup());
        assertEquals(List.of(pathPattern), group.getPathsToMatch());
    }

    /**
     * Applies the group's customizers to a fresh document (as springdoc
     * does per group) and checks the resulting security requirements:
     * bearerAuth and sessionCookie as alternatives (either one suffices).
     */
    private void assertSecured(GroupedOpenApi group) {
        assertEquals(1, group.getOpenApiCustomizers().size(),
                group.getGroup() + " should carry exactly the session-security customizer");

        OpenAPI document = new OpenAPI();
        group.getOpenApiCustomizers().forEach(customizer -> customizer.customise(document));

        assertNotNull(document.getSecurity(), group.getGroup() + " should require security");
        assertEquals(2, document.getSecurity().size());
        assertTrue(document.getSecurity().stream()
                        .anyMatch(req -> req.containsKey(OpenApiConfiguration.BEARER_AUTH_SCHEME)),
                group.getGroup() + " should require bearerAuth");
        assertTrue(document.getSecurity().stream()
                        .anyMatch(req -> req.containsKey(OpenApiConfiguration.SESSION_COOKIE_SCHEME)),
                group.getGroup() + " should accept the sessionCookie alternative");
        for (SecurityRequirement requirement : document.getSecurity()) {
            assertEquals(1, requirement.size(), "each requirement is a single alternative");
        }
    }
}
