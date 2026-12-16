package com.workzenhr.modules.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * Prisma model {@code Shift} (no {@code @@map}, so table is snake_case of the
 * model name). {@code employees Employee[]} is the inverse side of
 * {@code Employee.shiftId} and is intentionally not mapped here (cross-module
 * relation; see docs/modules/attendance.md).
 */
@Entity
@Table(name = "shift")
public class Shift {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "name", nullable = false)
    private String name;

    /** "HH:MM" clock time, as stored by Prisma (not a LocalTime). */
    @Column(name = "start_time", nullable = false)
    private String startTime;

    /** "HH:MM" clock time, as stored by Prisma (not a LocalTime). */
    @Column(name = "end_time", nullable = false)
    private String endTime;

    @Column(name = "break_minutes", nullable = false)
    private Integer breakMinutes = 60;

    @Column(name = "grace_minutes", nullable = false)
    private Integer graceMinutes = 15;

    @Column(name = "overtime_after_minutes", nullable = false)
    private Integer overtimeAfterMinutes = 45;

    @Column(name = "is_default", nullable = false)
    private Boolean isDefault = Boolean.FALSE;

    /** V13 classification (FIXED/FLEXIBLE/ROTATING/SPLIT/OVERNIGHT); default FIXED. */
    @Enumerated(EnumType.STRING)
    @Column(name = "shift_type", nullable = false)
    private ShiftType shiftType = ShiftType.FIXED;

    /** V13 core working hours ("HH:MM", nullable; both null = no core window). */
    @Column(name = "core_start_time")
    private String coreStartTime;

    @Column(name = "core_end_time")
    private String coreEndTime;

    /** V13 auto check-out mode; default NONE (existing behaviour: no auto close). */
    @Enumerated(EnumType.STRING)
    @Column(name = "auto_check_out_mode", nullable = false)
    private AutoCheckOutMode autoCheckOutMode = AutoCheckOutMode.NONE;

    /** V13 mode value: "HH:MM" for FIXED_TIME, minutes-as-text for AFTER_DURATION, else null. */
    @Column(name = "auto_check_out_value")
    private String autoCheckOutValue;

    /** V13 expected working minutes (nullable); informational/policy until a policy engine lands. */
    @Column(name = "expected_hours_minutes")
    private Integer expectedHoursMinutes;

    /** V13 worked-minutes threshold below which a day counts as half day (nullable). */
    @Column(name = "half_day_threshold_minutes")
    private Integer halfDayThresholdMinutes;

    /** V13 weekly off days 0=Sun..6=Sat, mirroring tenant.weekly_off_days; null = inherit tenant week. */
    @Column(name = "weekly_off_days", columnDefinition = "integer[]")
    private Integer[] weeklyOffDays;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public Shift() {
    }

    public Shift(String tenantId, String name, String startTime, String endTime) {
        this.tenantId = tenantId;
        this.name = name;
        this.startTime = startTime;
        this.endTime = endTime;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public void setEndTime(String endTime) {
        this.endTime = endTime;
    }

    public Integer getBreakMinutes() {
        return breakMinutes;
    }

    public void setBreakMinutes(Integer breakMinutes) {
        this.breakMinutes = breakMinutes;
    }

    public Integer getGraceMinutes() {
        return graceMinutes;
    }

    public void setGraceMinutes(Integer graceMinutes) {
        this.graceMinutes = graceMinutes;
    }

    public Integer getOvertimeAfterMinutes() {
        return overtimeAfterMinutes;
    }

    public void setOvertimeAfterMinutes(Integer overtimeAfterMinutes) {
        this.overtimeAfterMinutes = overtimeAfterMinutes;
    }

    public Boolean getIsDefault() {
        return isDefault;
    }

    public void setIsDefault(Boolean isDefault) {
        this.isDefault = isDefault;
    }

    public ShiftType getShiftType() {
        return shiftType;
    }

    public void setShiftType(ShiftType shiftType) {
        this.shiftType = shiftType;
    }

    public String getCoreStartTime() {
        return coreStartTime;
    }

    public void setCoreStartTime(String coreStartTime) {
        this.coreStartTime = coreStartTime;
    }

    public String getCoreEndTime() {
        return coreEndTime;
    }

    public void setCoreEndTime(String coreEndTime) {
        this.coreEndTime = coreEndTime;
    }

    public AutoCheckOutMode getAutoCheckOutMode() {
        return autoCheckOutMode;
    }

    public void setAutoCheckOutMode(AutoCheckOutMode autoCheckOutMode) {
        this.autoCheckOutMode = autoCheckOutMode;
    }

    public String getAutoCheckOutValue() {
        return autoCheckOutValue;
    }

    public void setAutoCheckOutValue(String autoCheckOutValue) {
        this.autoCheckOutValue = autoCheckOutValue;
    }

    public Integer getExpectedHoursMinutes() {
        return expectedHoursMinutes;
    }

    public void setExpectedHoursMinutes(Integer expectedHoursMinutes) {
        this.expectedHoursMinutes = expectedHoursMinutes;
    }

    public Integer getHalfDayThresholdMinutes() {
        return halfDayThresholdMinutes;
    }

    public void setHalfDayThresholdMinutes(Integer halfDayThresholdMinutes) {
        this.halfDayThresholdMinutes = halfDayThresholdMinutes;
    }

    public Integer[] getWeeklyOffDays() {
        return weeklyOffDays;
    }

    public void setWeeklyOffDays(Integer[] weeklyOffDays) {
        this.weeklyOffDays = weeklyOffDays;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }
}
