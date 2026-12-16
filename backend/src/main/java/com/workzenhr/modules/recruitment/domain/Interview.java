package com.workzenhr.modules.recruitment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * Interview (Prisma {@code Interview}, {@code schema.prisma:1257}).
 *
 * <p>{@code interviewer} is free text (no Employee link in the source schema); {@code candidateId}
 * is a plain scalar FK resolved by the service layer for {@code candidateName}/{@code jobTitle}.</p>
 */
@Entity
@Table(
        name = "interview",
        indexes = {@Index(name = "idx_interview_tenant_scheduled", columnList = "tenant_id,scheduled_at")})
public class Interview {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "candidate_id", nullable = false)
    private String candidateId;

    @Column(name = "round", nullable = false)
    private String round; // e.g. "Technical Round 1"

    @Column(name = "scheduled_at", nullable = false)
    private Instant scheduledAt;

    @Column(name = "mode", nullable = false)
    private String mode = "VIDEO"; // VIDEO | ONSITE | PHONE

    @Column(name = "interviewer", nullable = false)
    private String interviewer;

    @Column(name = "location_or_link")
    private String locationOrLink;

    @Column(name = "feedback", length = 4000)
    private String feedback;

    @Column(name = "rating")
    private Integer rating;

    @Column(name = "outcome") // PENDING | ADVANCED | REJECTED | OFFER
    private String outcome;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Interview() {}

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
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

    public String getCandidateId() {
        return candidateId;
    }

    public void setCandidateId(String candidateId) {
        this.candidateId = candidateId;
    }

    public String getRound() {
        return round;
    }

    public void setRound(String round) {
        this.round = round;
    }

    public Instant getScheduledAt() {
        return scheduledAt;
    }

    public void setScheduledAt(Instant scheduledAt) {
        this.scheduledAt = scheduledAt;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getInterviewer() {
        return interviewer;
    }

    public void setInterviewer(String interviewer) {
        this.interviewer = interviewer;
    }

    public String getLocationOrLink() {
        return locationOrLink;
    }

    public void setLocationOrLink(String locationOrLink) {
        this.locationOrLink = locationOrLink;
    }

    public String getFeedback() {
        return feedback;
    }

    public void setFeedback(String feedback) {
        this.feedback = feedback;
    }

    public Integer getRating() {
        return rating;
    }

    public void setRating(Integer rating) {
        this.rating = rating;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Interview other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Interview.class.hashCode();
    }
}
