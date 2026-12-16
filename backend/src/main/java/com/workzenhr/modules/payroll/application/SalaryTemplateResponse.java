package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record SalaryTemplateResponse(String id, String name, String description, Boolean isDefault, LocalDate effectiveFrom, List<TemplateComponentResponse> components, LocalDateTime createdAt, LocalDateTime updatedAt) {
}
