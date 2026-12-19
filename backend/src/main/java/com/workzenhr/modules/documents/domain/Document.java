package com.workzenhr.modules.documents.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Prisma model {@code DocumentFile} ({@code prisma/schema.prisma}; no
 * {@code @@map}, so the JPA table name uses the snake_case form
 * {@code document_file} — see docs/modules/documents.md Risks).
 * <p>
 * {@code category}: OFFER_LETTER | CONTRACT | CERTIFICATE | POLICY |
 * ID_PROOF | OTHER. {@code visibility}: ALL | HR | PAYROLL | MANAGERS.
 * {@code expiresAt} is a {@code YYYY-MM-DD} string in Prisma (not a
 * DateTime), kept as String here. {@code employeeId}/{@code uploadedBy}
 * are scalar references owned by the employees/auth modules (no JPA
 * relation across modules).
 */
@Entity
@Table(
        name = "document_file",
        indexes = {
            @Index(name = "idx_document_file_tenant_category", columnList = "tenant_id, category"),
            @Index(name = "idx_document_file_tenant_employee", columnList = "tenant_id, employee_id")
        })
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, length = 255)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "employee_id", length = 255)
    private String employeeId;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "category", nullable = false, length = 64)
    private String category = "OTHER";

    @Column(name = "storage_path", nullable = false, length = 1024)
    private String storagePath;

    @Column(name = "size_bytes", nullable = false)
    private Integer sizeBytes = 0;

    @Column(name = "mime_type", nullable = false, length = 255)
    private String mimeType = "application/octet-stream";

    @Column(name = "visibility", nullable = false, length = 64)
    private String visibility = "ALL";

    /** YYYY-MM-DD date string, as in Prisma ({@code String?}). */
    @Column(name = "expires_at", length = 32)
    private String expiresAt;

    @Column(name = "uploaded_by", nullable = false, length = 320)
    private String uploadedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Latest {@link DocumentVersion#getVersionNumber()} (V66, issue #116). */
    @Column(name = "current_version", nullable = false)
    private Integer currentVersion = 1;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public Document() {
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

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getStoragePath() {
        return storagePath;
    }

    public void setStoragePath(String storagePath) {
        this.storagePath = storagePath;
    }

    public Integer getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(Integer sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public String getMimeType() {
        return mimeType;
    }

    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    public String getVisibility() {
        return visibility;
    }

    public void setVisibility(String visibility) {
        this.visibility = visibility;
    }

    public String getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(String expiresAt) {
        this.expiresAt = expiresAt;
    }

    public String getUploadedBy() {
        return uploadedBy;
    }

    public void setUploadedBy(String uploadedBy) {
        this.uploadedBy = uploadedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Integer getCurrentVersion() {
        return currentVersion;
    }

    public void setCurrentVersion(Integer currentVersion) {
        this.currentVersion = currentVersion;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
