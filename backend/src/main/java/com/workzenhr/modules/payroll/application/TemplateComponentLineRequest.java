package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

public record TemplateComponentLineRequest(String componentId, String kind, BigDecimal value, String formula, Integer sortOrder) {

    /** Back-compat constructor (Wave AC): numeric line, no formula expression. */
    public TemplateComponentLineRequest(String componentId, String kind, BigDecimal value, Integer sortOrder) {
        this(componentId, kind, value, null, sortOrder);
    }
}
