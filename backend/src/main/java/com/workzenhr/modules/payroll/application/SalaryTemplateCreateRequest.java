package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.util.List;

public record SalaryTemplateCreateRequest(String name, String description, Boolean isDefault, LocalDate effectiveFrom, List<TemplateComponentLineRequest> components) {
}
