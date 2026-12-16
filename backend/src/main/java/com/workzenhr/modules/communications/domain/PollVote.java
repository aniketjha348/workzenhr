package com.workzenhr.modules.communications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * Prisma {@code PollVote} - one vote per user per poll. Re-voting changes
 * {@code optionId} (upsert on poll_id + user_id in TS). Voter identity is
 * never exposed in DTOs, especially for anonymous polls.
 */
@Entity
@Table(name = "poll_votes",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_poll_votes_poll_user", columnNames = {"poll_id", "user_id"})
        },
        indexes = {
                @Index(name = "idx_poll_votes_tenant_poll", columnList = "tenant_id, poll_id")
        })
public class PollVote {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "poll_id", nullable = false)
    private String pollId;

    @Column(name = "option_id", nullable = false)
    private String optionId;

    /** TenantUser id. */
    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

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

    public String getPollId() {
        return pollId;
    }

    public void setPollId(String pollId) {
        this.pollId = pollId;
    }

    public String getOptionId() {
        return optionId;
    }

    public void setOptionId(String optionId) {
        this.optionId = optionId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
