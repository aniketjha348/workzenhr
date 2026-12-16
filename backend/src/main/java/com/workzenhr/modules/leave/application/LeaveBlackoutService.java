package com.workzenhr.modules.leave.application;

import java.util.List;

/** V16 blackout-date administration (writes gated by leave:manage_types at the controller). */
public interface LeaveBlackoutService {

    List<LeaveBlackoutDTO> listBlackouts(LeaveActorContext ctx);

    LeaveBlackoutDTO createBlackout(LeaveActorContext ctx, CreateLeaveBlackoutRequest body);

    LeaveBlackoutDTO patchBlackout(LeaveActorContext ctx, String id, PatchLeaveBlackoutRequest body);

    DeleteLeaveTypeResponse deleteBlackout(LeaveActorContext ctx, String id);
}
