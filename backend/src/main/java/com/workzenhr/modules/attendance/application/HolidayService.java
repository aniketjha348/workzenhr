package com.workzenhr.modules.attendance.application;

/**
 * Holiday operations (TS: holiday.service.server.ts — listHolidays /
 * createHoliday / patchHoliday / deleteHoliday).
 * Implementations are ported later; this skeleton declares the contract only.
 */
public interface HolidayService {

    /** GET /attendance/holidays — holidays of a year (default: current year). */
    HolidayListResponse listHolidays(HolidayActorContext context, HolidayListQuery query);

    /** POST /attendance/holidays — create (type defaults to PUBLIC). */
    HolidayDTO createHoliday(HolidayActorContext context, HolidayCreateRequest request);

    /** PATCH /attendance/holidays/{id}. */
    HolidayDTO patchHoliday(HolidayActorContext context, String id, HolidayPatchRequest request);

    /** DELETE /attendance/holidays/{id} — soft delete; returns true on success. */
    boolean deleteHoliday(HolidayActorContext context, String id);
}
