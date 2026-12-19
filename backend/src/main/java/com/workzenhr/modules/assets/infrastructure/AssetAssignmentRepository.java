package com.workzenhr.modules.assets.infrastructure;

import com.workzenhr.modules.assets.domain.AssetAssignment;
import com.workzenhr.modules.assets.domain.AssetReturnCondition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Assignment history reads/writes. An <em>open</em> assignment has
 * {@code returnedAt IS NULL}; the DTO's {@code assignedTo*} values come from
 * it and {@code assignmentCount} is the full history size for the asset.
 */
public interface AssetAssignmentRepository extends JpaRepository<AssetAssignment, String> {

    Optional<AssetAssignment> findFirstByTenantIdAndAssetIdAndReturnedAtIsNullOrderByAssignedAtDesc(
            String tenantId, String assetId);

    long countByTenantIdAndAssetId(String tenantId, String assetId);

    /** F&F counter (AssetCustodyPort): assignments still held by one employee. */
    long countByTenantIdAndEmployeeIdAndReturnedAtIsNull(String tenantId, String employeeId);

    /** Employee 360°: open assignments (assets currently held) for one employee. */
    List<AssetAssignment> findByTenantIdAndEmployeeIdAndReturnedAtIsNull(String tenantId, String employeeId);

    List<AssetAssignment> findByTenantIdAndAssetIdInOrderByAssignedAtDesc(
            String tenantId, Collection<String> assetIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update AssetAssignment aa
               set aa.returnedAt = :returnedAt,
                   aa.returnCondition = :condition,
                   aa.note = :note
             where aa.id = :id
               and aa.tenantId = :tenantId
               and aa.returnedAt is null""")
    int close(@Param("id") String id,
              @Param("tenantId") String tenantId,
              @Param("returnedAt") LocalDateTime returnedAt,
              @Param("condition") AssetReturnCondition condition,
              @Param("note") String note);
}
