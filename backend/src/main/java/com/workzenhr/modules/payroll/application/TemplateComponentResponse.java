package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

public record TemplateComponentResponse(String id, String templateId, String componentId, String kind, BigDecimal value, String formula, Integer sortOrder) {
}
