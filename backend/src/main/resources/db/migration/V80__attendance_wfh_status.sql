-- Approved work-from-home days become attendance markers instead of absent
-- days, so payroll's LOP feed (which counts only ABSENT/HALF_DAY) never
-- deducts them. Widen the V1 status CHECK additively; existing rows and the
-- unique (tenant, employee, date) rule are untouched.
alter table attendance_record drop constraint attendance_record_status_check;
alter table attendance_record add constraint attendance_record_status_check
    check (status in ('PRESENT','LATE','ABSENT','ON_LEAVE','HALF_DAY','HOLIDAY','WFH'));
