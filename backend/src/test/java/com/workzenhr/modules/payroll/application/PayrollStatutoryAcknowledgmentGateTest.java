package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * V43 governance signal: which rule version counts as "signed off" for a run.
 *
 * <p>This is the decision the approval path delegates to, tested on a real
 * assembler so the resolution the service calls is the one under test. The
 * service-level wiring (gate only when the policy flag is on, 409 on refusal)
 * is covered by the existing approval tests, which run with the default
 * (policy off) — i.e. the unchanged behaviour is what those pin.
 */
class PayrollStatutoryAcknowledgmentGateTest {

    private static final String TENANT = "tenant-a";

    private final PayrollRuleRepository ruleRepository = mock(PayrollRuleRepository.class);

    private PayrollRunComputeAssembler assembler() {
        // Only the rule repository is consulted by the acknowledgment check;
        // every other collaborator is irrelevant to this decision.
        return new PayrollRunComputeAssembler(null, null, ruleRepository, null, null, null, null, null,
                null, null, null, null, null);
    }

    private static PayrollRule rule(int version, boolean acknowledged, LocalDate effectiveFrom) {
        PayrollRule rule = new PayrollRule();
        rule.setId("rule-" + version);
        rule.setTenantId(TENANT);
        rule.setVersion(version);
        rule.setIsActive(Boolean.TRUE);
        rule.setEffectiveFrom(effectiveFrom);
        if (acknowledged) {
            rule.setAcknowledgedByEmail("owner@acme.test");
            rule.setAcknowledgedAuthority("CA R. Mehta, FRN 123456");
            rule.setAcknowledgedAt(LocalDateTime.of(2026, 4, 2, 10, 0));
        }
        return rule;
    }

    @Test
    void acknowledgedRuleInForceCountsAsSignedOff() {
        assertThat(assembler().isStatutorilyAcknowledged(TENANT, rule(1, true, LocalDate.of(2026, 4, 1))))
                .isTrue();
    }

    @Test
    void unacknowledgedRuleInForceDoesNot() {
        assertThat(assembler().isStatutorilyAcknowledged(TENANT, rule(2, false, LocalDate.of(2026, 4, 1))))
                .isFalse();
    }

    /**
     * No pack in force for the period means the run computed on the shipped FY
     * presets; the tenant's most recent signed version is then the applicable
     * statement. A newer *unacknowledged* version must not erase that.
     */
    @Test
    void noRuleInForceFallsBackToAnAcknowledgedVersion() {
        when(ruleRepository.findByTenantIdOrderByVersionDesc(TENANT))
                .thenReturn(List.of(rule(2, false, LocalDate.of(2026, 4, 1)),
                        rule(1, true, LocalDate.of(2025, 4, 1))));

        assertThat(assembler().isStatutorilyAcknowledged(TENANT, null)).isTrue();
    }

    @Test
    void noRuleAndNoSignedVersionIsNotSignedOff() {
        when(ruleRepository.findByTenantIdOrderByVersionDesc(TENANT))
                .thenReturn(List.of(rule(1, false, LocalDate.of(2026, 4, 1))));

        assertThat(assembler().isStatutorilyAcknowledged(TENANT, null)).isFalse();
    }

    @Test
    void tenantWithNoRulesAtAllIsNotSignedOff() {
        when(ruleRepository.findByTenantIdOrderByVersionDesc(anyString())).thenReturn(List.of());

        assertThat(assembler().isStatutorilyAcknowledged(TENANT, null)).isFalse();
    }
}
