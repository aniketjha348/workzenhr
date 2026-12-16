package com.workzenhr.platform.tenant.infrastructure;

import com.workzenhr.platform.tenant.HostTenantResolver;
import com.workzenhr.platform.tenant.TenantRegistryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the host-based {@link HostTenantResolver} bean from deployment
 * configuration (master prompt §5.1: never hardcode the apex domain).
 *
 * <p>Host divergence note: the recorded PRD/frontend uses a
 * {@code platform.} label for the platform console while the master prompt
 * and this backend's default use {@code admin.}. Keeping the admin host a
 * config value ({@code workzenhr.tenant.admin-host}) makes that divergence
 * decidable per deployment without any code change — flip the property,
 * not the resolver. The tenant suffix is likewise config
 * ({@code workzenhr.tenant.suffix}), overridable via
 * {@code WORKZENHR_TENANT_SUFFIX} / {@code WORKZENHR_TENANT_ADMIN_HOST}
 * (see {@code application.yml}).
 *
 * <p>Malformed configured hosts fail fast: {@link HostTenantResolver}'s
 * constructor rejects non-bare-host suffix/admin values with
 * {@link IllegalArgumentException} at startup.
 */
@Configuration
public class TenantResolutionConfiguration {

    @Bean
    public HostTenantResolver hostTenantResolver(
            TenantRegistryPort registry,
            @Value("${workzenhr.tenant.suffix:example.com}") String suffix,
            @Value("${workzenhr.tenant.admin-host:admin.example.com}") String adminHost) {
        return new HostTenantResolver(registry, suffix, adminHost);
    }
}
