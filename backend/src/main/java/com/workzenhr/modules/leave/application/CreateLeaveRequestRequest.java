package com.workzenhr.modules.leave.application;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Port of TS {@code LeaveRequestCreateSchema}: leaveTypeId non-empty,
 * startDate/endDate YYYY-MM-DD and REAL calendar dates (the regex alone
 * admits 2026-02-30), startDate &lt;= endDate, reason trimmed 3..400
 * (trim enforced by service impl, as Zod {@code .trim()} did).
 */
public record CreateLeaveRequestRequest(
        @NotBlank @Size(min = 1) String leaveTypeId,
        @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Expected YYYY-MM-DD") String startDate,
        @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Expected YYYY-MM-DD") String endDate,
        @NotBlank @Size(min = 3, max = 400) String reason,
        /** V16: half-day request (single working day only; debits 0.5). Null/false = full day(s). */
        Boolean halfDay,
        /** V64: AM | PM for a half-day request (descriptive; optional for legacy clients). */
        @Pattern(regexp = "AM|PM", message = "Expected AM or PM") String halfDaySession,
        /** V64: supporting-document reference/description; required past the type threshold. */
        @Size(max = 500) String documentNote) {

    /** Pre-V16 4-field construction (existing callers/tests): full-day request. */
    public CreateLeaveRequestRequest(String leaveTypeId, String startDate, String endDate, String reason) {
        this(leaveTypeId, startDate, endDate, reason, null, null, null);
    }

    /** V16 5-field construction (existing callers/tests): half-day flag without a session. */
    public CreateLeaveRequestRequest(String leaveTypeId, String startDate, String endDate, String reason,
                                     Boolean halfDay) {
        this(leaveTypeId, startDate, endDate, reason, halfDay, null, null);
    }

    /** Mirrors the Zod refines; returns true when a field is absent/invalid
     *  shape so the field-level constraints report those instead. */
    @AssertTrue(message = "startDate and endDate must be real calendar dates, startDate not after endDate.")
    public boolean datesAreRealAndOrdered() {
        LocalDate start = parseOrNull(startDate);
        LocalDate end = parseOrNull(endDate);
        if (start == null || end == null) {
            return true;
        }
        return !start.isAfter(end);
    }

    private static LocalDate parseOrNull(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }
}
