package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.domain.HrTask;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Port of {@code repositories/task.repository.server.ts} (+ exit-progress reads). */
public interface HrTaskRepository extends JpaRepository<HrTask, String> {

    /**
     * listTasks: tenant-scoped, soft-deleted excluded, newest first;
     * kind/status/employeeId filters are optional (null = no filter),
     * mirroring TaskListQuerySchema.
     */
    @Query("""
            select t from HrTask t
            where t.tenantId = :tenantId
              and t.deletedAt is null
              and (:kind is null or t.kind = :kind)
              and (:status is null or t.status = :status)
              and (:employeeId is null or t.employeeId = :employeeId)
            order by t.createdAt desc
            """)
    Page<HrTask> search(@Param("tenantId") String tenantId,
                        @Param("kind") String kind,
                        @Param("status") String status,
                        @Param("employeeId") String employeeId,
                        Pageable pageable);

    Optional<HrTask> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /** Exit detail checklist: oldest first. */
    List<HrTask> findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(
            String tenantId, String exitRecordId);

    /** Per-exit task progress for the exit register (one query, avoids N+1). */
    List<HrTask> findByTenantIdAndExitRecordIdInAndDeletedAtIsNull(String tenantId, List<String> exitRecordIds);
}
