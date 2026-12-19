package com.workzenhr.modules.communications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * Answer to one question in a {@link SurveyResponse}. The payload is typed by
 * the question: {@code numberValue} for NPS/RATING, {@code textValue} for TEXT,
 * and {@code optionIds} (comma-separated) for choice questions.
 */
@Entity
@Table(name = "survey_answers", indexes = {
        @Index(name = "idx_survey_answers_tenant_response", columnList = "tenant_id, response_id"),
        @Index(name = "idx_survey_answers_tenant_question", columnList = "tenant_id, question_id")
})
public class SurveyAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "response_id", nullable = false)
    private String responseId;

    @Column(name = "question_id", nullable = false)
    private String questionId;

    @Column(name = "number_value")
    private Integer numberValue;

    @Column(name = "text_value", columnDefinition = "TEXT")
    private String textValue;

    /** Comma-separated chosen SurveyOption ids (choice questions). */
    @Column(name = "option_ids", columnDefinition = "TEXT")
    private String optionIds;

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

    public String getResponseId() {
        return responseId;
    }

    public void setResponseId(String responseId) {
        this.responseId = responseId;
    }

    public String getQuestionId() {
        return questionId;
    }

    public void setQuestionId(String questionId) {
        this.questionId = questionId;
    }

    public Integer getNumberValue() {
        return numberValue;
    }

    public void setNumberValue(Integer numberValue) {
        this.numberValue = numberValue;
    }

    public String getTextValue() {
        return textValue;
    }

    public void setTextValue(String textValue) {
        this.textValue = textValue;
    }

    public String getOptionIds() {
        return optionIds;
    }

    public void setOptionIds(String optionIds) {
        this.optionIds = optionIds;
    }
}
