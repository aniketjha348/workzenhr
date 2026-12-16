package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.domain.HrTaskTemplate;
import com.workzenhr.modules.lifecycle.domain.PreboardingRecord;
import com.workzenhr.platform.tenant.PreboardingHirePort;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Conversion decisions for {@link PreboardingServiceImpl} (plain helper, no
 * persistence): the verify/convert gates, the hire notice handed to
 * {@link PreboardingHirePort}, and the scoped ONBOARDING seeding plan. The
 * facade performs every repository write (record save, then per-task saves
 * in template order via {@link OnboardingSeedPlan}).
 */
final class PreboardingConvertSupport {

    PreboardingConvertSupport() {
    }

    void assertSubmittedForVerify(PreboardingRecord record) {
        if (!"SUBMITTED".equals(record.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only a SUBMITTED record can be verified (current status: " + record.getStatus() + ").");
        }
    }

    void assertNoOpenReviews(long open, String action) {
        if (open > 0) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Cannot " + action + ": " + open + " field review(s) are still OPEN.");
        }
    }

    void assertCandidateIdentityPresent(PreboardingRecord record) {
        if (isBlank(record.getFirstName()) || isBlank(record.getEmail())) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "Cannot verify: candidate first name and email are required.");
        }
    }

    void assertVerifiedForConvert(PreboardingRecord record) {
        if (!"VERIFIED".equals(record.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only a VERIFIED record can be converted (current status: " + record.getStatus() + ").");
        }
    }

    PreboardingHirePort.PreboardingHireNotice toHireNotice(PreboardingRecord r) {
        return new PreboardingHirePort.PreboardingHireNotice(
                r.getTenantId(), r.getCandidateRef(), r.getFirstName(), r.getLastName(), r.getEmail(),
                r.getPhone(), r.getDateOfBirth(), r.getGender(), r.getAddress(), r.getCity(), r.getState(),
                r.getCountry(), r.getPincode(), r.getEmergencyContactName(), r.getEmergencyContactPhone(),
                r.getDepartmentId(), r.getDesignationId(), r.getManagerId(), r.getLocationId(),
                r.getEmploymentType(), r.getJoiningDate(), r.getSalaryMonthly(), r.getBankName(),
                r.getBankAccountNumber(), r.getIfscCode(), r.getPan(), r.getUan(), r.getEsiNumber(),
                r.getPfNumber());
    }

    OnboardingSeedPlan newSeedPlan(String tenantId, PreboardingRecord record,
                                   List<HrTaskTemplate> templates) {
        return new OnboardingSeedPlan(tenantId, record, templates);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** One seeding step: the scoped template and the snapshot task built from it. */
    record PlannedSeedTask(HrTaskTemplate template, HrTask task) {
    }

    /**
     * Stateful scoped-template walk: builds the next applicable snapshot
     * task on demand (dependency links resolve against tasks the facade has
     * already saved and registered), preserving the original save order.
     */
    static final class OnboardingSeedPlan {

        private final String tenantId;
        private final PreboardingRecord record;
        private final Iterator<HrTaskTemplate> templates;
        private final String anchor;
        private final Map<String, String> taskIdByTemplateId = new HashMap<>();

        OnboardingSeedPlan(String tenantId, PreboardingRecord record, List<HrTaskTemplate> templates) {
            this.tenantId = tenantId;
            this.record = record;
            this.templates = templates.iterator();
            this.anchor = !isBlank(record.getJoiningDate()) ? record.getJoiningDate()
                    : com.workzenhr.platform.tenant.TenantDates.today(tenantId).toString();
        }

        /** Next applicable ONBOARDING task, or {@code null} when the walk is done. */
        PlannedSeedTask nextTask() {
            while (templates.hasNext()) {
                HrTaskTemplate template = templates.next();
                if (template == null || !TemplateServiceImpl.templateApplies(template,
                        record.getDepartmentId(), record.getDesignationId(), record.getLocationId(),
                        record.getEmploymentType())) {
                    continue;
                }
                return new PlannedSeedTask(template, buildTask(template));
            }
            return null;
        }

        void registerSaved(PlannedSeedTask planned, HrTask saved) {
            String savedId = saved != null && saved.getId() != null ? saved.getId() : planned.task().getId();
            if (savedId != null && planned.template().getId() != null) {
                taskIdByTemplateId.put(planned.template().getId(), savedId);
            }
        }

        private HrTask buildTask(HrTaskTemplate template) {
            HrTask task = new HrTask();
            task.setTenantId(tenantId);
            task.setEmployeeId(record.getLinkedEmployeeId());
            task.setKind("ONBOARDING");
            task.setTemplateId(template.getId());
            task.setTemplateVersionNo(template.getVersionNo());
            task.setTitle(template.getTitle());
            task.setDescription(template.getDescription());
            task.setCategory(template.getCategory() != null ? template.getCategory() : "HR");
            task.setMandatory(Boolean.TRUE.equals(template.getMandatory()));
            task.setRemindBeforeDays(template.getRemindBeforeDays());
            if (template.getDependsOnTemplateId() != null) {
                task.setDependsOnTaskId(taskIdByTemplateId.get(template.getDependsOnTemplateId()));
            }
            task.setDueDate(ExitServiceImpl.addDays(anchor,
                    template.getOffsetDays() != null ? template.getOffsetDays() : 0));
            return task;
        }
    }
}
