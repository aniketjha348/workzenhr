package com.workzenhr.modules.auth.infrastructure;

import com.workzenhr.modules.auth.domain.TenantRole;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Custom roles inside a tenant workspace. Mirrors the TS Prisma reads
 * {@code tenantRole.findMany({ tenantId, deletedAt: null }, orderBy name)}
 * and {@code findFirst({ id, tenantId, deletedAt: null })}.
 */
public interface TenantRoleRepository extends JpaRepository<TenantRole, String> {

    List<TenantRole> findByTenantIdAndDeletedAtIsNullOrderByNameAsc(String tenantId);

    Optional<TenantRole> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);
}
