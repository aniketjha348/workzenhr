package com.workzenhr.modules.performance.application;

import com.workzenhr.modules.performance.domain.AppraisalTemplate;
import com.workzenhr.modules.performance.infrastructure.AppraisalTemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Implementation of {@link AppraisalTemplateService} (issue #113).
 *
 * <p>Rules:
 * <ul>
 *   <li>Reads need any of {@code performance:write}, {@code :read_all} or
 *       {@code :manage_cycles}; writes need {@code performance:manage_cycles}.</li>
 *   <li>Create requires a name (2–120), at least one question and at least
 *       one RATING question (TEXT-only templates cannot produce a score).
 *       Question keys are unique; {@code type} defaults to RATING,
 *       {@code weight} to 0 and {@code maxScore} to the template scale.</li>
 *   <li>Patch is partial: null fields stay unchanged. Archiving
 *       ({@code status=ARCHIVED}) keeps existing cycles readable but blocks
 *       launching new ones (checked by the cycle service).</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class AppraisalTemplateServiceImpl implements AppraisalTemplateService {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_INSTANT;
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_ARCHIVED = "ARCHIVED";
    private static final Set<String> STATUSES = Set.of(STATUS_ACTIVE, STATUS_ARCHIVED);
    private static final String TYPE_RATING = "RATING";
    private static final String TYPE_TEXT = "TEXT";

    private final AppraisalTemplateRepository templateRepository;

    public AppraisalTemplateServiceImpl(AppraisalTemplateRepository templateRepository) {
        this.templateRepository = templateRepository;
    }

    @Override
    public List<AppraisalTemplateDTO> listTemplates(ReviewActorContext ctx) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        if (!PerformanceAccess.canManage(ctx) && !PerformanceAccess.canReadAll(ctx)
                && !PerformanceAccess.hasPermission(ctx, PerformanceAccess.PERM_WRITE)) {
            throw PerformanceAccess.forbidden("You do not have permission to view appraisal templates.");
        }
        List<AppraisalTemplate> rows = templateRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
        List<AppraisalTemplateDTO> out = new ArrayList<>();
        if (rows != null) {
            for (AppraisalTemplate row : rows) {
                if (row != null) {
                    out.add(toDTO(row));
                }
            }
        }
        return out;
    }

    @Override
    @Transactional
    public AppraisalTemplateDTO createTemplate(ReviewActorContext ctx, AppraisalTemplateRequestDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        requireManage(ctx);
        if (body == null) {
            throw PerformanceAccess.validation("Template details are required.");
        }
        String name = PerformanceAccess.requireText(body.name(), "Template name is required.");
        if (name.length() < 2 || name.length() > 120) {
            throw PerformanceAccess.validation("Template name must be between 2 and 120 characters.");
        }
        List<TemplateQuestionDTO> questions = normalizeQuestions(body.questions(), null);
        int scaleMax = body.ratingScaleMax() == null ? 5 : body.ratingScaleMax();
        if (scaleMax < 1 || scaleMax > 10) {
            throw PerformanceAccess.validation("Rating scale must be between 1 and 10.");
        }
        String status = normalizeStatus(body.status(), STATUS_ACTIVE);

        AppraisalTemplate template = new AppraisalTemplate();
        template.setTenantId(tenantId);
        template.setName(name);
        template.setDescription(PerformanceAccess.blankToNull(body.description()));
        template.setQuestionsJson(PerformanceJson.write(questions));
        template.setRatingScaleMax(scaleMax);
        template.setStatus(status);
        return toDTO(templateRepository.save(template));
    }

    @Override
    @Transactional
    public AppraisalTemplateDTO patchTemplate(ReviewActorContext ctx, String id,
                                              AppraisalTemplateRequestDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        requireManage(ctx);
        AppraisalTemplate template = findTemplate(id, tenantId);
        if (body == null) {
            throw PerformanceAccess.validation("Template details are required.");
        }
        if (body.name() != null) {
            String name = body.name().trim();
            if (name.length() < 2 || name.length() > 120) {
                throw PerformanceAccess.validation("Template name must be between 2 and 120 characters.");
            }
            template.setName(name);
        }
        if (body.description() != null) {
            template.setDescription(PerformanceAccess.blankToNull(body.description()));
        }
        if (body.ratingScaleMax() != null) {
            template.setRatingScaleMax(body.ratingScaleMax());
        }
        if (body.questions() != null) {
            template.setQuestionsJson(PerformanceJson.write(
                    normalizeQuestions(body.questions(), template.getRatingScaleMax())));
        }
        if (body.status() != null) {
            template.setStatus(normalizeStatus(body.status(), template.getStatus()));
        }
        return toDTO(templateRepository.save(template));
    }

    // ------------------------------------------------------------------

    AppraisalTemplate findTemplate(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw PerformanceAccess.notFound("Appraisal template not found.");
        }
        Optional<AppraisalTemplate> found = templateRepository.findByIdAndTenantId(id, tenantId);
        if (found == null || found.isEmpty()) {
            throw PerformanceAccess.notFound("Appraisal template not found.");
        }
        return found.get();
    }

    static List<TemplateQuestionDTO> questionsOf(AppraisalTemplate template) {
        return PerformanceJson.readList(template.getQuestionsJson(), TemplateQuestionDTO.class);
    }

    private static void requireManage(ReviewActorContext ctx) {
        if (!PerformanceAccess.canManage(ctx)) {
            throw PerformanceAccess.forbidden("Only cycle managers can edit appraisal templates.");
        }
    }

    private static List<TemplateQuestionDTO> normalizeQuestions(List<TemplateQuestionDTO> raw, Integer scaleMax) {
        if (raw == null || raw.isEmpty()) {
            throw PerformanceAccess.validation("At least one appraisal question is required.");
        }
        List<TemplateQuestionDTO> out = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        boolean hasRating = false;
        for (TemplateQuestionDTO question : raw) {
            if (question == null) {
                continue;
            }
            String key = PerformanceAccess.requireText(question.key(), "Question key is required.").trim();
            if (key.length() > 60) {
                throw PerformanceAccess.validation("Question key must be at most 60 characters.");
            }
            if (!keys.add(key)) {
                throw PerformanceAccess.validation("Duplicate question key: " + key);
            }
            String label = PerformanceAccess.requireText(question.label(), "Question label is required.");
            if (label.length() > 160) {
                throw PerformanceAccess.validation("Question label must be at most 160 characters.");
            }
            String type = question.type() == null ? TYPE_RATING : question.type().trim().toUpperCase();
            if (!TYPE_RATING.equals(type) && !TYPE_TEXT.equals(type)) {
                throw PerformanceAccess.validation("Question type must be RATING or TEXT.");
            }
            hasRating |= TYPE_RATING.equals(type);
            int weight = question.weight() == null ? 0 : question.weight();
            if (weight < 0 || weight > 100) {
                throw PerformanceAccess.validation("Question weight must be between 0 and 100.");
            }
            Integer maxScore = question.maxScore();
            if (maxScore == null && TYPE_RATING.equals(type)) {
                maxScore = scaleMax == null ? 5 : scaleMax;
            }
            if (maxScore != null && (maxScore < 1 || maxScore > 10)) {
                throw PerformanceAccess.validation("Question max score must be between 1 and 10.");
            }
            out.add(new TemplateQuestionDTO(key, label, type, weight,
                    TYPE_RATING.equals(type) ? maxScore : null));
        }
        if (out.isEmpty()) {
            throw PerformanceAccess.validation("At least one appraisal question is required.");
        }
        if (!hasRating) {
            throw PerformanceAccess.validation("At least one RATING question is required.");
        }
        return out;
    }

    private static String normalizeStatus(String raw, String fallback) {
        String status = raw == null ? fallback : raw.trim().toUpperCase();
        if (status == null || !STATUSES.contains(status)) {
            throw PerformanceAccess.validation("Template status must be ACTIVE or ARCHIVED.");
        }
        return status;
    }

    static AppraisalTemplateDTO toDTO(AppraisalTemplate template) {
        return new AppraisalTemplateDTO(
                template.getId(),
                template.getName(),
                template.getDescription(),
                questionsOf(template),
                template.getRatingScaleMax(),
                template.getStatus(),
                template.getCreatedAt() == null ? null : ISO.format(template.getCreatedAt()),
                template.getUpdatedAt() == null ? null : ISO.format(template.getUpdatedAt()));
    }
}
