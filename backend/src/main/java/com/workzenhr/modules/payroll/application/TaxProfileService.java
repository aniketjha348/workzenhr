package com.workzenhr.modules.payroll.application;

import java.util.List;

/**
 * On the read/delete methods below the {@code employeeId} parameter is the
 * controller-authorized effective scope (audit H-3): non-null restricts to
 * that employee; {@code null} is the authorized workspace (tax-profile /
 * proof lists) or privileged-cleanup (proof delete, payroll:process)
 * scope computed by TaxProfileController from permissions. The service
 * stays param-only and performs no permission checks itself.
 */
public interface TaxProfileService {

    List<TaxProfileResponse> getTaxProfiles(String tenantId, String employeeId, String financialYear, String scope);

    /**
     * Enriched Annexure-II list for the tax-profiles tab: one row per employee
     * (or only the actor when {@code employeeId} is set / scope=mine), joined
     * with FY payslip aggregates, proof counts and data-quality flags.
     */
    TaxProfileListResponse getTaxProfileList(String tenantId, String employeeId, String financialYear, String scope);

    TaxProfileResponse upsertTaxProfileForActor(String tenantId, String employeeId, String actorEmail, TaxProfileUpsertRequest request);

    TaxProfileResponse submitDeclaration(String tenantId, String employeeId, String actorEmail, DeclarationSubmitRequest request);

    TaxProfileResponse reviewDeclaration(String tenantId, String actorEmail, DeclarationReviewRequest request);

    List<InvestmentProofResponse> listInvestmentProofsForActor(String tenantId, String employeeId, String financialYear);

    /** FY-scoped proof list envelope ({@code {rows}}) the ESS/payroll UIs render. */
    List<InvestmentProofResponse> listInvestmentProofsForActorScoped(String tenantId, String employeeId, String financialYear);

    InvestmentProofResponse createInvestmentProofForActor(String tenantId, String employeeId, String actorEmail, InvestmentProofCreateRequest request);

    InvestmentProofResponse reviewInvestmentProofForActor(String tenantId, String actorEmail, InvestmentProofReviewRequest request);

    InvestmentProofResponse deleteInvestmentProofForActor(String tenantId, String employeeId, String proofId);

}
