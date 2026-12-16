package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.AttendanceCorrection;
import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data repository for {@link AttendanceCorrection} (TS:
 * correction.repository.server.ts). Every lookup is tenant-scoped; the
 * review claim mirrors the TS transaction's conditional
 * {@code updateMany ... status = PENDING}.
 */
public interface AttendanceCorrectionRepository
        extends JpaRepository<AttendanceCorrection, String>, JpaSpecificationExecutor<AttendanceCorrection> {

    Optional<AttendanceCorrection> findByIdAndTenantId(String id, String tenantId);

    Optional<AttendanceCorrection> findFirstByTenantIdAndAttendanceIdAndStatus(
            String tenantId, String attendanceId, CorrectionStatus status);

    /**
     * Atomic review claim (TS updateMany where status = PENDING): exactly one
     * concurrent reviewer wins; the loser gets 0 and must report
     * ALREADY_REVIEWED instead of double-applying.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update AttendanceCorrection c set c.status = :status, "
                    + "c.reviewerEmail = :reviewerEmail, c.reviewNote = :reviewNote, "
                    + "c.reviewedAt = :reviewedAt "
                    + "where c.id = :id and c.tenantId = :tenantId and c.status = :pending")
    int claimReview(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("pending") CorrectionStatus pending,
            @Param("status") CorrectionStatus status,
            @Param("reviewerEmail") String reviewerEmail,
            @Param("reviewNote") String reviewNote,
            @Param("reviewedAt") LocalDateTime reviewedAt);
}
