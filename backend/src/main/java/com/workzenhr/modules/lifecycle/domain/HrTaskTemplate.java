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
import java.time.Instant;

/**
 * Port of Prisma {@code HrTaskTemplate} (D:\hrms\prisma\schema.prisma).
 * Checklist template; active templates generate HrTasks on exit initiation.
 * Prisma has no {@code @@map}, so the production table name is the model
 * name verbatim — here mapped to snake_case per port convention (see
 * docs/modules/lifecycle.md, Risks).
 */
@Entity
@Table(name = "hr_task_template",
       indexes = @Index(name = "idx_hr_task_template_tenant_kind_active",
                        columnList = "tenant_id, kind, active"))
public class HrTaskTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    /** ONBOARDING | EXIT */
    @Column(name = "kind", length = 32, nullable = false)
    private String kind = "ONBOARDING";

    @Column(name = "title", length = 255, nullable = false)
    private String title;

    @Column(name = "description", length = 1000)
    private String description;

    /** HR | IT | ADMIN | FINANCE | MANAGER */
    @Column(name = "category", length = 32, nullable = false)
    private String category = "HR";

    /** Due date = anchor date (joining / last working day) + offsetDays. */
    @Column(name = "offset_days", nullable = false)
    private Integer offsetDays = 0;

    @Column(name = "active", nullable = false)
    private Boolean active = true;

    /** Bumped on every substantive patch; tasks snapshot the version at generation. */
    @Column(name = "version_no", nullable = false)
    private Integer versionNo = 1;

    /** Scoping (null = applies tenant-wide). */
    @Column(name = "department_id", length = 64)
    private String departmentId;

    @Column(name = "designation_id", length = 64)
    private String designationId;

    @Column(name = "location_id", length = 64)
    private String locationId;

    /** FULL_TIME | PART_TIME | CONTRACT | INTERN (null = all types). */
    @Column(name = "employment_type", length = 32)
    private String employmentType;

    @Column(name = "mandatory", nullable = false)
    private Boolean mandatory = false;

    @Column(name = "remind_before_days")
    private Integer remindBeforeDays;

    /** Another template in the same checklist this step depends on (task ids resolved at generation). */
    @Column(name = "depends_on_template_id", length = 64)
    private String dependsOnTemplateId;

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
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public Integer getOffsetDays() { return offsetDays; }
    public void setOffsetDays(Integer offsetDays) { this.offsetDays = offsetDays; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
    public Integer getVersionNo() { return versionNo; }
    public void setVersionNo(Integer versionNo) { this.versionNo = versionNo; }
    public String getDepartmentId() { return departmentId; }
    public void setDepartmentId(String departmentId) { this.departmentId = departmentId; }
    public String getDesignationId() { return designationId; }
    public void setDesignationId(String designationId) { this.designationId = designationId; }
    public String getLocationId() { return locationId; }
    public void setLocationId(String locationId) { this.locationId = locationId; }
    public String getEmploymentType() { return employmentType; }
    public void setEmploymentType(String employmentType) { this.employmentType = employmentType; }
    public Boolean getMandatory() { return mandatory; }
    public void setMandatory(Boolean mandatory) { this.mandatory = mandatory; }
    public Integer getRemindBeforeDays() { return remindBeforeDays; }
    public void setRemindBeforeDays(Integer remindBeforeDays) { this.remindBeforeDays = remindBeforeDays; }
    public String getDependsOnTemplateId() { return dependsOnTemplateId; }
    public void setDependsOnTemplateId(String dependsOnTemplateId) { this.dependsOnTemplateId = dependsOnTemplateId; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
