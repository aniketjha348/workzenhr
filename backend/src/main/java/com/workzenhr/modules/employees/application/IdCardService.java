package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.IdCardIssuance;
import com.workzenhr.modules.employees.domain.IdCardTemplate;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.modules.employees.infrastructure.IdCardIssuanceRepository;
import com.workzenhr.modules.employees.infrastructure.IdCardTemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class IdCardService {

    private final IdCardTemplateRepository templateRepo;
    private final IdCardIssuanceRepository issuanceRepo;
    private final EmployeeRepository employeeRepo;
    private final DepartmentRepository departmentRepo;
    private final DesignationRepository designationRepo;

    public IdCardService(IdCardTemplateRepository templateRepo,
                         IdCardIssuanceRepository issuanceRepo,
                         EmployeeRepository employeeRepo,
                         DepartmentRepository departmentRepo,
                         DesignationRepository designationRepo) {
        this.templateRepo = templateRepo;
        this.issuanceRepo = issuanceRepo;
        this.employeeRepo = employeeRepo;
        this.departmentRepo = departmentRepo;
        this.designationRepo = designationRepo;
    }

    @Transactional(readOnly = true)
    public List<IdCardDtos.TemplateDto> listTemplates(EmployeeActorContext ctx) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        return templateRepo.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(IdCardService::toTemplateDto)
                .toList();
    }

    @Transactional
    public IdCardDtos.TemplateDto createTemplate(EmployeeActorContext ctx, IdCardDtos.CreateTemplateRequest req) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Instant now = Instant.now();
        boolean makeDefault = Boolean.TRUE.equals(req.isDefault());
        if (makeDefault) {
            templateRepo.findByTenantIdOrderByCreatedAtDesc(tenantId).forEach(existing -> {
                if (existing.isDefault()) {
                    existing.setDefault(false);
                    existing.setUpdatedAt(now);
                    templateRepo.save(existing);
                }
            });
        }
        IdCardTemplate tpl = new IdCardTemplate();
        tpl.setTenantId(tenantId);
        tpl.setName(req.name().trim());
        tpl.setSubtitle(EmployeeMappingSupport.blankToNull(req.subtitle()));
        String color = EmployeeMappingSupport.blankToNull(req.accentColor());
        tpl.setAccentColor(color != null && color.matches("^#[0-9a-fA-F]{6}$") ? color : "#2563EB");
        tpl.setValidityMonths(req.validityMonths() == null ? 24 : req.validityMonths());
        tpl.setShowDepartment(req.showDepartment() == null || req.showDepartment());
        tpl.setShowDesignation(req.showDesignation() == null || req.showDesignation());
        tpl.setShowBloodGroup(Boolean.TRUE.equals(req.showBloodGroup()));
        tpl.setShowPhone(req.showPhone() == null || req.showPhone());
        tpl.setDefault(makeDefault || templateRepo.findByTenantIdOrderByCreatedAtDesc(tenantId).isEmpty());
        tpl.setCreatedAt(now);
        tpl.setUpdatedAt(now);
        return toTemplateDto(templateRepo.save(tpl));
    }

    @Transactional
    public void deleteTemplate(EmployeeActorContext ctx, String templateId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        IdCardTemplate tpl = templateRepo.findByIdAndTenantId(templateId, tenantId)
                .orElseThrow(() -> new BusinessException("Template not found.", 404, "NOT_FOUND"));
        templateRepo.delete(tpl);
    }

    @Transactional(readOnly = true)
    public List<IdCardDtos.IssuanceDto> listIssuances(EmployeeActorContext ctx) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        return hydrateIssuances(tenantId, issuanceRepo.findByTenantIdOrderByIssuedAtDesc(tenantId));
    }

    @Transactional(readOnly = true)
    public List<IdCardDtos.IssuanceDto> listMyCards(EmployeeActorContext ctx) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            return List.of();
        }
        return hydrateIssuances(tenantId,
                issuanceRepo.findByTenantIdAndEmployeeIdOrderByIssuedAtDesc(tenantId, ctx.employeeId()));
    }

    @Transactional
    public IdCardDtos.IssuanceDto issue(EmployeeActorContext ctx, IdCardDtos.IssueCardRequest req) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee emp = employeeRepo.findByIdAndTenantIdAndDeletedAtIsNull(req.employeeId().trim(), tenantId)
                .orElseThrow(() -> new BusinessException("Employee not found.", 404, "NOT_FOUND"));

        IdCardTemplate tpl = null;
        if (req.templateId() != null && !req.templateId().isBlank()) {
            tpl = templateRepo.findByIdAndTenantId(req.templateId().trim(), tenantId)
                    .orElseThrow(() -> new BusinessException("Template not found.", 404, "NOT_FOUND"));
        } else {
            tpl = templateRepo.findFirstByTenantIdAndIsDefaultTrue(tenantId).orElse(null);
        }

        Instant now = Instant.now();
        int months = tpl != null ? tpl.getValidityMonths() : 24;
        Instant expires = ZonedDateTime.ofInstant(now, ZoneOffset.UTC).plusMonths(months).toInstant();
        long seq = issuanceRepo.countByTenantId(tenantId) + 1;
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String cardNumber = String.format("ID-%04d-%s", seq, suffix);

        IdCardIssuance card = new IdCardIssuance();
        card.setTenantId(tenantId);
        card.setEmployeeId(emp.getId());
        card.setTemplateId(tpl != null ? tpl.getId() : null);
        card.setCardNumber(cardNumber);
        card.setBarcodeValue("WZ-" + emp.getEmployeeCode() + "-" + suffix);
        card.setStatus("ISSUED");
        card.setIssuedAt(now);
        card.setExpiresAt(expires);
        card.setIssuedBy(ctx.actorEmail());

        IdCardIssuance saved = issuanceRepo.save(card);
        return hydrateIssuances(tenantId, List.of(saved)).get(0);
    }

    @Transactional
    public IdCardDtos.IssuanceDto revoke(EmployeeActorContext ctx, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        IdCardIssuance card = issuanceRepo.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new BusinessException("ID card not found.", 404, "NOT_FOUND"));
        if (!"REVOKED".equals(card.getStatus())) {
            card.setStatus("REVOKED");
            card.setRevokedAt(Instant.now());
            issuanceRepo.save(card);
        }
        return hydrateIssuances(tenantId, List.of(card)).get(0);
    }

    private List<IdCardDtos.IssuanceDto> hydrateIssuances(String tenantId, List<IdCardIssuance> cards) {
        if (cards.isEmpty()) {
            return List.of();
        }
        Map<String, Employee> employees = new HashMap<>();
        for (Employee e : employeeRepo.findByIdInAndTenantIdAndDeletedAtIsNull(
                cards.stream().map(IdCardIssuance::getEmployeeId).distinct().toList(), tenantId)) {
            employees.put(e.getId(), e);
        }
        Map<String, Department> depts = new HashMap<>();
        for (Department d : departmentRepo.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId)) {
            depts.put(d.getId(), d);
        }
        Map<String, Designation> desigs = new HashMap<>();
        for (Designation d : designationRepo.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(tenantId)) {
            desigs.put(d.getId(), d);
        }
        Map<String, IdCardTemplate> templates = new HashMap<>();
        for (IdCardTemplate t : templateRepo.findByTenantIdOrderByCreatedAtDesc(tenantId)) {
            templates.put(t.getId(), t);
        }
        return cards.stream().map(c -> {
            Employee e = employees.get(c.getEmployeeId());
            IdCardTemplate t = c.getTemplateId() != null ? templates.get(c.getTemplateId()) : null;
            String avatarUrl = (e != null && e.getAvatarKey() != null && !e.getAvatarKey().isBlank())
                    ? "/api/v1/tenant/employees/" + e.getId() + "/avatar"
                        + (e.getAvatarUpdatedAt() != null ? "?v=" + e.getAvatarUpdatedAt().toEpochMilli() : "")
                    : null;
            return new IdCardDtos.IssuanceDto(
                    c.getId(),
                    c.getEmployeeId(),
                    e != null ? e.getEmployeeCode() : "—",
                    e != null ? EmployeeMappingSupport.fullName(e) : "Removed employee",
                    e != null && e.getDepartmentId() != null && depts.get(e.getDepartmentId()) != null
                            ? depts.get(e.getDepartmentId()).getName() : null,
                    e != null && e.getDesignationId() != null && desigs.get(e.getDesignationId()) != null
                            ? desigs.get(e.getDesignationId()).getTitle() : null,
                    e != null ? e.getPhone() : null,
                    avatarUrl,
                    c.getTemplateId(),
                    t != null ? t.getName() : "Standard",
                    t != null ? t.getAccentColor() : "#2563EB",
                    t != null ? t.getSubtitle() : null,
                    c.getCardNumber(),
                    c.getBarcodeValue(),
                    c.getStatus(),
                    c.getIssuedAt() != null ? c.getIssuedAt().toString() : null,
                    c.getExpiresAt() != null ? c.getExpiresAt().toString() : null,
                    c.getRevokedAt() != null ? c.getRevokedAt().toString() : null);
        }).toList();
    }

    private static IdCardDtos.TemplateDto toTemplateDto(IdCardTemplate t) {
        return new IdCardDtos.TemplateDto(
                t.getId(),
                t.getName(),
                t.getSubtitle(),
                t.getAccentColor(),
                t.getValidityMonths(),
                t.isShowDepartment(),
                t.isShowDesignation(),
                t.isShowBloodGroup(),
                t.isShowPhone(),
                t.isDefault(),
                t.getCreatedAt() != null ? t.getCreatedAt().toString() : null);
    }
}
