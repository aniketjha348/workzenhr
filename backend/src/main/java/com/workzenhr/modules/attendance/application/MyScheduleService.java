package com.workzenhr.modules.attendance.application;

/**
 * Employee self-service shift schedule (#66): the signed-in employee's
 * assigned shift per day for an upcoming window, resolved from the server's
 * effective-dated shift assignments — never inferred from punches.
 */
public interface MyScheduleService {

    MyScheduleResponse getMySchedule(MyScheduleActorContext context, MyScheduleQuery query);
}
