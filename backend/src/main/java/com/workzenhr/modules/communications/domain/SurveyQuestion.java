package com.workzenhr.modules.communications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** One question of a {@link Survey}, ordered by {@code position}. */
@Entity
@Table(name = "survey_questions", indexes = {
        @Index(name = "idx_survey_questions_tenant_survey", columnList = "tenant_id, survey_id, position")
})
public class SurveyQuestion {

    public static final String TYPE_NPS = "NPS";
    public static final String TYPE_RATING = "RATING";
    public static final String TYPE_TEXT = "TEXT";
    public static final String TYPE_SINGLE_CHOICE = "SINGLE_CHOICE";
    public static final String TYPE_MULTI_CHOICE = "MULTI_CHOICE";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "survey_id", nullable = false)
    private String surveyId;

    @Column(name = "prompt", nullable = false)
    private String prompt;

    /** NPS | RATING | TEXT | SINGLE_CHOICE | MULTI_CHOICE */
    @Column(name = "type", nullable = false)
    private String type;

    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "required", nullable = false)
    private boolean required;

    @Column(name = "scale_min")
    private Integer scaleMin;

    @Column(name = "scale_max")
    private Integer scaleMax;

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

    public String getPrompt() {
        return prompt;
    }

    public void setPrompt(String prompt) {
        this.prompt = prompt;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    public Integer getScaleMin() {
        return scaleMin;
    }

    public void setScaleMin(Integer scaleMin) {
        this.scaleMin = scaleMin;
    }

    public Integer getScaleMax() {
        return scaleMax;
    }

    public void setScaleMax(Integer scaleMax) {
        this.scaleMax = scaleMax;
    }
}
