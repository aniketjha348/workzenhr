package com.workzenhr.modules.payroll.application;

import java.util.List;

public record PayrollRunDetailResponse(PayrollRunResponse run, List<PayslipResponse> payslips, Integer page, Integer pageSize, Long total) {
}
