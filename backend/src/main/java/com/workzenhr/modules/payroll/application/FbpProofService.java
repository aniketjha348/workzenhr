package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * Employee FBP proofs (V28, slice T1): ESS proof submission for
 * reimbursement heads plus the HR review queue. Permission gates live in
 * {@code FbpProofController} (own submit/list session-scoped like the
 * tax-declaration endpoints, HR list {@code payroll:read_all}, review
 * {@code payroll:process}); every method is tenant-scoped (404 across
 * tenants, never another tenant's row).
 *
 * <p>Submit upserts the single row per (tenant, employee, component, FY):
 * PENDING resubmits update the claimed amount in place, REJECTED resubmits
 * return to PENDING with review fields cleared, and an APPROVED proof
 * refuses resubmission (409). Review moves PENDING -&gt; APPROVED
 * (approved amount defaults to claimed, must be &gt; 0 and &lt;= claimed)
 * or PENDING -&gt; REJECTED; reviewing a terminal proof is a 409.</p>
 */
public interface FbpProofService {

    /** ESS own submit (upsert); the employee is the session's linked employee, never a parameter. */
    FbpProofResponse submitOwnProof(String tenantId, String sessionEmployeeId, String actorEmail,
                                    FbpProofSubmitRequest request);

    /** ESS own view; the employee is the session's linked employee, never a parameter. */
    List<FbpProofResponse> listOwnProofs(String tenantId, String sessionEmployeeId, String financialYear);

    /** HR queue: employee/FY/status narrow it; all three null lists the tenant queue. */
    List<FbpProofResponse> listProofs(String tenantId, String employeeId, String financialYear, String status);

    /** HR approve (PENDING only); null approved amount approves the full claim. */
    FbpProofResponse approveProof(String tenantId, String actorEmail, String proofId,
                                  FbpProofReviewRequest request);

    /** HR reject (PENDING only); the approved amount is cleared. */
    FbpProofResponse rejectProof(String tenantId, String actorEmail, String proofId,
                                 FbpProofReviewRequest request);
}
