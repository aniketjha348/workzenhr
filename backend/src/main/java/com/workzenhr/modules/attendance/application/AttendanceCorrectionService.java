package com.workzenhr.modules.attendance.application;

/**
 * Correction operations (TS: correction.service.server.ts re-exporting
 * correction-list / correction-create / correction-review services).
 * Implementations are ported later; this skeleton declares the contract only.
 */
public interface AttendanceCorrectionService {

    /** GET /attendance/corrections — all with attendance:read_all, else own only. */
    CorrectionListResponse listCorrections(CorrectionActorContext context, CorrectionListQuery query);

    /** POST /attendance/corrections — create for one of the caller's own records. */
    AttendanceCorrectionDTO createCorrection(CorrectionActorContext context, CorrectionCreateRequest request);

    /**
     * POST /attendance/corrections/preview — dry-run: same effective-pair
     * validation as create, plus resulting status/worked/overtime and LOP
     * delta. Nothing is written.
     */
    CorrectionPreviewResponse previewCorrection(
            CorrectionActorContext context, CorrectionPreviewRequest request);

    /** PATCH /attendance/corrections/{id} — approve/reject a pending correction. */
    AttendanceCorrectionDTO reviewCorrection(
            CorrectionActorContext context, String id, CorrectionReviewRequest request);
}
