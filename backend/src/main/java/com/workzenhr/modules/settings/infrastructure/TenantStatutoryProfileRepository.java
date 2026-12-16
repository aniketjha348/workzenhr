package com.workzenhr.modules.settings.infrastructure;

import com.workzenhr.modules.settings.domain.TenantStatutoryProfile;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * One statutory profile per tenant ({@code tenantId} unique). The service
 * upserts by loading through {@link #findByTenantId(String)} and saving —
 * the Java equivalent of the TS Prisma {@code upsert({ where: { tenantId } })}.
 */
public interface TenantStatutoryProfileRepository extends JpaRepository<TenantStatutoryProfile, String> {

    Optional<TenantStatutoryProfile> findByTenantId(String tenantId);
}
