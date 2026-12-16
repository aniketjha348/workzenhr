package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Mirror of {@code EmployeeCreateSchema} (validators/employee.schema.ts).
 * {@code createLogin}/{@code loginPassword}/{@code loginRole} create an
 * auth-owned TenantUser login (hierarchy-guarded in the service) — auth TODO.
 * Setting {@code salaryMonthly}/{@code bankAccountNumber} additionally
 * requires the employees:read_salary permission in the service.
 */
public record EmployeeCreateRequest(
        @NotBlank @Size(max = 60) String firstName,
        @NotBlank @Size(max = 60) String lastName,
        @Email @Size(max = 120) String email,
        @Size(max = 20) String phone,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String dateOfBirth,
        String gender,
        @Size(max = 200) String address,
        @Size(max = 60) String city,
        @Size(max = 60) String state,
        @Size(max = 12) String pincode,
        @Size(max = 64) String departmentId,
        @Size(max = 64) String designationId,
        @Size(max = 64) String managerId,
        String employmentType,
        String employmentStatus,
        @Min(1) @Max(24) Integer probationMonths,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String joiningDate,
        @Size(max = 80) String workLocation,
        @DecimalMin("0") @DecimalMax("100000000") BigDecimal salaryMonthly,
        @Size(max = 300) String bonusNote,
        @Size(max = 80) String emergencyContactName,
        @Size(max = 20) String emergencyContactPhone,
        @Size(max = 80) String bankName,
        @Pattern(regexp = "^\\d{8,18}$") String bankAccountNumber,
        @Pattern(regexp = "^[A-Z]{4}0[A-Z0-9]{6}$") String ifscCode,
        @Size(max = 4) String bankAccountLast4,
        @Size(max = 4) String panLast4,
        @Pattern(regexp = "^[A-Z]{5}\\d{4}[A-Z]$") String pan,
        @Pattern(regexp = "^\\d{12}$") String uan,
        @Pattern(regexp = "^\\d{10}$") String esiNumber,
        @Size(max = 30) String pfNumber,
        Boolean epsEligible,
        Boolean pfExempt,
        Boolean createLogin,
        @Size(max = 72) String loginPassword,
        String loginRole,
        @Size(max = 64) String locationId) {
}
