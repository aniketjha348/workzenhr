package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.attendance.domain.CorrectionStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data repository for {@link AttendanceRecord} (TS:
 * attendance.repository.server.ts). Tenant is a mandatory predicate on every
 * method here (master prompt §5.2: never trust an object ID alone); the
 * conditional-claim updates mirror the TS {@code updateMany ... checkIn /
 * checkOut IS NULL} atomic claims so concurrent punches cannot silently
 * overwrite each other.
 */
public interface AttendanceRecordRepository
        extends JpaRepository<AttendanceRecord, String>, JpaSpecificationExecutor<AttendanceRecord> {

    Optional<AttendanceRecord> findByTenantIdAndEmployeeIdAndDate(
            String tenantId, String employeeId, LocalDate date);

    Optional<AttendanceRecord> findByIdAndTenantId(String id, String tenantId);

    Optional<AttendanceRecord> findByIdAndTenantIdAndEmployeeId(
            String id, String tenantId, String employeeId);

    /** Open sessions (checked in, not checked out) on the given dates — TS {@code findOpenAttendanceRecordOnOtherDates}. */
    List<AttendanceRecord> findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
            String tenantId, String employeeId, Collection<LocalDate> dates);

    /** Check-out candidates across shift date + today/yesterday — TS {@code findAttendanceRecordsByDates}. */
    List<AttendanceRecord> findByTenantIdAndEmployeeIdAndDateInOrderByDateDesc(
            String tenantId, String employeeId, Collection<LocalDate> dates);

    List<AttendanceRecord> findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(
            String tenantId, String employeeId, LocalDate from, LocalDate to);

    List<AttendanceRecord> findByTenantIdAndDateBetweenOrderByDateAsc(
            String tenantId, LocalDate from, LocalDate to);

    /** Attendance rows for a batch of correction ids (DTO date join, tenant-scoped). */
    List<AttendanceRecord> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    /**
     * Atomic check-in claim on an existing row (TS updateMany where
     * {@code checkIn IS NULL}). {@code note} is computed by the caller:
     * null clears a stale system note on ABSENT/ON_LEAVE/HOLIDAY rows, as in TS.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update AttendanceRecord r set r.checkIn = :checkIn, r.status = :status, "
                    + "r.lateMinutes = :lateMinutes, r.source = :source, r.note = :note, "
                    + "r.updatedAt = :updatedAt "
                    + "where r.id = :id and r.tenantId = :tenantId and r.checkIn is null")
    int claimCheckIn(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("checkIn") LocalDateTime checkIn,
            @Param("status") AttendanceStatus status,
            @Param("lateMinutes") Integer lateMinutes,
            @Param("source") String source,
            @Param("note") String note,
            @Param("updatedAt") LocalDateTime updatedAt);

    /** Atomic check-out claim (TS updateMany where {@code checkOut IS NULL}). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update AttendanceRecord r set r.checkOut = :checkOut, "
                    + "r.workedMinutes = :workedMinutes, r.overtimeMinutes = :overtimeMinutes, "
                    + "r.updatedAt = :updatedAt "
                    + "where r.id = :id and r.tenantId = :tenantId and r.checkOut is null")
    int claimCheckOut(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("checkOut") LocalDateTime checkOut,
            @Param("workedMinutes") Integer workedMinutes,
            @Param("overtimeMinutes") Integer overtimeMinutes,
            @Param("updatedAt") LocalDateTime updatedAt);

    /**
     * Claim a record for a new pending correction (TS updateMany where
     * correctionStatus IS NULL or not PENDING). Returns 0 when a pending
     * correction already owns the row.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update AttendanceRecord r set r.correctionStatus = :status, r.updatedAt = :updatedAt "
                    + "where r.id = :id and r.tenantId = :tenantId "
                    + "and (r.correctionStatus is null or r.correctionStatus <> :pending)")
    int claimCorrectionPending(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("pending") CorrectionStatus pending,
            @Param("status") CorrectionStatus status,
            @Param("updatedAt") LocalDateTime updatedAt);

    /** Apply an approved correction's recomputed facts to the record (TS review transaction). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update AttendanceRecord r set r.checkIn = :checkIn, r.checkOut = :checkOut, "
                    + "r.status = :status, r.lateMinutes = :lateMinutes, "
                    + "r.workedMinutes = :workedMinutes, r.overtimeMinutes = :overtimeMinutes, "
                    + "r.correctionStatus = :correctionStatus, r.updatedAt = :updatedAt "
                    + "where r.id = :id and r.tenantId = :tenantId")
    int applyApprovedCorrection(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("checkIn") LocalDateTime checkIn,
            @Param("checkOut") LocalDateTime checkOut,
            @Param("status") AttendanceStatus status,
            @Param("lateMinutes") Integer lateMinutes,
            @Param("workedMinutes") Integer workedMinutes,
            @Param("overtimeMinutes") Integer overtimeMinutes,
            @Param("correctionStatus") CorrectionStatus correctionStatus,
            @Param("updatedAt") LocalDateTime updatedAt);

    /** Correction-status-only write used on rejection (TS review transaction). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update AttendanceRecord r set r.correctionStatus = :status, r.updatedAt = :updatedAt "
                    + "where r.id = :id and r.tenantId = :tenantId")
    int updateCorrectionStatus(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("status") CorrectionStatus status,
            @Param("updatedAt") LocalDateTime updatedAt);
}
