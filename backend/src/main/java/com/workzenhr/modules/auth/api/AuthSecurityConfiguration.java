package com.workzenhr.modules.auth.api;

import com.workzenhr.modules.attendance.biometric.api.ConnectorAuthFilter;
import com.workzenhr.modules.attendance.biometric.api.VendorPrefixedAuthFilter;
import com.workzenhr.modules.attendance.biometric.api.VendorRootAuthFilter;
import com.workzenhr.modules.attendance.biometric.application.BiometricConnectorService;
import com.workzenhr.modules.attendance.biometric.application.ConnectorTokenService;
import com.workzenhr.modules.attendance.biometric.application.DirectPushService;
import com.workzenhr.platform.tenant.api.TenantResolutionFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless security chain, ordered as a single deterministic pipeline:
 * {@code TenantResolutionFilter -> AuthSessionFilter -> ServerIdentityBoundaryFilter}
 * -> controllers.
 *
 * <p>Tenant resolution must run before session resolution so the boundary
 * filter can compare the host-derived tenant with the session tenant
 * (master prompt §5.1/§5.3). All three filters are registered only inside
 * this chain — container auto-registration is disabled below so each request
 * executes them exactly once, in this order, in production and in MockMvc
 * tests alike.
 *
 * <p>Spring Security's CSRF is off at the framework level because the chain
 * is stateless and the session cookie is the credential. CSRF is instead
 * enforced explicitly by {@link ServerIdentityBoundaryFilter}: every
 * cookie-authenticated mutation must echo the {@code workzenhr_csrf} cookie
 * in the {@code X-CSRF-Token} header (double-submit, constant-time compare
 * in {@link CsrfSupport}). Header-token clients are exempt because a browser
 * cannot set them cross-site without a preflight.
 *
 * <p>All paths are permitted at the edge; authentication and tenant binding
 * are enforced by the filters above plus {@code CurrentUserProvider.require*}
 * in services.
 */
@Configuration
public class AuthSecurityConfiguration {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   TenantResolutionFilter tenantResolutionFilter,
                                                   AuthRateLimitFilter rateLimitFilter,
                                                   AuthSessionFilter authSessionFilter,
                                                   ServerIdentityBoundaryFilter identityBoundaryFilter,
                                                   ConnectorAuthFilter connectorAuthFilterBean,
                                                   VendorPrefixedAuthFilter vendorPrefixedAuthFilterBean,
                                                   VendorRootAuthFilter vendorRootAuthFilterBean,
                                                   PublicEndpointRateLimitFilter publicRateLimitFilter)
            throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                // Same anchor, insertion order: tenant resolution, then session.
                .addFilterBefore(tenantResolutionFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(authSessionFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(identityBoundaryFilter, AuthSessionFilter.class)
                .addFilterAfter(connectorAuthFilterBean, ServerIdentityBoundaryFilter.class)
                .addFilterAfter(vendorPrefixedAuthFilterBean, ConnectorAuthFilter.class)
                .addFilterAfter(vendorRootAuthFilterBean, VendorPrefixedAuthFilter.class)
                .addFilterAfter(publicRateLimitFilter, VendorRootAuthFilter.class);
        return http.build();
    }

    @Bean
    public FilterRegistrationBean<AuthSessionFilter> authSessionFilterRegistration(AuthSessionFilter filter) {
        FilterRegistrationBean<AuthSessionFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<TenantResolutionFilter> tenantResolutionFilterRegistration(
            TenantResolutionFilter filter) {
        FilterRegistrationBean<TenantResolutionFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<ServerIdentityBoundaryFilter> identityBoundaryFilterRegistration(
            ServerIdentityBoundaryFilter filter) {
        FilterRegistrationBean<ServerIdentityBoundaryFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * Machine-authentication filter for /api/v1/device/** (Wave BF).
     * Runs after the identity boundary (device surface carries a connector
     * token, not a user session); container auto-registration is disabled so
     * it executes exactly once inside the security chain.
     */
    /**
     * Builds the machine-authentication filter for /api/v1/device/**.
     * The service is taken through an {@link ObjectProvider} so the filter
     * itself never needs the service bean at construction time; the provider
     * is only dereferenced per-request inside {@code doFilterInternal}.
     */
    @Bean
    public ConnectorAuthFilter connectorAuthFilter(ObjectProvider<BiometricConnectorService> svc,
                                                   ConnectorTokenService tokenService) {
        return new ConnectorAuthFilter(svc, tokenService);
    }

    @Bean
    public FilterRegistrationBean<ConnectorAuthFilter> connectorAuthFilterRegistration(
            ConnectorAuthFilter filter) {
        FilterRegistrationBean<ConnectorAuthFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * Prefixed vendor direct-push filter (Wave BG):
     * {@code /api/v1/vendors/{connectorToken}/...} reuses the connector token.
     * Bean built via {@link ObjectProvider} (never a {@code @Component}),
     * container auto-registration disabled — chain-only execution after the
     * connector filter.
     */
    @Bean
    public VendorPrefixedAuthFilter vendorPrefixedAuthFilter(ObjectProvider<BiometricConnectorService> svc,
                                                             ConnectorTokenService tokenService) {
        return new VendorPrefixedAuthFilter(svc, tokenService);
    }

    @Bean
    public FilterRegistrationBean<VendorPrefixedAuthFilter> vendorPrefixedAuthFilterRegistration(
            VendorPrefixedAuthFilter filter) {
        FilterRegistrationBean<VendorPrefixedAuthFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * Root vendor direct-push filter (Wave BG): {@code /iclock/**} and the
     * Matrix root paths resolved by device serial. Bean built via
     * {@link ObjectProvider}, auto-registration disabled — chain-only
     * execution after the prefixed vendor filter.
     */
    @Bean
    public VendorRootAuthFilter vendorRootAuthFilter(
            ObjectProvider<DirectPushService> svc,
            @Value("${workzenhr.attendance.biometric.root-mode-enabled:true}") boolean rootModeEnabled) {
        return new VendorRootAuthFilter(svc, rootModeEnabled);
    }

    @Bean
    public FilterRegistrationBean<VendorRootAuthFilter> vendorRootAuthFilterRegistration(
            VendorRootAuthFilter filter) {
        FilterRegistrationBean<VendorRootAuthFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /** Public-surface throttle ({@code /api/v1/public/**}): chain-only execution. */
    @Bean
    public FilterRegistrationBean<PublicEndpointRateLimitFilter> publicEndpointRateLimitFilterRegistration(
            PublicEndpointRateLimitFilter filter) {
        FilterRegistrationBean<PublicEndpointRateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
