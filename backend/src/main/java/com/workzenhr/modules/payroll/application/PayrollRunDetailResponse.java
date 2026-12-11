package com.workzenhr.modules.payroll.application;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Run-detail payload. Task 13 (audit §7b alias): the canonical component is
 * {@code total}, but the FE pager reads {@code totalPayslips} — serialized
 * under BOTH keys via the alias accessor below (PageResponse rows/items
 * dual-emit precedent). Canonical constructor/accessors unchanged.
 */
public record PayrollRunDetailResponse(PayrollRunResponse run, List<PayslipResponse> payslips, Integer page, Integer pageSize, Long total) {

    /** Alias reader for FE {@code totalPayslips} consumers; mirrors {@link #total}. */
    @JsonProperty("totalPayslips")
    public Long totalPayslipsAlias() {
        return total;
    }
}
