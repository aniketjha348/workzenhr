-- The approvals UI offers WFH and EMPLOYEE_PROFILE, and the services already
-- accept them; V1's inline CHECKs did not. Widen them additively.
alter table approval_workflow drop constraint approval_workflow_module_check;
alter table approval_workflow add constraint approval_workflow_module_check
    check (module in ('LEAVE','ATTENDANCE_CORRECTION','EXPENSE','LETTER','EXIT','WFH','EMPLOYEE_PROFILE'));

alter table approval_step drop constraint approval_step_module_check;
alter table approval_step add constraint approval_step_module_check
    check (module in ('LEAVE','ATTENDANCE_CORRECTION','EXPENSE','LETTER','EXIT','WFH','EMPLOYEE_PROFILE'));
