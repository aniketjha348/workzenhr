package com.workzenhr.modules.settings.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Prisma {@code TenantStatutoryProfile} — employer statutory identity
 * (legal name, PAN/TAN, PF/ESIC/PT codes) used by Indian statutory exports.
 * One row per tenant ({@code tenantId} unique); written by the tenant
 * settings service (statutory upsert) and read back through the settings
 * DTO. Payroll consumes the same data, but the entity lives in settings
 * because settings is the only writer in the TS codebase.
 *
 * <p>Prisma has no {@code @@map} for this model, so the table name is the
 * snake_case form {@code tenant_statutory_profile}.
 */
@Entity
@Table(name = "tenant_statutory_profile")
public class TenantStatutoryProfile {

    /** Prisma: {@code String @id @default(cuid())} — cuid assigned by the application, so no JPA generation. */
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false, unique = true)
    private String tenantId;

    @Column(name = "legal_name")
    private String legalName;

    @Column(name = "pan")
    private String pan;

    @Column(name = "tan")
    private String tan;

    @Column(name = "address_line")
    private String addressLine;

    @Column(name = "city")
    private String city;

    @Column(name = "state")
    private String state;

    @Column(name = "pincode")
    private String pincode;

    @Column(name = "phone")
    private String phone;

    @Column(name = "email")
    private String email;

    @Column(name = "deductor_category")
    private String deductorCategory;

    @Column(name = "responsible_person_name")
    private String responsiblePersonName;

    @Column(name = "responsible_person_designation")
    private String responsiblePersonDesignation;

    @Column(name = "responsible_person_phone")
    private String responsiblePersonPhone;

    @Column(name = "pf_establishment_code")
    private String pfEstablishmentCode;

    @Column(name = "esi_employer_code")
    private String esiEmployerCode;

    @Column(name = "pt_registration_number")
    private String ptRegistrationNumber;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TenantStatutoryProfile() {
    }

    public TenantStatutoryProfile(String id, String tenantId) {
        this.id = id;
        this.tenantId = tenantId;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getLegalName() {
        return legalName;
    }

    public void setLegalName(String legalName) {
        this.legalName = legalName;
    }

    public String getPan() {
        return pan;
    }

    public void setPan(String pan) {
        this.pan = pan;
    }

    public String getTan() {
        return tan;
    }

    public void setTan(String tan) {
        this.tan = tan;
    }

    public String getAddressLine() {
        return addressLine;
    }

    public void setAddressLine(String addressLine) {
        this.addressLine = addressLine;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public String getPincode() {
        return pincode;
    }

    public void setPincode(String pincode) {
        this.pincode = pincode;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getDeductorCategory() {
        return deductorCategory;
    }

    public void setDeductorCategory(String deductorCategory) {
        this.deductorCategory = deductorCategory;
    }

    public String getResponsiblePersonName() {
        return responsiblePersonName;
    }

    public void setResponsiblePersonName(String responsiblePersonName) {
        this.responsiblePersonName = responsiblePersonName;
    }

    public String getResponsiblePersonDesignation() {
        return responsiblePersonDesignation;
    }

    public void setResponsiblePersonDesignation(String responsiblePersonDesignation) {
        this.responsiblePersonDesignation = responsiblePersonDesignation;
    }

    public String getResponsiblePersonPhone() {
        return responsiblePersonPhone;
    }

    public void setResponsiblePersonPhone(String responsiblePersonPhone) {
        this.responsiblePersonPhone = responsiblePersonPhone;
    }

    public String getPfEstablishmentCode() {
        return pfEstablishmentCode;
    }

    public void setPfEstablishmentCode(String pfEstablishmentCode) {
        this.pfEstablishmentCode = pfEstablishmentCode;
    }

    public String getEsiEmployerCode() {
        return esiEmployerCode;
    }

    public void setEsiEmployerCode(String esiEmployerCode) {
        this.esiEmployerCode = esiEmployerCode;
    }

    public String getPtRegistrationNumber() {
        return ptRegistrationNumber;
    }

    public void setPtRegistrationNumber(String ptRegistrationNumber) {
        this.ptRegistrationNumber = ptRegistrationNumber;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
