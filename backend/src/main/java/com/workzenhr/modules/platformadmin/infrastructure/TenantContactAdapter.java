package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.platform.tenant.TenantContactPort;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Platformadmin-owned adapter for {@link TenantContactPort}: owner contact
 * straight from the tenant row, field-bounded (no settings, no credentials).
 */
@Component
@Transactional(readOnly = true)
public class TenantContactAdapter implements TenantContactPort {

    private final TenantRepository tenantRepository;

    public TenantContactAdapter(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    @Override
    public Optional<OwnerContact> ownerOf(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.empty();
        }
        return tenantRepository.findById(tenantId)
                .map(tenant -> new OwnerContact(
                        tenant.getId(),
                        tenant.getName(),
                        tenant.getSlug(),
                        tenant.getOwnerName(),
                        tenant.getOwnerEmail()));
    }
}
