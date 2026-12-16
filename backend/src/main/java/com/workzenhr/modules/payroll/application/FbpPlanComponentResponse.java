package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

/**
 * One plan head. {@code componentKey}/{@code category}/{@code isTaxable} are
 * enriched from the live salary component at read time (null when that
 * component has since been deleted); {@code monthlyLimit} null means the
 * head is uncapped.
 */
public record FbpPlanComponentResponse(String id, String planId, String componentId, String componentKey,
                                       String category, Boolean isTaxable, BigDecimal monthlyLimit,
                                       Boolean restrictOverride, Integer sortOrder) {
}
