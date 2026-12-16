package com.workzenhr.modules.assets.infrastructure;

import com.workzenhr.modules.assets.domain.Asset;
import com.workzenhr.modules.assets.domain.AssetStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/**
 * Asset register reads/writes. Every lookup is tenant-scoped and filters the
 * {@code deletedAt} soft delete, as in the TS repository
 * ({@code asset.repository.server.ts}).
 *
 * <p>The two {@code @Modifying} writes are the status-guarded transitions the
 * TS guarded {@code updateMany} calls rely on: allocate flips
 * {@code AVAILABLE -> ASSIGNED} and retire flips
 * {@code AVAILABLE -> RETIRED}. A zero row count means another request won the
 * race (or the asset is assigned / already retired) and the service raises a
 * CONFLICT — never check-then-save.
 */
public interface AssetRepository extends JpaRepository<Asset, String>, JpaSpecificationExecutor<Asset> {

    Optional<Asset> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    boolean existsByTenantIdAndSerialNumberIgnoreCaseAndDeletedAtIsNull(String tenantId, String serialNumber);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Asset a
               set a.status = :to, a.updatedAt = current_timestamp
             where a.id = :id
               and a.tenantId = :tenantId
               and a.deletedAt is null
               and a.status = :from""")
    int transitionStatus(@Param("id") String id,
                         @Param("tenantId") String tenantId,
                         @Param("from") AssetStatus from,
                         @Param("to") AssetStatus to);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Asset a
               set a.deletedAt = current_timestamp
             where a.id = :id
               and a.tenantId = :tenantId
               and a.deletedAt is null""")
    int softDelete(@Param("id") String id, @Param("tenantId") String tenantId);
}
