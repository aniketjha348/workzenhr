package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

public record FbpPlanComponentRequest(String componentId, BigDecimal monthlyLimit, Boolean restrictOverride, Integer sortOrder) {
}
