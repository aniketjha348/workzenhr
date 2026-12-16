package com.workzenhr.modules.payroll.application;

import java.util.List;

public interface TdsChallanService {

    List<TdsChallanResponse> listTdsChallans(String tenantId, String financialYear, Integer quarter);

    /** Register rows plus summed totals for the TDS tab stat cards. */
    TdsChallansListResponse listTdsChallansWithTotals(String tenantId, String financialYear, Integer quarter);

    TdsChallanResponse createTdsChallan(String tenantId, String actorEmail, TdsChallanCreateRequest request);

    TdsChallanResponse patchTdsChallan(String tenantId, String actorEmail, String challanId, TdsChallanPatchRequest request);

    TdsChallanResponse deleteTdsChallan(String tenantId, String actorEmail, String challanId);

}
