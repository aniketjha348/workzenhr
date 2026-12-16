package com.workzenhr.modules.lifecycle.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Candidate preboarding capture (lifecycle-owned): the data a new joiner
 * submits before becoming an employee, collected while they have no login.
 * Payload columns mirror the employees-owned {@code Employee} fields 1:1
 * (personal / address / emergency / org placement / bank / tax ids) so the
 * employees-side {@code PreboardingHirePort} adapter maps them without
 * renames. SENSITIVE columns ({@code bankAccountNumber}, {@code pan},
 * {@code uan}...) are stored here (gated by {@code lifecycle:manage} at the
 * controller) and are NEVER returned in full by the service DTOs — only
 * last-4 display values are (preboarding DTO masking, Employee precedent).
 *
 * <p>Invite security mirrors the auth email-verification precedent: the raw
 * token is returned to the HR caller exactly once (out-of-band delivery);
 * only its SHA-256 hex hash is persisted. Statuses: INVITED | SUBMITTED |
 * VERIFIED | CONVERTED | EXPIRED (EXPIRED can also be the lazy effective
 * status of an INVITED/SUBMITTED row past {@code inviteExpiresAt}).</p>
 */
@Entity
@Table(name = "preboarding_record",
       indexes = @Index(name = "idx_preboarding_record_tenant_status", columnList = "tenant_id, status"))
public class PreboardingRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    @Column(name = "candidate_ref", length = 255)
    private String candidateRef;

    @Column(name = "first_name", length = 255, nullable = false)
    private String firstName;

    @Column(name = "last_name", length = 255)
    private String lastName;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "phone", length = 64)
    private String phone;

    /** YYYY-MM-DD */
    @Column(name = "date_of_birth", length = 16)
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

    @Column(name = "emergency_contact_name", length = 255)
    private String emergencyContactName;

    @Column(name = "emergency_contact_phone", length = 64)
    private String emergencyContactPhone;

    @Column(name = "department_id", length = 255)
    private String departmentId;

    @Column(name = "designation_id", length = 64)
    private String designationId;

    @Column(name = "manager_id", length = 64)
    private String managerId;

    @Column(name = "location_id", length = 64)
    private String locationId;

    @Column(name = "employment_type", length = 32, nullable = false)
    private String employmentType = "FULL_TIME";

    /** YYYY-MM-DD */
    @Column(name = "joining_date", length = 16)
    private String joiningDate;

    @Column(name = "salary_monthly", precision = 14, scale = 2)
    private BigDecimal salaryMonthly;

    @Column(name = "bank_name", length = 255)
    private String bankName;

    /** SENSITIVE full bank account number — never returned in full by DTOs. */
    @Column(name = "bank_account_number", length = 64)
    private String bankAccountNumber;

    @Column(name = "ifsc_code", length = 32)
    private String ifscCode;

    @Column(name = "bank_account_last4", length = 16)
    private String bankAccountLast4;

    /** SENSITIVE full PAN — never returned in full by DTOs. */
    @Column(name = "pan", length = 32)
    private String pan;

    @Column(name = "pan_last4", length = 16)
    private String panLast4;

    @Column(name = "uan", length = 32)
    private String uan;

    @Column(name = "esi_number", length = 32)
    private String esiNumber;

    @Column(name = "pf_number", length = 64)
    private String pfNumber;

    /** NOT_STARTED | CONSENTED | IN_PROGRESS | CLEAR | FLAG */
    @Column(name = "bgv_status", length = 32, nullable = false)
    private String bgvStatus = "NOT_STARTED";

    /** SHA-256 hex digest of the invite token; raw token never stored. */
    @Column(name = "invite_token_hash", length = 64)
    private String inviteTokenHash;

    @Column(name = "invite_expires_at")
    private Instant inviteExpiresAt;

    /** INVITED | SUBMITTED | VERIFIED | CONVERTED | EXPIRED */
    @Column(name = "status", length = 32, nullable = false)
    private String status = "INVITED";

    @Column(name = "hr_partner", length = 255)
    private String hrPartner;

    @Column(name = "linked_employee_id", length = 64)
    private String linkedEmployeeId;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by", length = 255)
    private String verifiedBy;

    @Column(name = "converted_at")
    private Instant convertedAt;

    @Column(name = "notes", length = 1000)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getCandidateRef() { return candidateRef; }
    public void setCandidateRef(String candidateRef) { this.candidateRef = candidateRef; }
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
    public String getEmergencyContactName() { return emergencyContactName; }
    public void setEmergencyContactName(String emergencyContactName) { this.emergencyContactName = emergencyContactName; }
    public String getEmergencyContactPhone() { return emergencyContactPhone; }
    public void setEmergencyContactPhone(String emergencyContactPhone) { this.emergencyContactPhone = emergencyContactPhone; }
    public String getDepartmentId() { return departmentId; }
    public void setDepartmentId(String departmentId) { this.departmentId = departmentId; }
    public String getDesignationId() { return designationId; }
    public void setDesignationId(String designationId) { this.designationId = designationId; }
    public String getManagerId() { return managerId; }
    public void setManagerId(String managerId) { this.managerId = managerId; }
    public String getLocationId() { return locationId; }
    public void setLocationId(String locationId) { this.locationId = locationId; }
    public String getEmploymentType() { return employmentType; }
    public void setEmploymentType(String employmentType) { this.employmentType = employmentType; }
    public String getJoiningDate() { return joiningDate; }
    public void setJoiningDate(String joiningDate) { this.joiningDate = joiningDate; }
    public BigDecimal getSalaryMonthly() { return salaryMonthly; }
    public void setSalaryMonthly(BigDecimal salaryMonthly) { this.salaryMonthly = salaryMonthly; }
    public String getBankName() { return bankName; }
    public void setBankName(String bankName) { this.bankName = bankName; }
    public String getBankAccountNumber() { return bankAccountNumber; }
    public void setBankAccountNumber(String bankAccountNumber) { this.bankAccountNumber = bankAccountNumber; }
    public String getIfscCode() { return ifscCode; }
    public void setIfscCode(String ifscCode) { this.ifscCode = ifscCode; }
    public String getBankAccountLast4() { return bankAccountLast4; }
    public void setBankAccountLast4(String bankAccountLast4) { this.bankAccountLast4 = bankAccountLast4; }
    public String getPan() { return pan; }
    public void setPan(String pan) { this.pan = pan; }
    public String getPanLast4() { return panLast4; }
    public void setPanLast4(String panLast4) { this.panLast4 = panLast4; }
    public String getUan() { return uan; }
    public void setUan(String uan) { this.uan = uan; }
    public String getEsiNumber() { return esiNumber; }
    public void setEsiNumber(String esiNumber) { this.esiNumber = esiNumber; }
    public String getPfNumber() { return pfNumber; }
    public void setPfNumber(String pfNumber) { this.pfNumber = pfNumber; }
    public String getBgvStatus() { return bgvStatus; }
    public void setBgvStatus(String bgvStatus) { this.bgvStatus = bgvStatus; }
    public String getInviteTokenHash() { return inviteTokenHash; }
    public void setInviteTokenHash(String inviteTokenHash) { this.inviteTokenHash = inviteTokenHash; }
    public Instant getInviteExpiresAt() { return inviteExpiresAt; }
    public void setInviteExpiresAt(Instant inviteExpiresAt) { this.inviteExpiresAt = inviteExpiresAt; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getHrPartner() { return hrPartner; }
    public void setHrPartner(String hrPartner) { this.hrPartner = hrPartner; }
    public String getLinkedEmployeeId() { return linkedEmployeeId; }
    public void setLinkedEmployeeId(String linkedEmployeeId) { this.linkedEmployeeId = linkedEmployeeId; }
    public Instant getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(Instant submittedAt) { this.submittedAt = submittedAt; }
    public Instant getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(Instant verifiedAt) { this.verifiedAt = verifiedAt; }
    public String getVerifiedBy() { return verifiedBy; }
    public void setVerifiedBy(String verifiedBy) { this.verifiedBy = verifiedBy; }
    public Instant getConvertedAt() { return convertedAt; }
    public void setConvertedAt(Instant convertedAt) { this.convertedAt = convertedAt; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
