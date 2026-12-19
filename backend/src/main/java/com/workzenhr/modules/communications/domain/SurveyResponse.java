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
 * One submission per member per survey ({@code user_id} is stored only to
 * enforce that and must never be exposed in results).
 */
@Entity
@Table(name = "survey_responses",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_survey_responses_survey_user",
                        columnNames = {"survey_id", "user_id"})
        },
        indexes = {
                @Index(name = "idx_survey_responses_tenant_survey", columnList = "tenant_id, survey_id")
        })
public class SurveyResponse {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "survey_id", nullable = false)
    private String surveyId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private Instant submittedAt;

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

    public String getSurveyId() {
        return surveyId;
    }

    public void setSurveyId(String surveyId) {
        this.surveyId = surveyId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }
}
