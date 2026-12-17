package com.workzenhr.modules.attendance.application;

/** Work From Home request workflow (issue #64): create, list, decide, cancel, policy. */
public interface WfhService {

    /** POST /attendance/wfh/requests (session employee only). */
    WfhRequestResponse createRequest(WfhActorContext context, WfhCreateRequest request);

    /** PATCH /attendance/wfh/requests/{id} — approve/reject/cancel. */
    WfhDecisionResponse decideRequest(WfhActorContext context, String id, WfhActionRequest request);

    /** GET /attendance/wfh/requests?scope=&amp;status=&amp;page=&amp;pageSize= */
    WfhListResponse listRequests(WfhActorContext context, WfhQuery query);

    /** GET /attendance/wfh/policy */
    WfhPolicyResponse getPolicy(WfhActorContext context);

    /** PUT /attendance/wfh/policy (settings:manage) */
    WfhPolicyResponse updatePolicy(WfhActorContext context, WfhPolicyUpdateRequest request);
}
