package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.modules.lifecycle.domain.ExitFlowConfig;
import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import com.workzenhr.modules.lifecycle.domain.HrTask;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskRepository;
import com.workzenhr.modules.lifecycle.infrastructure.HrTaskTemplateRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * EXIT checklist seeding + task queries, extracted from {@code ExitServiceImpl}
 * (mechanical move, no behaviour change): clearance-step parsing (no-library
 * JSON-array convention), EXIT task seeding from a flow config, legacy template
 * seeding with version/mandatory/reminder/dependency snapshots, per-exit task
 * counts and checklist soft-delete. Plain helper (not a Spring bean, no
 * transaction demarcation of its own): repository saves join the caller's
 * transaction (the facade's {@code @Transactional} method).
 *
 * <p>Also hosts the flat-JSON field extractors shared with
 * {@link SettlementCalculator}'s settlement parser (same no-library
 * convention), and the date helpers used for task due dates.</p>
 */
final class ExitFlowSeeder {

    private final HrTaskRepository taskRepository;
    private final HrTaskTemplateRepository templateRepository;

    ExitFlowSeeder(HrTaskRepository taskRepository, HrTaskTemplateRepository templateRepository) {
        this.taskRepository = taskRepository;
        this.templateRepository = templateRepository;
    }

    /** Seed EXIT clearance tasks from the flow's clearance steps (due = LWD + offsetDays). */
    int seedFlowTasks(String tenantId, ExitRecord record, ExitFlowConfig flow, String lastWorkingDate) {
        int count = 0;
        for (ExitServiceImpl.FlowStep step : parseClearanceSteps(flow.getClearanceSteps())) {
            HrTask task = new HrTask();
            task.setTenantId(tenantId);
            task.setEmployeeId(record.getEmployeeId());
            task.setExitRecordId(record.getId());
            task.setKind("EXIT");
            task.setTitle(step.title());
            task.setDescription(step.description());
            task.setCategory(step.category() != null && !step.category().isBlank() ? step.category() : "HR");
            task.setAssigneeEmail(step.assigneeEmail());
            task.setMandatory(Boolean.TRUE.equals(step.mandatory()));
            task.setRemindBeforeDays(step.remindBeforeDays());
            task.setDueDate(addDays(lastWorkingDate, step.offsetDays() != null ? step.offsetDays() : 0));
            taskRepository.save(task);
            count++;
        }
        return count;
    }

    /** Seed EXIT tasks from active templates (snapshot version/mandatory/reminder; dependencies resolved). */
    int seedTemplateTasks(String tenantId, ExitRecord record, String lastWorkingDate) {
        int count = 0;
        var templates = templateRepository
                .findByTenantIdAndKindAndActiveTrueAndDeletedAtIsNullOrderByOffsetDaysAsc(tenantId, "EXIT");
        if (templates == null) {
            return 0;
        }
        Map<String, String> taskIdByTemplateId = new HashMap<>();
        for (var template : templates) {
            if (template == null) {
                continue;
            }
            HrTask task = new HrTask();
            task.setTenantId(tenantId);
            task.setEmployeeId(record.getEmployeeId());
            task.setExitRecordId(record.getId());
            task.setKind("EXIT");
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
            task.setDueDate(addDays(lastWorkingDate,
                    template.getOffsetDays() != null ? template.getOffsetDays() : 0));
            HrTask savedTask = taskRepository.save(task);
            String savedId = savedTask != null && savedTask.getId() != null ? savedTask.getId() : task.getId();
            if (savedId != null && template.getId() != null) {
                taskIdByTemplateId.put(template.getId(), savedId);
            }
            count++;
        }
        return count;
    }

    /** Soft-delete an exit's checklist tasks (rows stay for audit). */
    void softDeleteChecklist(String tenantId, String exitId) {
        List<HrTask> tasks = taskRepository
                .findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, exitId);
        if (tasks != null) {
            for (HrTask task : tasks) {
                if (task != null && "EXIT".equals(task.getKind())) {
                    task.setDeletedAt(Instant.now());
                    taskRepository.save(task);
                }
            }
        }
    }

    Map<String, int[]> countTasksForRecords(String tenantId, List<ExitRecord> records) {
        List<String> ids = new ArrayList<>();
        if (records != null) {
            for (ExitRecord record : records) {
                if (record != null && record.getId() != null) {
                    ids.add(record.getId());
                }
            }
        }
        return countTasksByExit(tenantId, ids);
    }

    Map<String, int[]> countTasksByExit(String tenantId, List<String> exitIds) {
        Map<String, int[]> counts = new HashMap<>();
        if (exitIds == null || exitIds.isEmpty()) {
            return counts;
        }
        List<HrTask> tasks = taskRepository.findByTenantIdAndExitRecordIdInAndDeletedAtIsNull(tenantId, exitIds);
        if (tasks != null) {
            for (HrTask task : tasks) {
                if (task == null || task.getExitRecordId() == null) {
                    continue;
                }
                int[] c = counts.computeIfAbsent(task.getExitRecordId(), k -> new int[] {0, 0});
                c[0]++;
                if ("DONE".equals(task.getStatus())) {
                    c[1]++;
                }
            }
        }
        return counts;
    }

    int[] countForExit(String tenantId, String exitId) {
        if (exitId == null) {
            return new int[] {0, 0};
        }
        List<HrTask> tasks = taskRepository
                .findByTenantIdAndExitRecordIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, exitId);
        int done = 0;
        int total = tasks != null ? tasks.size() : 0;
        if (tasks != null) {
            for (HrTask task : tasks) {
                if (task != null && "DONE".equals(task.getStatus())) {
                    done++;
                }
            }
        }
        return new int[] {total, done};
    }

    /** Year/month of an ISO date, or null when unparsable. */
    static Integer[] yearMonth(String dateStr) {
        if (dateStr == null || dateStr.isBlank()) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(dateStr.trim());
            return new Integer[] {date.getYear(), date.getMonthValue()};
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    static String addDays(String dateStr, int days) {
        if (dateStr == null) {
            return null;
        }
        try {
            return LocalDate.parse(dateStr).plusDays(days).toString();
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    /**
     * Minimal JSON-array step parser (same no-library convention as the
     * settlement parser): extracts top-level {@code {...}} objects respecting
     * strings/escapes; objects without a title are skipped; {@code mandatory}
     * defaults to true for clearance steps when absent. Capped at 100 steps.
     */
    static List<ExitServiceImpl.FlowStep> parseClearanceSteps(String json) {
        List<ExitServiceImpl.FlowStep> steps = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return steps;
        }
        int depth = 0;
        int start = -1;
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{') {
                if (depth == 0) {
                    start = i;
                }
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0 && start >= 0) {
                    String segment = json.substring(start, i + 1);
                    String title = stringField(segment, "title");
                    if (title != null && !title.isBlank()) {
                        Boolean mandatory = boolField(segment, "mandatory");
                        steps.add(new ExitServiceImpl.FlowStep(
                                title,
                                stringField(segment, "category"),
                                stringField(segment, "description"),
                                intField(segment, "offsetDays"),
                                stringField(segment, "assigneeEmail"),
                                mandatory != null ? mandatory : Boolean.TRUE,
                                intField(segment, "remindBeforeDays")));
                    }
                    start = -1;
                    if (steps.size() >= 100) {
                        break;
                    }
                }
            }
        }
        return steps;
    }

    // ------------------------------------------------------------------
    // Flat JSON field extraction (no-library convention; stringField is
    // shared with SettlementCalculator's settlement parser).
    // ------------------------------------------------------------------

    /** String field of a flat JSON object segment (null when absent); escapes resolved. */
    static String stringField(String json, String field) {
        if (json == null) {
            return null;
        }
        Matcher matcher = Pattern.compile(
                "\"" + Pattern.quote(field) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        if (!matcher.find()) {
            return null;
        }
        return unescapeJson(matcher.group(1));
    }

    private static Integer intField(String json, String field) {
        if (json == null) {
            return null;
        }
        Matcher matcher = Pattern.compile(
                "\"" + Pattern.quote(field) + "\"\\s*:\\s*(-?\\d+)").matcher(json);
        if (!matcher.find()) {
            return null;
        }
        try {
            return Integer.valueOf(matcher.group(1));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Boolean boolField(String json, String field) {
        if (json == null) {
            return null;
        }
        Matcher matcher = Pattern.compile(
                "\"" + Pattern.quote(field) + "\"\\s*:\\s*(true|false)").matcher(json);
        if (!matcher.find()) {
            return null;
        }
        return Boolean.valueOf(matcher.group(1));
    }

    private static String unescapeJson(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(++i);
                switch (next) {
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case 'u' -> {
                        if (i + 4 < raw.length()) {
                            try {
                                out.append((char) Integer.parseInt(raw.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException ex) {
                                out.append('u');
                            }
                        } else {
                            out.append('u');
                        }
                    }
                    default -> out.append(next);
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
