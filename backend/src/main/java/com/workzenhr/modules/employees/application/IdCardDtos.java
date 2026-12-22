package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public final class IdCardDtos {
    private IdCardDtos() {
    }

    public record TemplateDto(
            String id,
            String name,
            String subtitle,
            String accentColor,
            int validityMonths,
            boolean showDepartment,
            boolean showDesignation,
            boolean showBloodGroup,
            boolean showPhone,
            boolean isDefault,
            String createdAt) {
    }

    public record CreateTemplateRequest(
            @NotBlank String name,
            String subtitle,
            String accentColor,
            @Min(1) @Max(120) Integer validityMonths,
            Boolean showDepartment,
            Boolean showDesignation,
            Boolean showBloodGroup,
            Boolean showPhone,
            Boolean isDefault) {
    }

    public record IssueCardRequest(
            @NotBlank String employeeId,
            String templateId) {
    }

    public record IssuanceDto(
            String id,
            String employeeId,
            String employeeCode,
            String employeeName,
            String departmentName,
            String designationTitle,
            String phone,
            String avatarUrl,
            String templateId,
            String templateName,
            String accentColor,
            String subtitle,
            String cardNumber,
            String barcodeValue,
            String status,
            String issuedAt,
            String expiresAt,
            String revokedAt) {
    }
}
