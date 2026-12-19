package com.workzenhr.modules.communications.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.communications.domain.Survey;
import com.workzenhr.modules.communications.domain.SurveyAnswer;
import com.workzenhr.modules.communications.domain.SurveyQuestion;
import com.workzenhr.modules.communications.domain.SurveyResponse;
import com.workzenhr.modules.communications.infrastructure.SurveyAnswerRepository;
import com.workzenhr.modules.communications.infrastructure.SurveyOptionRepository;
import com.workzenhr.modules.communications.infrastructure.SurveyQuestionRepository;
import com.workzenhr.modules.communications.infrastructure.SurveyRepository;
import com.workzenhr.modules.communications.infrastructure.SurveyResponseRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Survey rules (#117): eNPS defaults, anonymity-threshold suppression,
 * eNPS arithmetic, one response per member and per-question answer validation.
 */
@ExtendWith(MockitoExtension.class)
class SurveyServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String USER = "user-1";

    @Mock
    private SurveyRepository surveyRepository;
    @Mock
    private SurveyQuestionRepository questionRepository;
    @Mock
    private SurveyOptionRepository optionRepository;
    @Mock
    private SurveyResponseRepository responseRepository;
    @Mock
    private SurveyAnswerRepository answerRepository;

    private SurveyServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SurveyServiceImpl(
                surveyRepository, questionRepository, optionRepository, responseRepository, answerRepository);
    }

    private SurveyActorContext ctx(String... permissions) {
        return new SurveyActorContext(TENANT, "hr@example.com", "HR_ADMIN", USER, List.of(permissions));
    }

    private Survey survey(String status, boolean anonymous, int threshold) {
        Survey survey = new Survey();
        survey.setId("survey-1");
        survey.setTenantId(TENANT);
        survey.setTitle("eNPS Q4");
        survey.setKind(Survey.KIND_ENPS);
        survey.setStatus(status);
        survey.setAnonymous(anonymous);
        survey.setAnonymityThreshold(threshold);
        survey.setCreatedByEmail("hr@example.com");
        survey.setCreatedAt(Instant.parse("2026-06-01T10:00:00Z"));
        survey.setUpdatedAt(survey.getCreatedAt());
        return survey;
    }

    private SurveyQuestion npsQuestion() {
        SurveyQuestion question = new SurveyQuestion();
        question.setId("q-1");
        question.setTenantId(TENANT);
        question.setSurveyId("survey-1");
        question.setPrompt("Recommend?");
        question.setType(SurveyQuestion.TYPE_NPS);
        question.setPosition(0);
        question.setRequired(true);
        question.setScaleMin(0);
        question.setScaleMax(10);
        return question;
    }

    private SurveyAnswer npsAnswer(String responseId, int score) {
        SurveyAnswer answer = new SurveyAnswer();
        answer.setTenantId(TENANT);
        answer.setResponseId(responseId);
        answer.setQuestionId("q-1");
        answer.setNumberValue(score);
        return answer;
    }

    private SurveyResponse response(String id) {
        SurveyResponse response = new SurveyResponse();
        response.setId(id);
        response.setTenantId(TENANT);
        response.setSurveyId("survey-1");
        response.setUserId("user-" + id);
        response.setSubmittedAt(Instant.now());
        return response;
    }

    // ----------------------------------------------------------------- create

    @Test
    void enpsCreateAddsStandardNpsQuestionWhenNoneSupplied() {
        when(surveyRepository.save(any())).thenAnswer(invocation -> {
            Survey saved = invocation.getArgument(0);
            saved.setId("survey-1");
            return saved;
        });
        when(questionRepository.save(any())).thenAnswer(invocation -> {
            SurveyQuestion saved = invocation.getArgument(0);
            saved.setId("q-1");
            return saved;
        });
        when(responseRepository.countByTenantIdAndSurveyId(TENANT, "survey-1")).thenReturn(0L);
        when(responseRepository.existsBySurveyIdAndUserId("survey-1", USER)).thenReturn(false);

        SurveyDetailResponse response = service.createSurvey(
                ctx("surveys:manage"),
                new CreateSurveyRequest("eNPS Q4", null, "ENPS", null, null, null, null));

        ArgumentCaptor<SurveyQuestion> captor = ArgumentCaptor.forClass(SurveyQuestion.class);
        verify(questionRepository).save(captor.capture());
        SurveyQuestion saved = captor.getValue();
        assertThat(saved.getType()).isEqualTo(SurveyQuestion.TYPE_NPS);
        assertThat(saved.getScaleMin()).isZero();
        assertThat(saved.getScaleMax()).isEqualTo(10);
        assertThat(saved.isRequired()).isTrue();
        assertThat(response.survey().kind()).isEqualTo(Survey.KIND_ENPS);
    }

    @Test
    void pulseCreateWithoutQuestionsIsRejected() {
        assertThatThrownBy(() -> service.createSurvey(
                        ctx("surveys:manage"),
                        new CreateSurveyRequest("Pulse", null, "PULSE", null, null, null, List.of())))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("at least one question");
        verify(surveyRepository, never()).save(any());
    }

    // ---------------------------------------------------------------- results

    @Test
    void resultsAreSuppressedBelowTheAnonymityThreshold() {
        Survey survey = survey(Survey.STATUS_OPEN, true, 5);
        when(surveyRepository.findByIdAndTenantIdAndDeletedAtIsNull("survey-1", TENANT))
                .thenReturn(Optional.of(survey));
        when(responseRepository.countByTenantIdAndSurveyId(TENANT, "survey-1")).thenReturn(3L);

        SurveyResultsResponse results = service.results(ctx("surveys:manage"), "survey-1");

        assertThat(results.suppressed()).isTrue();
        assertThat(results.responseCount()).isEqualTo(3L);
        assertThat(results.anonymityThreshold()).isEqualTo(5);
        assertThat(results.eNpsScore()).isNull();
        assertThat(results.distribution()).isEmpty();
        assertThat(results.questions()).isEmpty();
    }

    @Test
    void resultsComputeEnpsAtOrAboveThreshold() {
        Survey survey = survey(Survey.STATUS_OPEN, true, 2);
        when(surveyRepository.findByIdAndTenantIdAndDeletedAtIsNull("survey-1", TENANT))
                .thenReturn(Optional.of(survey));
        when(responseRepository.countByTenantIdAndSurveyId(TENANT, "survey-1")).thenReturn(3L);
        when(responseRepository.findByTenantIdAndSurveyId(TENANT, "survey-1"))
                .thenReturn(List.of(response("r1"), response("r2"), response("r3")));
        when(answerRepository.findByTenantIdAndResponseIdIn(TENANT, List.of("r1", "r2", "r3")))
                .thenReturn(List.of(npsAnswer("r1", 10), npsAnswer("r2", 9), npsAnswer("r3", 5)));
        when(questionRepository.findByTenantIdAndSurveyIdOrderByPositionAsc(TENANT, "survey-1"))
                .thenReturn(List.of(npsQuestion()));

        SurveyResultsResponse results = service.results(ctx("surveys:manage"), "survey-1");

        assertThat(results.suppressed()).isFalse();
        assertThat(results.eNpsScore()).isEqualTo(33);
        assertThat(results.promoters()).isEqualTo(2L);
        assertThat(results.passives()).isZero();
        assertThat(results.detractors()).isEqualTo(1L);
        assertThat(results.promoterPercent()).isEqualTo(66.7);
        assertThat(results.detractorPercent()).isEqualTo(33.3);
        assertThat(results.distribution()).hasSize(11);
        assertThat(results.distribution().get(10).count()).isEqualTo(1L);
        assertThat(results.distribution().get(5).count()).isEqualTo(1L);
        assertThat(results.questions()).hasSize(1);
        assertThat(results.questions().get(0).average()).isEqualTo(8.0);
    }

    @Test
    void resultsRequireManagePermission() {
        assertThatThrownBy(() -> service.results(ctx("surveys:respond"), "survey-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("surveys:manage");
    }

    // ---------------------------------------------------------------- respond

    @Test
    void oneResponsePerMemberIsEnforced() {
        when(surveyRepository.findByIdAndTenantIdAndDeletedAtIsNull("survey-1", TENANT))
                .thenReturn(Optional.of(survey(Survey.STATUS_OPEN, true, 5)));
        when(responseRepository.existsBySurveyIdAndUserId("survey-1", USER)).thenReturn(true);

        assertThatThrownBy(() -> service.submitResponse(
                        ctx("surveys:respond"), "survey-1",
                        new SubmitSurveyResponseRequest(List.of(new SurveyAnswerInput("q-1", 9, null, null)))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already responded");
        verify(responseRepository, never()).save(any());
    }

    @Test
    void npsAnswerOutsideZeroToTenIsRejected() {
        when(surveyRepository.findByIdAndTenantIdAndDeletedAtIsNull("survey-1", TENANT))
                .thenReturn(Optional.of(survey(Survey.STATUS_OPEN, true, 5)));
        when(responseRepository.existsBySurveyIdAndUserId("survey-1", USER)).thenReturn(false);
        when(questionRepository.findByTenantIdAndSurveyIdOrderByPositionAsc(TENANT, "survey-1"))
                .thenReturn(List.of(npsQuestion()));
        when(responseRepository.save(any())).thenAnswer(invocation -> {
            SurveyResponse saved = invocation.getArgument(0);
            saved.setId("r-1");
            return saved;
        });

        assertThatThrownBy(() -> service.submitResponse(
                        ctx("surveys:respond"), "survey-1",
                        new SubmitSurveyResponseRequest(List.of(new SurveyAnswerInput("q-1", 11, null, null)))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("between 0 and 10");
    }

    @Test
    void validResponseStoresOneAnswerAndFlipsRespondedByMe() {
        Survey survey = survey(Survey.STATUS_OPEN, true, 5);
        when(surveyRepository.findByIdAndTenantIdAndDeletedAtIsNull("survey-1", TENANT))
                .thenReturn(Optional.of(survey));
        when(responseRepository.existsBySurveyIdAndUserId("survey-1", USER)).thenReturn(false, true);
        when(questionRepository.findByTenantIdAndSurveyIdOrderByPositionAsc(TENANT, "survey-1"))
                .thenReturn(List.of(npsQuestion()));
        when(responseRepository.save(any())).thenAnswer(invocation -> {
            SurveyResponse saved = invocation.getArgument(0);
            saved.setId("r-1");
            return saved;
        });
        when(responseRepository.countByTenantIdAndSurveyId(TENANT, "survey-1")).thenReturn(1L);

        SurveyDetailResponse response = service.submitResponse(
                ctx("surveys:respond"), "survey-1",
                new SubmitSurveyResponseRequest(List.of(new SurveyAnswerInput("q-1", 9, null, null))));

        ArgumentCaptor<List<SurveyAnswer>> captor = ArgumentCaptor.forClass(List.class);
        verify(answerRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(1);
        assertThat(captor.getValue().get(0).getNumberValue()).isEqualTo(9);
        assertThat(response.survey().respondedByMe()).isTrue();
    }

    // -------------------------------------------------------------- lifecycle

    @Test
    void closeThenReopenFlipsStatus() {
        Survey survey = survey(Survey.STATUS_OPEN, true, 5);
        when(surveyRepository.findByIdAndTenantIdAndDeletedAtIsNull("survey-1", TENANT))
                .thenReturn(Optional.of(survey));
        when(surveyRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(questionRepository.findByTenantIdAndSurveyIdOrderByPositionAsc(TENANT, "survey-1"))
                .thenReturn(List.of());
        when(responseRepository.countByTenantIdAndSurveyId(TENANT, "survey-1")).thenReturn(0L);
        when(responseRepository.existsBySurveyIdAndUserId("survey-1", USER)).thenReturn(false);

        SurveyDetailResponse closed = service.patchSurvey(
                ctx("surveys:manage"), "survey-1", new PatchSurveyRequest("close"));
        SurveyDetailResponse reopened = service.patchSurvey(
                ctx("surveys:manage"), "survey-1", new PatchSurveyRequest("reopen"));

        assertThat(closed.survey().status()).isEqualTo(Survey.STATUS_CLOSED);
        assertThat(reopened.survey().status()).isEqualTo(Survey.STATUS_OPEN);
    }
}
