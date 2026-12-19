package com.workzenhr.modules.communications.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.communications.domain.Survey;
import com.workzenhr.modules.communications.domain.SurveyAnswer;
import com.workzenhr.modules.communications.domain.SurveyOption;
import com.workzenhr.modules.communications.domain.SurveyQuestion;
import com.workzenhr.modules.communications.domain.SurveyResponse;
import com.workzenhr.modules.communications.infrastructure.SurveyAnswerRepository;
import com.workzenhr.modules.communications.infrastructure.SurveyOptionRepository;
import com.workzenhr.modules.communications.infrastructure.SurveyQuestionRepository;
import com.workzenhr.modules.communications.infrastructure.SurveyRepository;
import com.workzenhr.modules.communications.infrastructure.SurveyResponseRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link SurveyService}.
 *
 * <p>Anonymity is structural: responses store the submitting user id only to
 * enforce one response per member, and the results mapper never reads it back
 * into a DTO. A breakdown is suppressed while an anonymous survey is below
 * its {@code anonymityThreshold}, so small groups cannot be re-identified
 * from an eNPS average or a single comment.
 */
@Service
@Transactional(readOnly = true)
public class SurveyServiceImpl implements SurveyService {

    private static final int MAX_LIST = 50;
    private static final int DEFAULT_THRESHOLD = 5;
    private static final int MAX_THRESHOLD = 1000;
    private static final String MANAGE_PERMISSION = "surveys:manage";
    private static final String ENPS_PROMPT =
            "How likely are you to recommend working here to a friend or colleague?";
    private static final Set<String> QUESTION_TYPES = Set.of(
            SurveyQuestion.TYPE_NPS, SurveyQuestion.TYPE_RATING, SurveyQuestion.TYPE_TEXT,
            SurveyQuestion.TYPE_SINGLE_CHOICE, SurveyQuestion.TYPE_MULTI_CHOICE);

    private final SurveyRepository surveyRepository;
    private final SurveyQuestionRepository questionRepository;
    private final SurveyOptionRepository optionRepository;
    private final SurveyResponseRepository responseRepository;
    private final SurveyAnswerRepository answerRepository;

    public SurveyServiceImpl(SurveyRepository surveyRepository,
                             SurveyQuestionRepository questionRepository,
                             SurveyOptionRepository optionRepository,
                             SurveyResponseRepository responseRepository,
                             SurveyAnswerRepository answerRepository) {
        this.surveyRepository = surveyRepository;
        this.questionRepository = questionRepository;
        this.optionRepository = optionRepository;
        this.responseRepository = responseRepository;
        this.answerRepository = answerRepository;
    }

    // ------------------------------------------------------------------ reads

    @Override
    public SurveyListResponse listSurveys(SurveyActorContext ctx) {
        String tenantId = requireTenantId(ctx.tenantId());
        List<Survey> surveys = surveyRepository
                .findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenantId).stream()
                .limit(MAX_LIST)
                .toList();
        List<SurveyDTO> rows = new ArrayList<>(surveys.size());
        for (Survey survey : surveys) {
            rows.add(toDTO(tenantId, survey, ctx.actorUserId()));
        }
        return new SurveyListResponse(rows);
    }

    @Override
    public SurveyDetailResponse getSurvey(SurveyActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        Survey survey = findSurvey(tenantId, id);
        return new SurveyDetailResponse(toDTO(tenantId, survey, ctx.actorUserId()));
    }

    // ---------------------------------------------------------------- create

    @Override
    @Transactional
    public SurveyDetailResponse createSurvey(SurveyActorContext ctx, CreateSurveyRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        if (request == null) {
            throw validation("Survey payload is required.");
        }
        String title = request.title() == null ? "" : request.title().trim();
        if (title.isEmpty() || title.length() > 160) {
            throw validation("Title must be between 1 and 160 characters.");
        }
        String kind = request.kind() == null ? Survey.KIND_ENPS : request.kind().toUpperCase(Locale.ROOT);
        if (!Survey.KIND_ENPS.equals(kind) && !Survey.KIND_PULSE.equals(kind)) {
            throw validation("kind must be ENPS or PULSE.");
        }
        int threshold = request.anonymityThreshold() == null
                ? DEFAULT_THRESHOLD : request.anonymityThreshold();
        if (threshold < 1 || threshold > MAX_THRESHOLD) {
            throw validation("anonymityThreshold must be between 1 and " + MAX_THRESHOLD + ".");
        }
        Instant now = Instant.now();
        if (request.closesAt() != null && !request.closesAt().isAfter(now)) {
            throw validation("closesAt must be in the future.");
        }

        List<CreateSurveyQuestionRequest> requested = request.questions() == null
                ? List.of() : request.questions();
        if (requested.isEmpty() && Survey.KIND_ENPS.equals(kind)) {
            requested = List.of(new CreateSurveyQuestionRequest(
                    ENPS_PROMPT, SurveyQuestion.TYPE_NPS, true, 0, 10, null));
        }
        if (requested.isEmpty()) {
            throw validation("A pulse survey needs at least one question.");
        }
        if (requested.size() > 20) {
            throw validation("A survey can have at most 20 questions.");
        }

        Survey survey = new Survey();
        survey.setTenantId(tenantId);
        survey.setTitle(title);
        survey.setDescription(request.description() != null && !request.description().isBlank()
                ? request.description().trim() : null);
        survey.setKind(kind);
        survey.setStatus(Survey.STATUS_OPEN);
        survey.setAnonymous(request.anonymous() == null || request.anonymous());
        survey.setAnonymityThreshold(threshold);
        survey.setClosesAt(request.closesAt());
        survey.setCreatedByEmail(ctx.actorEmail());
        survey.setCreatedAt(now);
        survey.setUpdatedAt(now);
        survey = surveyRepository.save(survey);

        int position = 0;
        for (CreateSurveyQuestionRequest questionRequest : requested) {
            createQuestion(tenantId, survey.getId(), questionRequest, position++);
        }
        return new SurveyDetailResponse(toDTO(tenantId, survey, ctx.actorUserId()));
    }

    private void createQuestion(String tenantId, String surveyId,
                                CreateSurveyQuestionRequest request, int position) {
        if (request == null || request.prompt() == null || request.prompt().trim().isEmpty()) {
            throw validation("Every question needs a prompt.");
        }
        String prompt = request.prompt().trim();
        if (prompt.length() > 500) {
            throw validation("Question prompts are limited to 500 characters.");
        }
        String type = request.type() == null ? "" : request.type().toUpperCase(Locale.ROOT);
        if (!QUESTION_TYPES.contains(type)) {
            throw validation("Unsupported question type.");
        }
        Integer scaleMin = request.scaleMin();
        Integer scaleMax = request.scaleMax();
        List<String> labels = request.options() == null ? List.of() : request.options();
        if (SurveyQuestion.TYPE_NPS.equals(type)) {
            scaleMin = 0;
            scaleMax = 10;
        } else if (SurveyQuestion.TYPE_RATING.equals(type)) {
            scaleMin = scaleMin == null ? 1 : scaleMin;
            scaleMax = scaleMax == null ? 5 : scaleMax;
            if (scaleMin < 0 || scaleMax > 10 || scaleMax <= scaleMin) {
                throw validation("A rating scale must satisfy 0 <= min < max <= 10.");
            }
        } else if (SurveyQuestion.TYPE_SINGLE_CHOICE.equals(type)
                || SurveyQuestion.TYPE_MULTI_CHOICE.equals(type)) {
            scaleMin = null;
            scaleMax = null;
            List<String> cleaned = cleanOptions(labels);
            if (cleaned.size() < 2 || cleaned.size() > 10) {
                throw validation("Choice questions need between 2 and 10 options.");
            }
            labels = cleaned;
        } else {
            scaleMin = null;
            scaleMax = null;
            labels = List.of();
        }

        SurveyQuestion question = new SurveyQuestion();
        question.setTenantId(tenantId);
        question.setSurveyId(surveyId);
        question.setPrompt(prompt);
        question.setType(type);
        question.setPosition(position);
        question.setRequired(request.required() == null || request.required());
        question.setScaleMin(scaleMin);
        question.setScaleMax(scaleMax);
        question = questionRepository.save(question);

        for (int i = 0; i < labels.size(); i++) {
            SurveyOption option = new SurveyOption();
            option.setTenantId(tenantId);
            option.setQuestionId(question.getId());
            option.setLabel(labels.get(i));
            option.setPosition(i);
            optionRepository.save(option);
        }
    }

    private List<String> cleanOptions(List<String> labels) {
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<String> cleaned = new ArrayList<>();
        for (String label : labels) {
            String trimmed = label == null ? "" : label.trim();
            if (trimmed.isEmpty() || trimmed.length() > 160) {
                throw validation("Option labels must be between 1 and 160 characters.");
            }
            if (seen.add(trimmed.toLowerCase(Locale.ROOT))) {
                cleaned.add(trimmed);
            }
        }
        return cleaned;
    }

    // --------------------------------------------------------------- respond

    @Override
    @Transactional
    public SurveyDetailResponse submitResponse(SurveyActorContext ctx, String id, SubmitSurveyResponseRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        Survey survey = findSurvey(tenantId, id);
        if (!Survey.STATUS_OPEN.equals(survey.getStatus())) {
            throw conflict("This survey is closed.");
        }
        if (survey.getClosesAt() != null && !survey.getClosesAt().isAfter(Instant.now())) {
            throw conflict("This survey has ended.");
        }
        String userId = ctx.actorUserId();
        if (userId == null || userId.isBlank()) {
            throw validation("actorUserId is required.");
        }
        if (responseRepository.existsBySurveyIdAndUserId(survey.getId(), userId)) {
            throw conflict("You have already responded to this survey.");
        }

        List<SurveyQuestion> questions = questionRepository
                .findByTenantIdAndSurveyIdOrderByPositionAsc(tenantId, survey.getId());
        Map<String, SurveyQuestion> questionById = new LinkedHashMap<>();
        for (SurveyQuestion question : questions) {
            questionById.put(question.getId(), question);
        }
        Map<String, List<SurveyOption>> optionsByQuestion = new HashMap<>();
        for (SurveyQuestion question : questions) {
            optionsByQuestion.put(question.getId(),
                    optionRepository.findByTenantIdAndQuestionIdOrderByPositionAsc(tenantId, question.getId()));
        }

        Map<String, SurveyAnswerInput> answersByQuestion = new LinkedHashMap<>();
        if (request == null || request.answers() == null || request.answers().isEmpty()) {
            throw validation("At least one answer is required.");
        }
        for (SurveyAnswerInput answer : request.answers()) {
            if (answer == null || answer.questionId() == null
                    || !questionById.containsKey(answer.questionId())) {
                throw validation("Every answer must reference a question of this survey.");
            }
            if (answersByQuestion.put(answer.questionId(), answer) != null) {
                throw validation("A question can only be answered once.");
            }
        }

        Instant now = Instant.now();
        SurveyResponse response = new SurveyResponse();
        response.setTenantId(tenantId);
        response.setSurveyId(survey.getId());
        response.setUserId(userId);
        response.setSubmittedAt(now);
        response = responseRepository.save(response);

        List<SurveyAnswer> rows = new ArrayList<>();
        for (SurveyQuestion question : questions) {
            SurveyAnswerInput input = answersByQuestion.get(question.getId());
            boolean answered = input != null && hasPayload(input);
            if (!answered) {
                if (question.isRequired()) {
                    throw validation("Please answer: " + question.getPrompt());
                }
                continue;
            }
            SurveyAnswer answer = new SurveyAnswer();
            answer.setTenantId(tenantId);
            answer.setResponseId(response.getId());
            answer.setQuestionId(question.getId());
            switch (question.getType()) {
                case SurveyQuestion.TYPE_NPS -> {
                    int value = requireNumber(input);
                    if (value < 0 || value > 10) {
                        throw validation("NPS answers must be between 0 and 10.");
                    }
                    answer.setNumberValue(value);
                }
                case SurveyQuestion.TYPE_RATING -> {
                    int value = requireNumber(input);
                    int min = question.getScaleMin() == null ? 1 : question.getScaleMin();
                    int max = question.getScaleMax() == null ? 5 : question.getScaleMax();
                    if (value < min || value > max) {
                        throw validation("Rating answers must be between " + min + " and " + max + ".");
                    }
                    answer.setNumberValue(value);
                }
                case SurveyQuestion.TYPE_TEXT -> {
                    String text = input.textValue() == null ? "" : input.textValue().trim();
                    if (text.length() > 2000) {
                        throw validation("Text answers are limited to 2000 characters.");
                    }
                    answer.setTextValue(text);
                }
                case SurveyQuestion.TYPE_SINGLE_CHOICE, SurveyQuestion.TYPE_MULTI_CHOICE -> {
                    List<String> chosen = input.optionIds() == null ? List.of() : input.optionIds();
                    Set<String> allowed = new LinkedHashSet<>();
                    for (SurveyOption option : optionsByQuestion.getOrDefault(question.getId(), List.of())) {
                        allowed.add(option.getId());
                    }
                    LinkedHashSet<String> valid = new LinkedHashSet<>();
                    for (String optionId : chosen) {
                        if (optionId == null || !allowed.contains(optionId)) {
                            throw validation("That option does not belong to the question.");
                        }
                        valid.add(optionId);
                    }
                    if (SurveyQuestion.TYPE_SINGLE_CHOICE.equals(question.getType()) && valid.size() != 1) {
                        throw validation("Pick exactly one option.");
                    }
                    if (SurveyQuestion.TYPE_MULTI_CHOICE.equals(question.getType()) && valid.isEmpty()) {
                        throw validation("Pick at least one option.");
                    }
                    answer.setOptionIds(String.join(",", valid));
                }
                default -> throw validation("Unsupported question type.");
            }
            rows.add(answer);
        }
        answerRepository.saveAll(rows);
        return new SurveyDetailResponse(toDTO(tenantId, survey, ctx.actorUserId()));
    }

    private static boolean hasPayload(SurveyAnswerInput input) {
        return input.numberValue() != null
                || (input.textValue() != null && !input.textValue().isBlank())
                || (input.optionIds() != null && !input.optionIds().isEmpty());
    }

    private static int requireNumber(SurveyAnswerInput input) {
        if (input.numberValue() == null) {
            throw validation("A numeric answer is required.");
        }
        return input.numberValue();
    }

    // --------------------------------------------------------------- results

    @Override
    public SurveyResultsResponse results(SurveyActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        requireManage(ctx);
        Survey survey = findSurvey(tenantId, id);
        long responseCount = responseRepository.countByTenantIdAndSurveyId(tenantId, survey.getId());
        int threshold = survey.getAnonymityThreshold();
        boolean suppressed = survey.isAnonymous() && responseCount < threshold;
        if (suppressed) {
            return new SurveyResultsResponse(
                    survey.getId(), survey.getTitle(), survey.getKind(), survey.getStatus(),
                    responseCount, threshold, true,
                    null, null, null, null, null, null, List.of(), List.of());
        }

        List<SurveyResponse> responses = responseRepository.findByTenantIdAndSurveyId(tenantId, survey.getId());
        List<String> responseIds = responses.stream().map(SurveyResponse::getId).toList();
        List<SurveyAnswer> answers = responseIds.isEmpty()
                ? List.of() : answerRepository.findByTenantIdAndResponseIdIn(tenantId, responseIds);
        List<SurveyQuestion> questions = questionRepository
                .findByTenantIdAndSurveyIdOrderByPositionAsc(tenantId, survey.getId());

        long[] npsBuckets = new long[11];
        long promoters = 0;
        long passives = 0;
        long detractors = 0;
        long npsTotal = 0;
        for (SurveyAnswer answer : answers) {
            if (answer.getNumberValue() == null) {
                continue;
            }
            SurveyQuestion question = questions.stream()
                    .filter(q -> q.getId().equals(answer.getQuestionId()))
                    .findFirst().orElse(null);
            if (question == null || !SurveyQuestion.TYPE_NPS.equals(question.getType())) {
                continue;
            }
            int score = answer.getNumberValue();
            if (score < 0 || score > 10) {
                continue;
            }
            npsBuckets[score]++;
            npsTotal++;
            if (score >= 9) {
                promoters++;
            } else if (score >= 7) {
                passives++;
            } else {
                detractors++;
            }
        }
        Integer eNps = null;
        Double promoterPercent = null;
        Double detractorPercent = null;
        if (npsTotal > 0) {
            promoterPercent = round1(promoters * 100.0 / npsTotal);
            detractorPercent = round1(detractors * 100.0 / npsTotal);
            eNps = (int) Math.round((promoters - detractors) * 100.0 / npsTotal);
        }
        List<NpsBucketDTO> distribution = new ArrayList<>(11);
        for (int score = 0; score <= 10; score++) {
            distribution.add(new NpsBucketDTO(score, npsBuckets[score]));
        }

        List<SurveyQuestionResultDTO> questionResults = new ArrayList<>(questions.size());
        for (SurveyQuestion question : questions) {
            List<SurveyAnswer> questionAnswers = answers.stream()
                    .filter(answer -> question.getId().equals(answer.getQuestionId()))
                    .toList();
            Double average = null;
            if (SurveyQuestion.TYPE_NPS.equals(question.getType())
                    || SurveyQuestion.TYPE_RATING.equals(question.getType())) {
                java.util.OptionalDouble avg = questionAnswers.stream()
                        .map(SurveyAnswer::getNumberValue)
                        .filter(java.util.Objects::nonNull)
                        .mapToInt(Integer::intValue)
                        .average();
                average = avg.isPresent() ? round1(avg.getAsDouble()) : null;
            }
            List<SurveyOptionResultDTO> optionResults = List.of();
            if (SurveyQuestion.TYPE_SINGLE_CHOICE.equals(question.getType())
                    || SurveyQuestion.TYPE_MULTI_CHOICE.equals(question.getType())) {
                List<SurveyOption> options = optionRepository
                        .findByTenantIdAndQuestionIdOrderByPositionAsc(tenantId, question.getId());
                Map<String, Long> counts = new HashMap<>();
                for (SurveyAnswer answer : questionAnswers) {
                    if (answer.getOptionIds() == null) {
                        continue;
                    }
                    for (String optionId : answer.getOptionIds().split(",")) {
                        if (!optionId.isBlank()) {
                            counts.merge(optionId, 1L, Long::sum);
                        }
                    }
                }
                optionResults = options.stream()
                        .map(option -> new SurveyOptionResultDTO(
                                option.getId(), option.getLabel(), counts.getOrDefault(option.getId(), 0L)))
                        .toList();
            }
            List<String> textAnswers = questionAnswers.stream()
                    .map(SurveyAnswer::getTextValue)
                    .filter(text -> text != null && !text.isBlank())
                    .limit(200)
                    .toList();
            questionResults.add(new SurveyQuestionResultDTO(
                    question.getId(), question.getPrompt(), question.getType(),
                    questionAnswers.size(), average, optionResults, textAnswers));
        }

        return new SurveyResultsResponse(
                survey.getId(), survey.getTitle(), survey.getKind(), survey.getStatus(),
                responseCount, threshold, false,
                eNps, promoters, passives, detractors, promoterPercent, detractorPercent,
                distribution, questionResults);
    }

    // -------------------------------------------------------------- lifecycle

    @Override
    @Transactional
    public SurveyDetailResponse patchSurvey(SurveyActorContext ctx, String id, PatchSurveyRequest request) {
        String tenantId = requireTenantId(ctx.tenantId());
        requireManage(ctx);
        Survey survey = findSurvey(tenantId, id);
        String action = request == null ? null : request.action();
        if ("close".equals(action)) {
            if (!Survey.STATUS_OPEN.equals(survey.getStatus())) {
                throw conflict("This survey is already closed.");
            }
            survey.setStatus(Survey.STATUS_CLOSED);
        } else if ("reopen".equals(action)) {
            if (!Survey.STATUS_CLOSED.equals(survey.getStatus())) {
                throw conflict("This survey is already open.");
            }
            survey.setStatus(Survey.STATUS_OPEN);
            if (survey.getClosesAt() != null && !survey.getClosesAt().isAfter(Instant.now())) {
                survey.setClosesAt(null);
            }
        } else {
            throw validation("action must be close or reopen.");
        }
        survey.setUpdatedAt(Instant.now());
        survey = surveyRepository.save(survey);
        return new SurveyDetailResponse(toDTO(tenantId, survey, ctx.actorUserId()));
    }

    @Override
    @Transactional
    public DeleteResponse deleteSurvey(SurveyActorContext ctx, String id) {
        String tenantId = requireTenantId(ctx.tenantId());
        requireManage(ctx);
        Survey survey = findSurvey(tenantId, id);
        survey.setDeletedAt(Instant.now());
        survey.setUpdatedAt(Instant.now());
        surveyRepository.save(survey);
        return new DeleteResponse(true);
    }

    // --------------------------------------------------------------- helpers

    private Survey findSurvey(String tenantId, String id) {
        return surveyRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> notFound("Survey not found."));
    }

    private SurveyDTO toDTO(String tenantId, Survey survey, String actorUserId) {
        List<SurveyQuestion> questions = questionRepository
                .findByTenantIdAndSurveyIdOrderByPositionAsc(tenantId, survey.getId());
        List<SurveyQuestionDTO> questionDtos = new ArrayList<>(questions.size());
        for (SurveyQuestion question : questions) {
            List<SurveyOptionDTO> options = optionRepository
                    .findByTenantIdAndQuestionIdOrderByPositionAsc(tenantId, question.getId()).stream()
                    .map(option -> new SurveyOptionDTO(option.getId(), option.getLabel()))
                    .toList();
            questionDtos.add(new SurveyQuestionDTO(
                    question.getId(), question.getPrompt(), question.getType(), question.getPosition(),
                    question.isRequired(), question.getScaleMin(), question.getScaleMax(), options));
        }
        long responseCount = responseRepository.countByTenantIdAndSurveyId(tenantId, survey.getId());
        boolean respondedByMe = actorUserId != null
                && responseRepository.existsBySurveyIdAndUserId(survey.getId(), actorUserId);
        return new SurveyDTO(
                survey.getId(), survey.getTitle(), survey.getDescription(), survey.getKind(),
                survey.getStatus(), survey.isAnonymous(), survey.getAnonymityThreshold(),
                survey.getClosesAt(), survey.getCreatedAt(), survey.getCreatedByEmail(),
                questionDtos, responseCount, respondedByMe);
    }

    private void requireManage(SurveyActorContext ctx) {
        boolean canManage = ctx.permissions() != null
                && (ctx.permissions().contains(MANAGE_PERMISSION) || ctx.permissions().contains("*"));
        if (!canManage) {
            throw forbidden("You need the surveys:manage permission.");
        }
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static String requireTenantId(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return tenantId;
    }

    private static BusinessException notFound(String message) {
        return new BusinessException(ErrorCodes.NOT_FOUND, 404, message);
    }

    private static BusinessException forbidden(String message) {
        return new BusinessException(ErrorCodes.FORBIDDEN, 403, message);
    }

    private static BusinessException conflict(String message) {
        return new BusinessException(ErrorCodes.CONFLICT, 409, message);
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }
}
