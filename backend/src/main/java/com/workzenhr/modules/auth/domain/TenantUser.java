package com.workzenhr.modules.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;

/**
 * A tenant-workspace login account (a "member"). Port of the Prisma
 * {@code TenantUser} model.
 *
 * <p>{@code role} is a plain code kept verbatim from TS: OWNER | HR_ADMIN |
 * HR_MANAGER | DEPT_MANAGER | TEAM_LEAD | PAYROLL_ADMIN | RECRUITER |
 * EMPLOYEE | CUSTOM (CUSTOM resolves permissions via {@code customRoleId}).
 * {@code status}: INVITED | ACTIVE | DISABLED; only ACTIVE may authenticate.
 *
 * <p>{@code employeeId} is a plain column referencing the employees module's
 * Employee row — no JPA relation across modules. {@code passwordHash} keeps
 * the TS scrypt format. <b>Decision (foundation auth wave):</b> BCrypt
 * strength 12. Legacy scrypt values do not verify against BCrypt; affected
 * accounts need a password reset before sign-in.
 */
@Entity
@Table(name = "tenant_user",
        uniqueConstraints = @UniqueConstraint(name = "tenant_user_tenant_email_key",
                columnNames = {"tenant_id", "email"}))
public class TenantUser {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "role")
    private String role;

    @Column(name = "custom_role_id")
    private String customRoleId;

    @Column(name = "status")
    private String status;

    @Column(name = "must_change_password")
    private Boolean mustChangePassword;

    @Column(name = "email_verified")
    private Boolean emailVerified;

    /**
     * True once a verification mail was accepted by the mail transport;
     * monotonic (never cleared). Defaults false so a failed first delivery
     * does not lock a new owner out of the workspace they just created.
     */
    @Column(name = "email_verification_delivered")
    private Boolean emailVerificationDelivered = Boolean.FALSE;

    /** Consecutive failed logins (reset on success); Wave AE account lockout. */
    @Column(name = "failed_login_count")
    private Integer failedLoginCount;

    /** Lock expiry while {@link #failedLoginCount} is at/above the threshold; null = not locked. */
    @Column(name = "locked_until")
    private java.time.Instant lockedUntil;

    /** SHA-256 hash of the outstanding email-verification token; raw token is never stored. */
    @Column(name = "email_verification_token_hash")
    private String emailVerificationTokenHash;

    @Column(name = "email_verification_expires_at")
    private java.time.Instant emailVerificationExpiresAt;

    /** SHA-256 hash of the outstanding password-reset token; raw token is never stored. */
    @Column(name = "password_reset_token_hash")
    private String passwordResetTokenHash;

    @Column(name = "password_reset_expires_at")
    private java.time.Instant passwordResetExpiresAt;

    /** Base32 TOTP secret (Wave AE MFA); null = MFA not enrolled. */
    @Column(name = "totp_secret")
    private String totpSecret;

    @Column(name = "totp_enabled")
    private Boolean totpEnabled;

    /**
     * Last accepted TOTP time step (RFC 6238 counter); a code at or below this
     * step is a replay and is rejected. Null = no code accepted yet.
     */
    @Column(name = "totp_last_step")
    private Long totpLastStep;

    /** Hashed email sign-in OTP (SHA-256); null = no pending challenge. */
    @Column(name = "login_otp_hash")
    private String loginOtpHash;

    @Column(name = "login_otp_expires_at")
    private java.time.Instant loginOtpExpiresAt;

    /** Wrong-code attempts for the current challenge (cap enforced in the service). */
    @Column(name = "login_otp_attempts", nullable = false)
    private Integer loginOtpAttempts = 0;

    /** When the current challenge was mailed (resend cooldown). */
    @Column(name = "login_otp_sent_at")
    private java.time.Instant loginOtpSentAt;

    @Column(name = "employee_id", unique = true)
    private String employeeId;

    /**
     * Account preferences as opaque JSON text (issue #49), e.g.
     * {@code {"theme":"dark"}}. Keys/values are allow-listed by
     * {@code UserPreferencesService}; null = never saved.
     */
    @Column(name = "preferences")
    private String preferences;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public TenantUser() {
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

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getCustomRoleId() {
        return customRoleId;
    }

    public void setCustomRoleId(String customRoleId) {
        this.customRoleId = customRoleId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Boolean getMustChangePassword() {
        return mustChangePassword;
    }

    public void setMustChangePassword(Boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    public Boolean getEmailVerified() {
        return emailVerified;
    }

    public void setEmailVerified(Boolean emailVerified) {
        this.emailVerified = emailVerified;
    }

    public Boolean getEmailVerificationDelivered() { return emailVerificationDelivered; }
    public void setEmailVerificationDelivered(Boolean emailVerificationDelivered) {
        this.emailVerificationDelivered = emailVerificationDelivered;
    }

    public Integer getFailedLoginCount() { return failedLoginCount; }
    public void setFailedLoginCount(Integer failedLoginCount) { this.failedLoginCount = failedLoginCount; }
    public java.time.Instant getLockedUntil() { return lockedUntil; }
    public void setLockedUntil(java.time.Instant lockedUntil) { this.lockedUntil = lockedUntil; }
    public String getEmailVerificationTokenHash() { return emailVerificationTokenHash; }
    public void setEmailVerificationTokenHash(String v) { this.emailVerificationTokenHash = v; }
    public java.time.Instant getEmailVerificationExpiresAt() { return emailVerificationExpiresAt; }
    public void setEmailVerificationExpiresAt(java.time.Instant v) { this.emailVerificationExpiresAt = v; }
    public String getPasswordResetTokenHash() { return passwordResetTokenHash; }
    public void setPasswordResetTokenHash(String v) { this.passwordResetTokenHash = v; }
    public java.time.Instant getPasswordResetExpiresAt() { return passwordResetExpiresAt; }
    public void setPasswordResetExpiresAt(java.time.Instant v) { this.passwordResetExpiresAt = v; }
    public String getPreferences() { return preferences; }
    public void setPreferences(String preferences) { this.preferences = preferences; }
    public String getTotpSecret() { return totpSecret; }
    public void setTotpSecret(String totpSecret) { this.totpSecret = totpSecret; }
    public Boolean getTotpEnabled() { return totpEnabled; }
    public void setTotpEnabled(Boolean totpEnabled) { this.totpEnabled = totpEnabled; }
    public Long getTotpLastStep() { return totpLastStep; }
    public void setTotpLastStep(Long totpLastStep) { this.totpLastStep = totpLastStep; }
    public String getLoginOtpHash() { return loginOtpHash; }
    public void setLoginOtpHash(String loginOtpHash) { this.loginOtpHash = loginOtpHash; }
    public java.time.Instant getLoginOtpExpiresAt() { return loginOtpExpiresAt; }
    public void setLoginOtpExpiresAt(java.time.Instant loginOtpExpiresAt) { this.loginOtpExpiresAt = loginOtpExpiresAt; }
    public Integer getLoginOtpAttempts() { return loginOtpAttempts; }
    public void setLoginOtpAttempts(Integer loginOtpAttempts) { this.loginOtpAttempts = loginOtpAttempts; }
    public java.time.Instant getLoginOtpSentAt() { return loginOtpSentAt; }
    public void setLoginOtpSentAt(java.time.Instant loginOtpSentAt) { this.loginOtpSentAt = loginOtpSentAt; }

    public String getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public LocalDateTime getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(LocalDateTime lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }
}
