package com.workzenhr.modules.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * A stateful, revocable login session row. Port of the Prisma {@code Session}
 * model.
 *
 * <p><b>Token decision (foundation auth wave):</b> opaque DB-session tokens.
 * The client presents a random 32-byte token; only its SHA-256 hex digest
 * ({@code tokenHash}) is stored here, so a database leak does not leak usable
 * credentials. Sessions are revoked server-side via {@code revokedAt} and
 * expire at the fixed {@code expiresAt} set at creation (30 days; see
 * {@code SecureSessionTokenFactory}). The raw token reaches the browser only
 * in the host-only httpOnly {@code workzenhr_session} cookie (minted
 * server-side and handed to the controller via the request-thread
 * {@code IssuedTokenHolder}); the auth session filter reads that cookie
 * first, falling back to the {@code X-Session-Token} header / bearer token
 * for non-browser clients. The raw token itself is never stored.
 *
 * <p>{@code userType} is PLATFORM | TENANT (see {@link SessionScope}).
 * {@code tenantId} is set only for tenant sessions. {@code userId} joins to
 * {@link TenantUser} or {@link PlatformUser} depending on {@code userType} —
 * a plain column, no cross-entity relation.
 */
@Entity
@Table(name = "session", indexes = {
        @Index(name = "session_user_id_idx", columnList = "user_id"),
        @Index(name = "session_expires_at_idx", columnList = "expires_at"),
        @Index(name = "session_tenant_expires_idx", columnList = "tenant_id, expires_at")
})
public class Session {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "user_type", nullable = false)
    private String userType;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "role")
    private String role;

    /** SHA-256 hex digest of the opaque session token (raw token never stored). */
    @Column(name = "token_hash", unique = true, length = 64)
    private String tokenHash;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    /**
     * Last authenticated use (#21); refreshed (throttled) by the auth session
     * filter. Idle time beyond {@code workzenhr.auth.session.idle-timeout}
     * revokes the session even before {@link #expiresAt}.
     */
    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "user_agent")
    private String userAgent;

    @Column(name = "ip")
    private String ip;

    public Session() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getUserType() {
        return userType;
    }

    public void setUserType(String userType) {
        this.userType = userType;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public void setTokenHash(String tokenHash) {
        this.tokenHash = tokenHash;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getLastUsedAt() {
        return lastUsedAt;
    }

    public void setLastUsedAt(LocalDateTime lastUsedAt) {
        this.lastUsedAt = lastUsedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(LocalDateTime revokedAt) {
        this.revokedAt = revokedAt;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
    }

    public String getIp() {
        return ip;
    }

    public void setIp(String ip) {
        this.ip = ip;
    }
}
