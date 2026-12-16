package com.workzenhr.modules.payroll.application;

public interface TdsReturnService {

    TdsReturnResponse getTdsReturn(String tenantId, String financialYear, Integer quarter, String format);

}
