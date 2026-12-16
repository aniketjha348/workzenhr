package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * Contractor 26Q challan register + quarterly summary (V30; table
 * {@code contractor_tds_challan}). Permission gates live in
 * {@code ContractorController} ({@code payroll:process} writes,
 * {@code payroll:read_all} reads); tenant + actor are session-derived
 * there and passed in here — never client-supplied.
 *
 * <p>Register identity is (tenant, FY label, FY quarter, challan serial):
 * a duplicate live serial conflicts (409), mirroring the salary challan
 * register. Deletes are soft, so a deleted serial may be recorded again.
 * The summary reconciles, per FY quarter, contractor TDS deducted on
 * generated payslips (calendar period mapped into FY quarters Apr–Mar)
 * against challan principal recorded — {@code difference} positive means
 * short deposit. Round-3/V3 adds a WorkZenHR-shaped quarterly text export
 * ({@link #build26qTextForActor} over {@code Contractor26qExport}): a
 * documented FVU-shaped layout that is explicitly <b>NOT a verified
 * FVU/NSDL 26Q file</b> (mirrors the {@code TdsReturnService} honesty note —
 * salary FVU generation is likewise not implemented); the register +
 * summary remain the reconciliation surface and the export's header totals
 * reconcile to them.</p>
 */
public interface ContractorTdsService {

    /** Records one challan; duplicate live serial in (FY, quarter) → 409. */
    ContractorTdsChallanResponse createChallanForActor(
            String tenantId, String actorEmail, ContractorTdsChallanCreateRequest request);

    /**
     * Lists live register rows: FY given → that FY (optionally one quarter);
     * FY blank/null → the whole register, newest FY/quarter first.
     */
    List<ContractorTdsChallanResponse> listChallansForActor(String tenantId, String fyLabel, Integer quarter);

    /** Patches mutable fields (amount/interest/date/bsr/method); identity fields are immutable. */
    ContractorTdsChallanResponse patchChallanForActor(
            String tenantId, String actorEmail, String challanId, ContractorTdsChallanPatchRequest request);

    /** Soft-deletes one challan (deleted_at); it leaves lists, summaries and the serial guard. */
    ContractorTdsChallanResponse deleteChallanForActor(String tenantId, String actorEmail, String challanId);

    /** Per-quarter deducted-vs-deposited reconciliation for one FY ({@code 2026-27}). */
    ContractorTdsSummaryResponse getSummaryForActor(String tenantId, String fyLabel);

    /**
     * WorkZenHR-shaped 26Q text export for one FY quarter
     * ({@code fy=2026-27}, {@code quarter=1..4}) — NOT a verified FVU file
     * (see class javadoc). Gathers every generated contractor payslip in the
     * quarter (same population the summary deducts over; zero-TDS rows
     * included) joined to the contractor master for name/PAN/section, plus
     * the quarter's live challans. Invalid FY/quarter → 400. Pure read:
     * nothing is persisted.
     */
    String build26qTextForActor(String tenantId, String fyLabel, Integer quarter);
}
