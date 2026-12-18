package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.application.TenantFeatureOverridesJson;
import com.workzenhr.platform.tenant.TenantFeatureOverridePort;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Platformadmin-owned adapter for {@link TenantFeatureOverridePort}: reads the
 * tenant row's {@code feature_overrides} JSON (V54) through a single-column
 * projection. Unknown/blank tenants have no overrides.
 */
@Component
public class TenantFeatureOverridePortAdapter implements TenantFeatureOverridePort {

    private final TenantRepository tenantRepository;

    public TenantFeatureOverridePortAdapter(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    @Override
    public Map<String, Boolean> overrides(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return Map.of();
        }
        return tenantRepository.findFeatureOverridesById(tenantId)
                .map(TenantFeatureOverridesJson::parse)
                .orElse(Map.of());
    }
}
