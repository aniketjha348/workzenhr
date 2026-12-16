package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.modules.payroll.infrastructure.SalaryStructureRepository;
import com.workzenhr.modules.payroll.infrastructure.SalaryTemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Implementation of {@link SalaryStructureService} — port of the salary
 * structure writer.
 *
 * <p>Rules mirrored: one structure per employee per effective date (409 on a
 * duplicate), amounts cannot be negative, and {@code effectiveFrom} defaults
 * to today when omitted. Newest structure first on read. Employee existence is
 * an employees-module concern and is not imported here; the row is written
 * with the given employee id, as the TS service did with its FK.
 */
@Service
@Transactional(readOnly = true)
public class SalaryStructureServiceImpl implements SalaryStructureService {

    private final SalaryStructureRepository repository;
    private final SalaryTemplateRepository templateRepository;

    public SalaryStructureServiceImpl(SalaryStructureRepository repository,
                                      SalaryTemplateRepository templateRepository) {
        this.repository = repository;
        this.templateRepository = templateRepository;
    }

    @Override
    public List<SalaryStructureResponse> listSalaryStructures(String tenantId, String employeeId) {
        String tenant = PayrollMapper.tenant(tenantId);
        List<SalaryStructure> structures = employeeId == null || employeeId.isBlank()
                ? repository.findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(tenant)
                : repository.findByTenantIdAndEmployeeIdOrderByEffectiveFromDesc(tenant, employeeId);
        return structures.stream().map(PayrollMapper::structure).toList();
    }

    @Override
    @Transactional
    public SalaryStructureResponse createSalaryStructure(String tenantId, String actorEmail,
                                                         SalaryStructureCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employeeId = PayrollMapper.trimToNull(request.employeeId());
        if (employeeId == null) {
            throw PayrollMapper.invalid("Employee is required.");
        }
        LocalDate effectiveFrom = request.effectiveFrom() == null ? com.workzenhr.platform.tenant.TenantDates.today(tenant) : request.effectiveFrom();
        requireNonNegative(request.basicMonthly(), "Basic");
        requireNonNegative(request.hraMonthly(), "HRA");
        requireNonNegative(request.otherAllowancesMonthly(), "Other allowances");
        requireNonNegative(request.variablePayMonthly(), "Variable pay");
        requireNonNegative(request.ctcMonthly(), "CTC");
        if (request.divisorWorkingDays() != null
                && (request.divisorWorkingDays() < 1 || request.divisorWorkingDays() > 31)) {
            throw PayrollMapper.invalid("Divisor working days must be between 1 and 31.");
        }
        String templateId = PayrollMapper.trimToNull(request.templateId());
        if (templateId != null
                && templateRepository.findByTenantIdAndIdAndDeletedAtIsNull(tenant, templateId).isEmpty()) {
            throw PayrollMapper.invalid("Salary template does not exist for this company.");
        }

        boolean duplicate = repository.findByTenantIdAndEmployeeIdOrderByEffectiveFromDesc(tenant, employeeId)
                .stream()
                .anyMatch(existing -> effectiveFrom.equals(existing.getEffectiveFrom()));
        if (duplicate) {
            throw PayrollMapper.conflict("This employee already has a structure effective from that date.");
        }

        SalaryStructure structure = new SalaryStructure();
        structure.setTenantId(tenant);
        structure.setEmployeeId(employeeId);
        structure.setBasicMonthly(request.basicMonthly());
        structure.setHraMonthly(request.hraMonthly());
        structure.setOtherAllowancesMonthly(request.otherAllowancesMonthly());
        structure.setVariablePayMonthly(request.variablePayMonthly());
        structure.setEffectiveFrom(effectiveFrom);
        structure.setNote(PayrollMapper.trimToNull(request.note()));
        structure.setTemplateId(templateId);
        structure.setCtcMonthly(request.ctcMonthly());
        structure.setDivisorWorkingDays(request.divisorWorkingDays());
        structure.setCreatedAt(java.time.LocalDateTime.now());
        return PayrollMapper.structure(repository.save(structure));
    }

    private static void requireNonNegative(BigDecimal value, String label) {
        if (value != null && value.signum() < 0) {
            throw PayrollMapper.invalid(label + " cannot be negative.");
        }
    }
}
