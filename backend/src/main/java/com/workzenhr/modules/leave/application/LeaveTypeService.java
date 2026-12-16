package com.workzenhr.modules.leave.application;

/**
 * Port of TS services/leave-type.service.server.ts (interface only).
 * TS route gates stay at the api layer in the impl phase: list = any
 * workspace member; create/patch/delete = perm leave:manage_types +
 * maintenance gate + feature gate. Audits: leave.type.created /
 * leave.type.updated / leave.type.deleted (tenant audit, cross-module).
 * Delete is soft (deletedAt); blocked while requests exist
 * (TS 409 LEAVE_TYPE_IN_USE -&gt; BusinessException in impl).
 */
public interface LeaveTypeService {

    /** GET /leave/types - every non-deleted type in the tenant, by name. */
    LeaveTypeListResponse listLeaveTypes(LeaveActorContext ctx);

    /** POST /leave/types - TS defaults applied to absent fields. */
    LeaveTypeResponse createLeaveType(LeaveActorContext ctx, CreateLeaveTypeRequest body);

    /** PATCH /leave/types/[id] - only present fields applied. */
    LeaveTypeResponse patchLeaveType(LeaveActorContext ctx, String id, PatchLeaveTypeRequest body);

    /** DELETE /leave/types/[id] - soft delete; 409 in TS when in use. */
    DeleteLeaveTypeResponse deleteLeaveType(LeaveActorContext ctx, String id);
}
