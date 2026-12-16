package com.workzenhr.modules.settings.infrastructure;

import com.workzenhr.modules.settings.domain.TenantStatutoryProfile;
import com.workzenhr.platform.tenant.TenantTaxIdentityPort;
import org.springframework.stereotype.Component;

/**
 * Settings-owned adapter for {@link TenantTaxIdentityPort} over the
 * tenant statutory profile (one row per tenant). Blank values stay null;
 * a missing row yields a blank identity rather than failing the export.
 */
@Component
public class TenantTaxIdentityPortAdapter implements TenantTaxIdentityPort {

    private final TenantStatutoryProfileRepository repository;

    public TenantTaxIdentityPortAdapter(TenantStatutoryProfileRepository repository) {
        this.repository = repository;
    }

    @Override
    public TenantTaxIdentity find(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return new TenantTaxIdentity(null, null);
        }
        TenantStatutoryProfile profile = repository.findByTenantId(tenantId).orElse(null);
        if (profile == null) {
            return new TenantTaxIdentity(null, null);
        }
        return new TenantTaxIdentity(blankToNull(profile.getTan()), blankToNull(profile.getPan()));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
