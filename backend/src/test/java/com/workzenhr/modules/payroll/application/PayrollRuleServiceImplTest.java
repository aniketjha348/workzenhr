package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Rule-create binding pin (audit C3): {@link PayrollRuleCreateRequest#config}
 * is declared {@code String}, but the FE historically posted the config as a
 * JSON OBJECT. These tests pin the actual Jackson behaviour (object token
 * into a String record component with modules registered via
 * {@code findAndRegisterModules()}, as Spring Boot does) so the FE fix —
 * stringify the config — rests on evidence, not assumption. The service
 * itself only ever receives the already-bound record.
 */
class PayrollRuleServiceImplTest {

    private static final String TENANT = "tenant-a";
    private static final String CONFIG_JSON = "{\"pf\":{\"enabled\":true,\"employeeRate\":0.12}}";

    private final PayrollRuleRepository repository = mock(PayrollRuleRepository.class);
    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final PayrollRuleServiceImpl service = new PayrollRuleServiceImpl(repository, objectMapper);
    private final List<PayrollRule> store = new ArrayList<>();

    @BeforeEach
    void stubStore() {
        store.clear();
        when(repository.save(any(PayrollRule.class))).thenAnswer(inv -> {
            PayrollRule rule = inv.getArgument(0);
            if (rule.getId() == null) {
                rule.setId("rule-" + (store.size() + 1));
            }
            if (!store.contains(rule)) {
                store.add(rule);
            }
            return rule;
        });
        when(repository.findByTenantIdOrderByVersionDesc(anyString()))
                .thenAnswer(inv -> store.stream()
                        .sorted((a, b) -> Integer.compare(b.getVersion(), a.getVersion()))
                        .toList());
        when(repository.findByTenantIdAndVersion(anyString(), any()))
                .thenAnswer(inv -> {
                    String tenant = inv.getArgument(0);
                    Integer version = inv.getArgument(1);
                    return store.stream()
                            .filter(r -> tenant.equals(r.getTenantId())
                                    && java.util.Objects.equals(version, r.getVersion()))
                            .findFirst();
                });
    }

    // ---------------------------------------------------------------- V43 sign-off

    private PayrollRuleResponse publishVersionOne() {
        return service.createPayrollRule(TENANT, "owner@acme.test",
                new PayrollRuleCreateRequest("FY26 statutory", CONFIG_JSON, LocalDate.of(2026, 4, 1)));
    }

    @Test
    void ownerAcknowledgmentRecordsSignerCapacityAndReference() {
        publishVersionOne();

        PayrollRuleResponse acked = service.acknowledgePayrollRule(TENANT, "owner@acme.test", "OWNER", 1,
                new PayrollRuleAcknowledgeRequest("CA R. Mehta, FRN 123456", "signoff-2026-04.pdf"));

        assertThat(acked.statutorilyAcknowledged()).isTrue();
        assertThat(acked.acknowledgedByEmail()).isEqualTo("owner@acme.test");
        assertThat(acked.acknowledgedAuthority()).isEqualTo("CA R. Mehta, FRN 123456");
        assertThat(acked.acknowledgedRuleRef()).isEqualTo("signoff-2026-04.pdf");
        assertThat(acked.acknowledgedAt()).isNotNull();
    }

    /** Sign-off is a governance act: a payroll operator must not self-attest. */
    @Test
    void nonOwnerCannotAcknowledge() {
        publishVersionOne();

        assertThatThrownBy(() -> service.acknowledgePayrollRule(TENANT, "hr@acme.test", "HR_ADMIN", 1,
                new PayrollRuleAcknowledgeRequest("self-attested", null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).status()).isEqualTo(403));
    }

    /** Immutable history: a different sign-off belongs on a new version. */
    @Test
    void secondAcknowledgmentOfSameVersionConflicts() {
        publishVersionOne();
        service.acknowledgePayrollRule(TENANT, "owner@acme.test", "OWNER", 1,
                new PayrollRuleAcknowledgeRequest("CA R. Mehta", null));

        assertThatThrownBy(() -> service.acknowledgePayrollRule(TENANT, "owner@acme.test", "OWNER", 1,
                new PayrollRuleAcknowledgeRequest("CA S. Rao", null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).status()).isEqualTo(409));
    }

    /** "Who verified this" is the point of the record — a blank capacity is refused. */
    @Test
    void blankAuthorityRejected() {
        publishVersionOne();

        assertThatThrownBy(() -> service.acknowledgePayrollRule(TENANT, "owner@acme.test", "OWNER", 1,
                new PayrollRuleAcknowledgeRequest("   ", null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).status()).isEqualTo(400));
    }

    @Test
    void unknownVersionIs404() {
        publishVersionOne();

        assertThatThrownBy(() -> service.acknowledgePayrollRule(TENANT, "owner@acme.test", "OWNER", 99,
                new PayrollRuleAcknowledgeRequest("CA R. Mehta", null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).status()).isEqualTo(404));
    }

    @Test
    void objectConfigTokenFailsToBindIntoStringField() throws Exception {
        String payload = "{\"name\":\"FY2026-27\",\"config\":{\"pf\":{\"enabled\":true}},"
                + "\"effectiveFrom\":\"2026-04-01\"}";
        assertThatThrownBy(() -> objectMapper.readValue(payload, PayrollRuleCreateRequest.class))
                .isInstanceOf(JacksonException.class);
    }

    @Test
    void stringConfigBindsVerbatim() throws Exception {
        String payload = "{\"name\":\"FY2026-27\",\"config\":\"{\\\"pf\\\":{\\\"enabled\\\":true}}\","
                + "\"effectiveFrom\":\"2026-04-01\"}";
        PayrollRuleCreateRequest request = objectMapper.readValue(payload, PayrollRuleCreateRequest.class);
        assertThat(request.name()).isEqualTo("FY2026-27");
        assertThat(request.config()).isEqualTo("{\"pf\":{\"enabled\":true}}");
        assertThat(request.effectiveFrom()).isEqualTo(LocalDate.of(2026, 4, 1));
    }

    @Test
    void createWithStringConfigPublishesNextVersionAndDeactivatesPrevious() {
        PayrollRule first = serviceCreate("v1", CONFIG_JSON);
        assertThat(first.getVersion()).isEqualTo(1);
        assertThat(first.getIsActive()).isTrue();
        assertThat(first.getConfig()).isEqualTo(CONFIG_JSON);

        PayrollRule second = serviceCreate("v2", "{\"esi\":{\"enabled\":false}}");
        assertThat(second.getVersion()).isEqualTo(2);
        assertThat(second.getIsActive()).isTrue();
        assertThat(store.get(0).getIsActive()).isFalse();
    }

    @Test
    void invalidJsonConfigStringRejectedWith400() {
        assertThatThrownBy(() -> service.createPayrollRule(TENANT, "hr@acme.test",
                new PayrollRuleCreateRequest("bad", "{not json", null)))
                .isInstanceOfSatisfying(BusinessException.class, error ->
                        assertThat(error.status()).isEqualTo(400));
        assertThat(store).isEmpty();
    }

    private PayrollRule serviceCreate(String name, String config) {
        PayrollRuleResponse created = service.createPayrollRule(TENANT, "hr@acme.test",
                new PayrollRuleCreateRequest(name, config, LocalDate.of(2026, 4, 1)));
        assertThat(created.config()).isEqualTo(config);
        return store.stream().filter(r -> r.getName().equals(name)).findFirst().orElseThrow();
    }
}
