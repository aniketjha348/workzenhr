package com.workzenhr.modules.recruitment.application;

/**
 * Manpower requisitions (issue #112): headcount requests with a budget that
 * must be approved before they feed a job opening. Tenants are server-derived
 * from the actor context; a requisition is always read/written in its tenant.
 */
public interface RequisitionService {

    RequisitionListResponse listRequisitions(JobActorContext ctx);

    RequisitionDTO createRequisition(JobActorContext ctx, RequisitionCreateRequest body);

    /** Edits request fields while PENDING (409 afterwards). */
    RequisitionDTO patchRequisition(JobActorContext ctx, String id, RequisitionPatchRequest body);

    /** PENDING → APPROVED and creates the linked OPEN job opening. */
    RequisitionDTO approveRequisition(JobActorContext ctx, String id, RequisitionPatchRequest body);

    /** PENDING → REJECTED with an optional decision note. */
    RequisitionDTO rejectRequisition(JobActorContext ctx, String id, RequisitionPatchRequest body);

    /** APPROVED → CLOSED (the opening's own status is not changed). */
    RequisitionDTO closeRequisition(JobActorContext ctx, String id);
}
