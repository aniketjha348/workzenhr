package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Payload of {@code GET /ess/team}: the manager's direct reports as one pulse
 * view (roster + today's attendance + on-leave + pending requests). Empty for
 * a user with no direct reports. {@code attendanceVisible} mirrors the
 * {@code attendance:read_all} gate: without it the member attendance fields
 * are null and the present/absent counters stay zero rather than leaking a
 * whole team's punch state.
 */
public record EssTeamResponse(
        List<EssTeamMemberDTO> members,
        boolean attendanceVisible,
        int present,
        int absent,
        int onLeave,
        int pendingRequests) {

    public EssTeamResponse {
        members = members == null ? List.of() : List.copyOf(members);
    }

    public static EssTeamResponse empty() {
        return new EssTeamResponse(List.of(), false, 0, 0, 0, 0);
    }
}
