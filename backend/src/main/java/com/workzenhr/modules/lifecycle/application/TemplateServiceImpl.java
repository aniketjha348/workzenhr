package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.lifecycle.domain.HrTaskTemplate;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link TemplateService} — port of TS
 * {@code services/template.service.server.ts}.
 *
 * <p>Rules mirrored: tenant taken ONLY from the actor context; list = tenant
 * templates (soft-deleted excluded) ordered kind/category/title; create
 * applies TS defaults ({@code category HR, offsetDays 0, active true});
 * patch applies only non-null fields (a Java record cannot distinguish an
 * absent JSON field from explicit {@code null}, so {@code description} is
 * not cleared by a null patch value — documented limitation, same convention
 * as the leave module); delete is a soft delete ({@code deletedAt} stamped).
 *
 * <p>Duplicate guard: TS/Prisma has no {@code @@unique} on template titles,
 * but the wave brief requires a duplicate check, so creating (or renaming
 * to) a template with the same {@code kind + title} as an existing
 * non-deleted template in the same tenant is rejected with
 * {@link ErrorCodes#CONFLICT}. Tenant audit writes are cross-module
 * (auth/audit foundation) and deferred — not faked here.
 */
@Service
public class TemplateServiceImpl implements TemplateService {

    private final HrTaskTemplateRepository templateRepository;

    public TemplateServiceImpl(HrTaskTemplateRepository templateRepository) {
        this.templateRepository = templateRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public TemplateListResponseDto listTemplates(LifecycleActorContext ctx) {
        String tenantId = requireTenant(ctx);
        List<HrTaskTemplate> rows =
                templateRepository.findByTenantIdAndDeletedAtIsNullOrderByKindAscCategoryAscTitleAsc(tenantId);
        List<HrTaskTemplateDto> dtos = new ArrayList<>();
        if (rows != null) {
            for (HrTaskTemplate row : rows) {
                if (row != null) {
                    dtos.add(toDTO(row));
                }
            }
        }
        return new TemplateListResponseDto(dtos);
    }

    @Override
    @Transactional
    public TemplateResponseDto createTemplate(LifecycleActorContext ctx, TemplateCreateRequestDto body) {
        String tenantId = requireTenant(ctx);
        if (body == null || body.title() == null || body.title().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Template title is required.");
        }
        String kind = body.kind() != null && !body.kind().isBlank() ? body.kind() : "ONBOARDING";
        String title = body.title().trim();
        if (templateRepository
                .findFirstByTenantIdAndKindAndTitleAndDeletedAtIsNull(tenantId, kind, title)
                .isPresent()) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "A task template with this title already exists for this kind.");
        }

        HrTaskTemplate entity = new HrTaskTemplate();
        entity.setTenantId(tenantId);
        entity.setKind(kind);
        entity.setTitle(title);
        entity.setDescription(body.description());
        entity.setCategory(body.category() != null ? body.category() : "HR");
        entity.setOffsetDays(body.offsetDays() != null ? body.offsetDays() : 0);
        entity.setActive(body.active() != null ? body.active() : Boolean.TRUE);
        entity.setVersionNo(1);
        entity.setDepartmentId(body.departmentId());
        entity.setDesignationId(body.designationId());
        entity.setLocationId(body.locationId());
        entity.setEmploymentType(body.employmentType());
        entity.setMandatory(Boolean.TRUE.equals(body.mandatory()));
        entity.setRemindBeforeDays(body.remindBeforeDays());
        entity.setDependsOnTemplateId(body.dependsOnTemplateId());

        HrTaskTemplate saved = templateRepository.save(entity);
        return new TemplateResponseDto(toDTO(saved != null ? saved : entity));
    }

    @Override
    @Transactional
    public TemplateResponseDto patchTemplate(LifecycleActorContext ctx, String id, TemplatePatchRequestDto body) {
        String tenantId = requireTenant(ctx);
        HrTaskTemplate existing = findActive(id, tenantId);
        HrTaskTemplate before = snapshotOf(existing);
        if (body != null) {
            String newKind = body.kind() != null ? body.kind() : existing.getKind();
            String newTitle = body.title() != null ? body.title().trim() : existing.getTitle();
            boolean identityChanged =
                    (newKind != null && !newKind.equals(existing.getKind()))
                            || (newTitle != null && !newTitle.equals(existing.getTitle()));
            if (identityChanged) {
                var clash = templateRepository.findFirstByTenantIdAndKindAndTitleAndDeletedAtIsNull(
                        tenantId, newKind, newTitle);
                if (clash.isPresent() && !clash.get().getId().equals(existing.getId())) {
                    throw new BusinessException(ErrorCodes.CONFLICT, 409,
                            "A task template with this title already exists for this kind.");
                }
            }
            if (body.kind() != null) {
                existing.setKind(body.kind());
            }
            if (body.title() != null) {
                existing.setTitle(body.title().trim());
            }
            if (body.description() != null) {
                existing.setDescription(body.description());
            }
            if (body.category() != null) {
                existing.setCategory(body.category());
            }
            if (body.offsetDays() != null) {
                existing.setOffsetDays(body.offsetDays());
            }
            if (body.active() != null) {
                existing.setActive(body.active());
            }
            if (body.departmentId() != null) {
                existing.setDepartmentId(body.departmentId());
            }
            if (body.designationId() != null) {
                existing.setDesignationId(body.designationId());
            }
            if (body.locationId() != null) {
                existing.setLocationId(body.locationId());
            }
            if (body.employmentType() != null) {
                existing.setEmploymentType(body.employmentType());
            }
            if (body.mandatory() != null) {
                existing.setMandatory(body.mandatory());
            }
            if (body.remindBeforeDays() != null) {
                existing.setRemindBeforeDays(body.remindBeforeDays());
            }
            if (body.dependsOnTemplateId() != null) {
                existing.setDependsOnTemplateId(body.dependsOnTemplateId());
            }
            // Versioning: any substantive content change bumps versionNo; tasks
            // generated earlier keep the version/title snapshot frozen on them.
            // Toggling `active` alone does not bump.
            if (substantiveChange(before, existing)) {
                existing.setVersionNo((existing.getVersionNo() != null ? existing.getVersionNo() : 1) + 1);
            }
        }
        HrTaskTemplate saved = templateRepository.save(existing);
        return new TemplateResponseDto(toDTO(saved != null ? saved : existing));
    }

    @Override
    @Transactional
    public OkDto deleteTemplate(LifecycleActorContext ctx, String id) {
        String tenantId = requireTenant(ctx);
        HrTaskTemplate existing = findActive(id, tenantId);
        existing.setDeletedAt(Instant.now());
        templateRepository.save(existing);
        return new OkDto(true);
    }

    private HrTaskTemplate findActive(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Task template not found.");
        }
        return templateRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Task template not found."));
    }

    static String requireTenant(LifecycleActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return ctx.tenantId();
    }

    static HrTaskTemplateDto toDTO(HrTaskTemplate t) {
        return new HrTaskTemplateDto(
                t.getId(), t.getKind(), t.getTitle(), t.getDescription(),
                t.getCategory(), t.getOffsetDays(), t.getActive(), t.getVersionNo(),
                t.getDepartmentId(), t.getDesignationId(), t.getLocationId(), t.getEmploymentType(),
                t.getMandatory(), t.getRemindBeforeDays(), t.getDependsOnTemplateId());
    }

    /**
     * Scoping rule: a null scope dimension on the template matches anything;
     * a non-null dimension must equal the context value (a scoped template
     * never applies to an unknown/unscoped subject).
     */
    static boolean templateApplies(HrTaskTemplate t, String departmentId, String designationId,
                                   String locationId, String employmentType) {
        if (t == null) {
            return false;
        }
        return scopeMatches(t.getDepartmentId(), departmentId)
                && scopeMatches(t.getDesignationId(), designationId)
                && scopeMatches(t.getLocationId(), locationId)
                && scopeMatches(t.getEmploymentType(), employmentType);
    }

    private static boolean scopeMatches(String templateScope, String contextValue) {
        return templateScope == null || templateScope.equals(contextValue);
    }

    private static HrTaskTemplate snapshotOf(HrTaskTemplate t) {
        HrTaskTemplate copy = new HrTaskTemplate();
        copy.setKind(t.getKind());
        copy.setTitle(t.getTitle());
        copy.setDescription(t.getDescription());
        copy.setCategory(t.getCategory());
        copy.setOffsetDays(t.getOffsetDays());
        copy.setDepartmentId(t.getDepartmentId());
        copy.setDesignationId(t.getDesignationId());
        copy.setLocationId(t.getLocationId());
        copy.setEmploymentType(t.getEmploymentType());
        copy.setMandatory(t.getMandatory());
        copy.setRemindBeforeDays(t.getRemindBeforeDays());
        copy.setDependsOnTemplateId(t.getDependsOnTemplateId());
        return copy;
    }

    private static boolean substantiveChange(HrTaskTemplate before, HrTaskTemplate after) {
        return !eq(before.getKind(), after.getKind()) || !eq(before.getTitle(), after.getTitle())
                || !eq(before.getDescription(), after.getDescription())
                || !eq(before.getCategory(), after.getCategory())
                || !eq(before.getOffsetDays(), after.getOffsetDays())
                || !eq(before.getDepartmentId(), after.getDepartmentId())
                || !eq(before.getDesignationId(), after.getDesignationId())
                || !eq(before.getLocationId(), after.getLocationId())
                || !eq(before.getEmploymentType(), after.getEmploymentType())
                || !eq(before.getMandatory(), after.getMandatory())
                || !eq(before.getRemindBeforeDays(), after.getRemindBeforeDays())
                || !eq(before.getDependsOnTemplateId(), after.getDependsOnTemplateId());
    }

    private static boolean eq(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }
}
