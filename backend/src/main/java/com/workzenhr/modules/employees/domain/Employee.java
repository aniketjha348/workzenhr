package com.workzenhr.modules.employees.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Prisma {@code Employee} (schema.prisma) — employees-owned.
 *
 * <p>All cross-entity references are plain String id columns (no JPA
 * associations): {@code departmentId}/{@code designationId}/{@code managerId}/
 * {@code locationId} resolve inside this module, {@code shiftId} resolves to
 * the attendance-owned Shift, and the linked login (Prisma
 * {@code TenantUser.employeeId}) is auth-owned — see docs/modules/employees.md.
 * Date-only Prisma String fields ({@code dateOfBirth}, {@code joiningDate},
 * {@code exitDate}) stay String (YYYY-MM-DD) to preserve the source wire format.
 *
 * <p>SENSITIVE columns: {@code salaryMonthly}, {@code bankAccountNumber},
 * {@code pan} (and the statutory ids) must only leave the service layer under
 * the {@code employees:read_salary} gate, mirroring {@code toEmployeeDTO}.
 */
@Entity
@Table(name = "employee", uniqueConstraints = @UniqueConstraint(name = "uk_employee_tenant_code", columnNames = {"tenant_id", "employee_code"}))
public class Employee {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 255, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 255, nullable = false)
    private String tenantId;

    @Column(name = "employee_code", length = 64, nullable = false)
    private String employeeCode;

    @Column(name = "first_name", nullable = false)
    private String firstName;

    @Column(name = "last_name", nullable = false)
    private String lastName;

    @Column(name = "email")
    private String email;

    @Column(name = "phone")
    private String phone;

    @Column(name = "date_of_birth", length = 32)
    private String dateOfBirth;

    @Column(name = "gender", length = 32)
    private String gender;

    @Column(name = "address", length = 512)
    private String address;

    @Column(name = "city", length = 128)
    private String city;

    @Column(name = "state", length = 128)
    private String state;

    @Column(name = "country", length = 128, nullable = false)
    private String country = "India";

    @Column(name = "pincode", length = 32)
    private String pincode;

    /** FK-by-id to Department (this module). */
    @Column(name = "department_id", length = 255)
    private String departmentId;

    /** FK-by-id to Designation (this module). */
    @Column(name = "designation_id", length = 64)
    private String designationId;

    /** FK-by-id to Employee (manager, this module). */
    @Column(name = "manager_id", length = 64)
    private String managerId;

    /** FK-by-id to OfficeLocation (this module). */
    @Column(name = "location_id", length = 64)
    private String locationId;

    /** PROBATION | ACTIVE | NOTICE_PERIOD | EXITED (Prisma String, not an enum). */
    @Column(name = "employment_status", length = 32, nullable = false)
    private String employmentStatus = "ACTIVE";

    /** FULL_TIME | PART_TIME | CONTRACT | INTERN (Prisma String). */
    @Column(name = "employment_type", length = 32, nullable = false)
    private String employmentType = "FULL_TIME";

    @Column(name = "joining_date", length = 32, nullable = false)
    private String joiningDate;

    @Column(name = "exit_date", length = 32)
    private String exitDate;

    @Column(name = "probation_months")
    private Integer probationMonths;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "work_location", length = 255)
    private String workLocation;

    @Column(name = "salary_monthly", precision = 14, scale = 2)
    private BigDecimal salaryMonthly;

    @Column(name = "bonus_note", length = 512)
    private String bonusNote;

    @Column(name = "emergency_contact_name", length = 255)
    private String emergencyContactName;

    @Column(name = "emergency_contact_phone", length = 64)
    private String emergencyContactPhone;

    @Column(name = "bank_name", length = 255)
    private String bankName;

    /** SENSITIVE full bank account number — read_salary-gated, like salaryMonthly/pan. */
    @Column(name = "bank_account_number", length = 64)
    private String bankAccountNumber;

    @Column(name = "ifsc_code", length = 32)
    private String ifscCode;

    @Column(name = "bank_account_last4", length = 16)
    private String bankAccountLast4;

    @Column(name = "pan_last4", length = 16)
    private String panLast4;

    /** SENSITIVE full PAN — read_salary-gated in DTOs (masked in UI). */
    @Column(name = "pan", length = 32)
    private String pan;

    @Column(name = "uan", length = 32)
    private String uan;

    @Column(name = "esi_number", length = 32)
    private String esiNumber;

    @Column(name = "pf_number", length = 64)
    private String pfNumber;

    @Column(name = "eps_eligible", nullable = false)
    private Boolean epsEligible = Boolean.TRUE;

    @Column(name = "pf_exempt", nullable = false)
    private Boolean pfExempt = Boolean.FALSE;

    /**
     * Snapshot of the auth-owned TenantUser.status taken by soft-delete, so
     * restore can reinstate exactly that status. Null when not deleted via
     * the employee endpoint.
     */
    @Column(name = "login_status_before_delete", length = 32)
    private String loginStatusBeforeDelete;

    /** Cross-module FK-by-id to attendance-owned Shift. */
    @Column(name = "shift_id", length = 255)
    private String shiftId;

    /**
     * FK-by-id to the prior Employee record of the same person (this module,
     * V15 rehire episode link). Set only on a record created by the rehire
     * path; the prior EXITED record is never restored or mutated by rehire.
     */
    @Column(name = "previous_employment_id", length = 255)
    private String previousEmploymentId;

    @Column(name = "avatar_key", length = 512)
    private String avatarKey;

    @Column(name = "avatar_content_type", length = 64)
    private String avatarContentType;

    @Column(name = "avatar_updated_at")
    private Instant avatarUpdatedAt;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public Employee() {
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getEmployeeCode() { return employeeCode; }
    public void setEmployeeCode(String employeeCode) { this.employeeCode = employeeCode; }
    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }
    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(String dateOfBirth) { this.dateOfBirth = dateOfBirth; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
    public String getPincode() { return pincode; }
    public void setPincode(String pincode) { this.pincode = pincode; }
    public String getDepartmentId() { return departmentId; }
    public void setDepartmentId(String departmentId) { this.departmentId = departmentId; }
    public String getDesignationId() { return designationId; }
    public void setDesignationId(String designationId) { this.designationId = designationId; }
    public String getManagerId() { return managerId; }
    public void setManagerId(String managerId) { this.managerId = managerId; }
    public String getLocationId() { return locationId; }
    public void setLocationId(String locationId) { this.locationId = locationId; }
    public String getEmploymentStatus() { return employmentStatus; }
    public void setEmploymentStatus(String employmentStatus) { this.employmentStatus = employmentStatus; }
    public String getEmploymentType() { return employmentType; }
    public void setEmploymentType(String employmentType) { this.employmentType = employmentType; }
    public String getJoiningDate() { return joiningDate; }
    public void setJoiningDate(String joiningDate) { this.joiningDate = joiningDate; }
    public String getExitDate() { return exitDate; }
    public void setExitDate(String exitDate) { this.exitDate = exitDate; }
    public Integer getProbationMonths() { return probationMonths; }
    public void setProbationMonths(Integer probationMonths) { this.probationMonths = probationMonths; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(Instant confirmedAt) { this.confirmedAt = confirmedAt; }
    public String getWorkLocation() { return workLocation; }
    public void setWorkLocation(String workLocation) { this.workLocation = workLocation; }
    public BigDecimal getSalaryMonthly() { return salaryMonthly; }
    public void setSalaryMonthly(BigDecimal salaryMonthly) { this.salaryMonthly = salaryMonthly; }
    public String getBonusNote() { return bonusNote; }
    public void setBonusNote(String bonusNote) { this.bonusNote = bonusNote; }
    public String getEmergencyContactName() { return emergencyContactName; }
    public void setEmergencyContactName(String emergencyContactName) { this.emergencyContactName = emergencyContactName; }
    public String getEmergencyContactPhone() { return emergencyContactPhone; }
    public void setEmergencyContactPhone(String emergencyContactPhone) { this.emergencyContactPhone = emergencyContactPhone; }
    public String getBankName() { return bankName; }
    public void setBankName(String bankName) { this.bankName = bankName; }
    public String getBankAccountNumber() { return bankAccountNumber; }
    public void setBankAccountNumber(String bankAccountNumber) { this.bankAccountNumber = bankAccountNumber; }
    public String getIfscCode() { return ifscCode; }
    public void setIfscCode(String ifscCode) { this.ifscCode = ifscCode; }
    public String getBankAccountLast4() { return bankAccountLast4; }
    public void setBankAccountLast4(String bankAccountLast4) { this.bankAccountLast4 = bankAccountLast4; }
    public String getPanLast4() { return panLast4; }
    public void setPanLast4(String panLast4) { this.panLast4 = panLast4; }
    public String getPan() { return pan; }
    public void setPan(String pan) { this.pan = pan; }
    public String getUan() { return uan; }
    public void setUan(String uan) { this.uan = uan; }
    public String getEsiNumber() { return esiNumber; }
    public void setEsiNumber(String esiNumber) { this.esiNumber = esiNumber; }
    public String getPfNumber() { return pfNumber; }
    public void setPfNumber(String pfNumber) { this.pfNumber = pfNumber; }
    public Boolean getEpsEligible() { return epsEligible; }
    public void setEpsEligible(Boolean epsEligible) { this.epsEligible = epsEligible; }
    public Boolean getPfExempt() { return pfExempt; }
    public void setPfExempt(Boolean pfExempt) { this.pfExempt = pfExempt; }
    public String getLoginStatusBeforeDelete() { return loginStatusBeforeDelete; }
    public void setLoginStatusBeforeDelete(String loginStatusBeforeDelete) { this.loginStatusBeforeDelete = loginStatusBeforeDelete; }
    public String getShiftId() { return shiftId; }
    public void setShiftId(String shiftId) { this.shiftId = shiftId; }
    public String getPreviousEmploymentId() { return previousEmploymentId; }
    public void setPreviousEmploymentId(String previousEmploymentId) { this.previousEmploymentId = previousEmploymentId; }
    public String getAvatarKey() { return avatarKey; }
    public void setAvatarKey(String avatarKey) { this.avatarKey = avatarKey; }
    public String getAvatarContentType() { return avatarContentType; }
    public void setAvatarContentType(String avatarContentType) { this.avatarContentType = avatarContentType; }
    public Instant getAvatarUpdatedAt() { return avatarUpdatedAt; }
    public void setAvatarUpdatedAt(Instant avatarUpdatedAt) { this.avatarUpdatedAt = avatarUpdatedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
