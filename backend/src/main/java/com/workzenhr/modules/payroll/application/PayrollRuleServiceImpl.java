package com.workzenhr.modules.payroll.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.modules.payroll.domain.PayrollRule;
import com.workzenhr.modules.payroll.infrastructure.PayrollRuleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Implementation of {@link PayrollRuleService} — port of the payroll rule
 * version writer.
 *
 * <p>Rules mirrored: versions increase by one per tenant, the stored
 * {@code config} is the rule JSON exactly as supplied (the engine normalises
 * it at compute time via {@code PayrollEngineConfig.normalizeRuleConfig}), a
 * new rule becomes the active one and deactivates the previous active version,
 * and {@code effectiveFrom} defaults to today.
 *
 * <p>The config is only checked for being valid JSON here — mapping it onto
 * {@code PayrollRuleConfig} would fail for partial rule documents, which the
 * engine is designed to upgrade with its per-FY presets.
 */
@Service
@Transactional(readOnly = true)
public class PayrollRuleServiceImpl implements PayrollRuleService {

    private final PayrollRuleRepository repository;
    private final ObjectMapper objectMapper;

    public PayrollRuleServiceImpl(PayrollRuleRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<PayrollRuleResponse> listPayrollRules(String tenantId) {
        return repository.findByTenantIdOrderByVersionDesc(PayrollMapper.tenant(tenantId)).stream()
                .map(PayrollMapper::rule).toList();
    }

    @Override
    @Transactional
    public PayrollRuleResponse createPayrollRule(String tenantId, String actorEmail,
                                                 PayrollRuleCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String name = PayrollMapper.trimToNull(request.name());
        if (name == null) {
            throw PayrollMapper.invalid("Rule name is required.");
        }
        String config = PayrollMapper.trimToNull(request.config());
        if (config == null) {
            throw PayrollMapper.invalid("Rule config is required.");
        }
        try {
            objectMapper.readTree(config);
        } catch (Exception ex) {
            throw PayrollMapper.invalid("Rule config must be valid JSON.");
        }

        List<PayrollRule> existing = repository.findByTenantIdOrderByVersionDesc(tenant);
        int version = existing.stream().mapToInt(rule -> rule.getVersion() == null ? 0 : rule.getVersion())
                .max().orElse(0) + 1;
        for (PayrollRule rule : existing) {
            if (Boolean.TRUE.equals(rule.getIsActive())) {
                rule.setIsActive(false);
                repository.save(rule);
            }
        }

        PayrollRule rule = new PayrollRule();
        rule.setTenantId(tenant);
        rule.setVersion(version);
        rule.setName(name);
        rule.setConfig(config);
        rule.setEffectiveFrom(request.effectiveFrom() == null ? com.workzenhr.platform.tenant.TenantDates.today(tenant) : request.effectiveFrom());
        rule.setIsActive(Boolean.TRUE);
        return PayrollMapper.rule(repository.save(rule));
    }

    @Override
    @Transactional
    public PayrollRuleResponse acknowledgePayrollRule(String tenantId, String actorEmail, String actorRole,
                                                      Integer version, PayrollRuleAcknowledgeRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String role = PayrollMapper.trimToNull(actorRole);
        if (role == null || !"OWNER".equalsIgnoreCase(role)) {
            throw PayrollMapper.forbidden(
                    "Only the workspace owner can record statutory sign-off for payroll rules.");
        }
        PayrollRule rule = repository.findByTenantIdAndVersion(tenant, version)
                .orElseThrow(() -> PayrollMapper.notFound("Payroll rule version " + version));
        if (rule.isStatutorilyAcknowledged()) {
            // Immutable history (master §2.4): a different sign-off belongs on
            // a new version, so an auditor can see exactly what each version
            // was signed for. Re-sending the same acknowledgment is a no-op.
            throw PayrollMapper.conflict("Rule version " + version + " is already acknowledged; "
                    + "publish a new version to record a different sign-off.");
        }
        String authority = PayrollMapper.trimToNull(request == null ? null : request.authority());
        if (authority == null) {
            throw PayrollMapper.invalid(
                    "The signing authority is required (e.g. your CA / tax consultant or their FRN).");
        }
        String signer = PayrollMapper.trimToNull(actorEmail);
        if (signer == null) {
            throw PayrollMapper.invalid("The signing user's email is required.");
        }
        rule.setAcknowledgedByEmail(signer);
        rule.setAcknowledgedAt(java.time.LocalDateTime.now());
        rule.setAcknowledgedAuthority(authority);
        rule.setAcknowledgedRuleRef(PayrollMapper.trimToNull(request == null ? null : request.reference()));
        return PayrollMapper.rule(repository.save(rule));
    }
}
