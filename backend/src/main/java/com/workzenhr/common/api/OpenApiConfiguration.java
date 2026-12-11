package com.workzenhr.common.api;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI / springdoc configuration (master prompt §10: generated docs with
 * auth requirements, consistent envelopes, stable codes).
 *
 * <p>Every JSON response uses the {@code {success, data, error, errorCode}}
 * envelope (see {@code com.workzenhr.common.ApiResponse}); per-endpoint
 * {@code @Operation} annotations are a follow-up — this class only wires the
 * document, its security schemes and the four route groups.
 *
 * <p>Security model: the root {@link OpenAPI} bean deliberately carries
 * <b>no</b> global security item, so nothing is inherited by the public
 * group. Instead each secured group adds its requirements via an
 * {@link OpenApiCustomizer} (springdoc 2.8.6 {@code GroupedOpenApi.Builder}
 * has no {@code addSecurityItem} of its own): {@code bearerAuth} OR
 * {@code sessionCookie} — header-or-cookie session transport, send one.
 */
@Configuration
public class OpenApiConfiguration {

    /** {@code Authorization: Bearer <token>} transport (JWT or opaque session token). */
    public static final String BEARER_AUTH_SCHEME = "bearerAuth";

    /** Browser cookie transport, alternative to {@link #BEARER_AUTH_SCHEME}. */
    public static final String SESSION_COOKIE_SCHEME = "sessionCookie";

    /** Session cookie name (auth cookie wave naming — keep exactly this). */
    public static final String SESSION_COOKIE_NAME = "workzenhr_session";

    /** Root document: info + security schemes. No global security item here. */
    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("WorkZenHR API")
                        .version("1.0")
                        .description("WorkZenHR REST API (master prompt §10). "
                                + "All JSON responses use the envelope {success, data, error, errorCode}: "
                                + "success=true with a data payload, or success=false with an error "
                                + "message and a stable errorCode. Authentication is per API group: "
                                + "the platform, tenant and auth groups require a session token "
                                + "(bearerAuth header, or the workzenhr_session cookie — see "
                                + "sessionCookie); the public group is unauthenticated. Tenant "
                                + "context is always resolved server-side from the validated host "
                                + "plus the session, never from client-supplied tenant identifiers."))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .description("Session-token transport: Authorization: Bearer <token> "
                                        + "(JWT or opaque WorkZenHR session token; the auth filter also "
                                        + "accepts the X-Session-Token header). Browser clients send the "
                                        + SESSION_COOKIE_NAME + " cookie instead — header-or-cookie, send one."))
                        .addSecuritySchemes(SESSION_COOKIE_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name(SESSION_COOKIE_NAME)
                                .description("Browser session cookie (" + SESSION_COOKIE_NAME + "). "
                                        + "Header-or-cookie session transport: send either this cookie "
                                        + "or Authorization: Bearer <token> (bearerAuth), not both.")));
    }

    /** Platform operator-console API ({@code /api/v1/platform/**}) — session required. */
    @Bean
    public GroupedOpenApi platformApi() {
        return GroupedOpenApi.builder()
                .group("platform")
                .displayName("Platform API")
                .pathsToMatch("/api/v1/platform/**")
                .addOpenApiCustomizer(sessionSecurity())
                .build();
    }

    /** Tenant workspace API ({@code /api/v1/tenant/**}) — session required. */
    @Bean
    public GroupedOpenApi tenantApi() {
        return GroupedOpenApi.builder()
                .group("tenant")
                .displayName("Tenant API")
                .pathsToMatch("/api/v1/tenant/**")
                .addOpenApiCustomizer(sessionSecurity())
                .build();
    }

    /** Public acquisition API ({@code /api/v1/public/**}) — intentionally unauthenticated. */
    @Bean
    public GroupedOpenApi publicApi() {
        return GroupedOpenApi.builder()
                .group("public")
                .displayName("Public API")
                .pathsToMatch("/api/v1/public/**")
                .build();
    }

    /** Auth API ({@code /api/v1/auth/**}) — most routes public, session routes secured. */
    @Bean
    public GroupedOpenApi authApi() {
        return GroupedOpenApi.builder()
                .group("auth")
                .displayName("Auth API")
                .pathsToMatch("/api/v1/auth/**")
                .addOpenApiCustomizer(sessionSecurity())
                .build();
    }

    /**
     * Per-group security: {@code bearerAuth} OR {@code sessionCookie} as two
     * separate requirements (either one alone satisfies the group).
     */
    private static OpenApiCustomizer sessionSecurity() {
        return openApi -> openApi
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH_SCHEME))
                .addSecurityItem(new SecurityRequirement().addList(SESSION_COOKIE_SCHEME));
    }
}
