package com.workzenhr.modules.billing.application;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Module catalog — static data port of TS
 * {@code services/module-catalog.ts} ({@code MODULE_CATALOG} and helpers).
 * The catalog is code (21 keys); which modules a plan includes is data
 * ({@code Plan.modules}).
 *
 * <p>Source citations: {@code MODULE_CATALOG} verbatim below;
 * {@code ALWAYS_ON_MODULES} = entries without a feature flag;
 * {@code LEGACY_FEATURE_MODULES} = entries with one;
 * {@code legacyFeatureModulesForPlan("starter") = [attendance, leave]},
 * every other plan (including unknown/null) keeps the full legacy set —
 * never silently lose a customer's modules.
 */
@Service
public class ModuleCatalogServiceImpl implements ModuleCatalogService {

    /** Verbatim port of TS {@code MODULE_CATALOG} (module-catalog.ts). */
    private static final List<ModuleDefinitionDTO> CATALOG = List.of(
            new ModuleDefinitionDTO("dashboard", "Dashboard",
                    "Workforce KPIs, trends and quick actions.", "Overview", null, "LayoutDashboard"),
            new ModuleDefinitionDTO("ess", "My Workspace",
                    "Employee self-service: attendance, leave, payslips and announcements.", "Overview", null, "UserRound"),
            new ModuleDefinitionDTO("employees", "Employees",
                    "Employee directory, profiles, documents and lifecycle records.", "People", null, "Users"),
            new ModuleDefinitionDTO("lifecycle", "Onboarding & Exit",
                    "Onboarding checklists, probation, exits and full & final settlement.", "People", null, "ClipboardCheck"),
            new ModuleDefinitionDTO("organization", "Organization",
                    "Departments, designations, teams, locations and org chart.", "People", null, "Network"),
            new ModuleDefinitionDTO("attendance", "Attendance",
                    "Check-in/out, shifts, holidays, corrections and registers.", "Time", "attendance", "Clock"),
            new ModuleDefinitionDTO("leave", "Leave",
                    "Leave types, balances, requests and approval chains.", "Time", "leave", "CalendarDays"),
            new ModuleDefinitionDTO("payroll", "Payroll",
                    "Salary structures, payroll runs, payslips and statutory rules.", "Finance", "payroll", "Wallet"),
            new ModuleDefinitionDTO("expenses", "Expenses",
                    "Expense claims, approvals and reimbursement tracking.", "Finance", null, "Receipt"),
            new ModuleDefinitionDTO("recruitment", "Recruitment",
                    "Job openings, candidate pipeline, interviews and analytics.", "Talent", "recruitment", "UserPlus"),
            new ModuleDefinitionDTO("performance", "Performance",
                    "Review cycles, ratings, goals and acknowledgements.", "Talent", "performance", "Target"),
            new ModuleDefinitionDTO("announcements", "Announcements",
                    "Company announcements with pinning and acknowledgements.", "Workplace", null, "Megaphone"),
            new ModuleDefinitionDTO("documents", "Documents",
                    "Secure employee documents, visibility levels and access logs.", "Workplace", "documents", "FolderLock"),
            new ModuleDefinitionDTO("assets", "Assets",
                    "Asset register, allocation, returns and history.", "Workplace", null, "Laptop"),
            new ModuleDefinitionDTO("letters", "Letters",
                    "HR letter templates, requests and issuance.", "Workplace", null, "FileText"),
            new ModuleDefinitionDTO("helpdesk", "Helpdesk",
                    "Employee support tickets and resolution workflow.", "Workplace", null, "LifeBuoy"),
            new ModuleDefinitionDTO("polls", "Polls",
                    "Engagement polls with live results.", "Workplace", null, "Vote"),
            new ModuleDefinitionDTO("surveys", "Surveys & eNPS",
                    "Structured engagement surveys with anonymity thresholds and aggregate results.", "Workplace", null, "ClipboardList"),
            new ModuleDefinitionDTO("notifications", "Notifications",
                    "In-app notification inbox and per-kind preferences.", "Workplace", null, "Bell"),
            new ModuleDefinitionDTO("approvals", "Approvals",
                    "Multi-level approval workflows and the approver inbox.", "Configure", null, "ListChecks"),
            new ModuleDefinitionDTO("reports", "Reports",
                    "Headcount, attendance, leave, payroll, attrition and hiring reports.", "Insights", "reports", "BarChart3"),
            new ModuleDefinitionDTO("settings", "Settings",
                    "Organization profile, statutory identity, roles and audit log.", "Configure", null, "Settings"));

    private static final Map<String, ModuleDefinitionDTO> BY_KEY = indexCatalog();

    private static Map<String, ModuleDefinitionDTO> indexCatalog() {
        Map<String, ModuleDefinitionDTO> map = new java.util.LinkedHashMap<>();
        for (ModuleDefinitionDTO module : CATALOG) {
            map.put(module.key(), module);
        }
        return Map.copyOf(map);
    }

    @Override
    public List<ModuleDefinitionDTO> listModules() {
        return CATALOG;
    }

    @Override
    public Optional<ModuleDefinitionDTO> getModule(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_KEY.get(key));
    }

    @Override
    public List<String> alwaysOnModules() {
        List<String> result = new ArrayList<>();
        for (ModuleDefinitionDTO module : CATALOG) {
            if (module.featureFlag() == null) {
                result.add(module.key());
            }
        }
        return List.copyOf(result);
    }

    @Override
    public List<String> legacyFeatureModules() {
        List<String> result = new ArrayList<>();
        for (ModuleDefinitionDTO module : CATALOG) {
            if (module.featureFlag() != null) {
                result.add(module.key());
            }
        }
        return List.copyOf(result);
    }

    @Override
    public List<String> legacyFeatureModulesForPlan(String planKey) {
        if ("starter".equals(planKey)) {
            return List.of("attendance", "leave");
        }
        // Unknown plans keep full access: never silently lose modules (TS).
        return legacyFeatureModules();
    }

    @Override
    public List<String> modulesForPlanKey(String planKey) {
        List<String> result = new ArrayList<>(alwaysOnModules());
        result.addAll(legacyFeatureModulesForPlan(planKey));
        return List.copyOf(result);
    }

    @Override
    public ValidateModuleKeysResultDTO validateModuleKeys(List<String> keys) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> valid = new ArrayList<>();
        List<String> invalid = new ArrayList<>();
        List<String> duplicates = new ArrayList<>();
        if (keys != null) {
            for (String key : keys) {
                if (key == null || !BY_KEY.containsKey(key)) {
                    invalid.add(key);
                } else if (seen.contains(key)) {
                    duplicates.add(key);
                } else {
                    seen.add(key);
                    valid.add(key);
                }
            }
        }
        return new ValidateModuleKeysResultDTO(
                List.copyOf(valid), List.copyOf(invalid), List.copyOf(duplicates));
    }

    @Override
    public ParsePlanModulesResultDTO parsePlanModules(String value) {
        if (value == null) {
            return new ParsePlanModulesResultDTO(false, List.of(), List.of());
        }
        List<String> parsed = BillingJson.parseStringArrayStrict(value);
        if (parsed == null) {
            return new ParsePlanModulesResultDTO(false, List.of(), List.of());
        }
        ValidateModuleKeysResultDTO validated = validateModuleKeys(parsed);
        return new ParsePlanModulesResultDTO(true, validated.valid(), validated.invalid());
    }

    @Override
    public Optional<String> gatedModuleFromPath(String pathname) {
        if (pathname == null || pathname.isBlank()) {
            return Optional.empty();
        }
        String[] segments = pathname.split("/");
        int tenantIdx = -1;
        // Mirror TS: split("/").filter(Boolean), then indexOf("tenant").
        List<String> parts = new ArrayList<>();
        for (String segment : segments) {
            if (!segment.isEmpty()) {
                parts.add(segment);
            }
        }
        for (int i = 0; i < parts.size(); i++) {
            if ("tenant".equals(parts.get(i))) {
                tenantIdx = i;
                break;
            }
        }
        if (tenantIdx < 0) {
            return Optional.empty();
        }
        String seg = tenantIdx + 1 < parts.size() ? parts.get(tenantIdx + 1) : "";
        return legacyFeatureModules().contains(seg) ? Optional.of(seg) : Optional.empty();
    }

    @Override
    public List<String> resolveEntitledModules(String snapshotModules, String planModules, String planKey) {
        ParsePlanModulesResultDTO snapshot = parsePlanModules(snapshotModules);
        if (snapshot.initialized()) {
            return unionAlwaysOn(snapshot.modules());
        }
        ParsePlanModulesResultDTO plan = parsePlanModules(planModules);
        if (plan.initialized()) {
            return unionAlwaysOn(plan.modules());
        }
        return modulesForPlanKey(planKey);
    }

    private List<String> unionAlwaysOn(List<String> modules) {
        // TS: [...new Set([...ALWAYS_ON_MODULES, ...modules])] — always-on first.
        LinkedHashSet<String> union = new LinkedHashSet<>(alwaysOnModules());
        union.addAll(modules);
        return List.copyOf(union);
    }
}
