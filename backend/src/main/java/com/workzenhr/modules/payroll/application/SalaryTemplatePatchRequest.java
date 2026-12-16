package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.util.List;

public record SalaryTemplatePatchRequest(String name, String description, Boolean isDefault, LocalDate effectiveFrom, List<TemplateComponentLineRequest> components) {
}
