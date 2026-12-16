package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeEventRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * CSV export/import (TS employee-import-export.service.server.ts).
 *
 * <p>Export: RFC-4180 text with the TS headers/filters (status/type are
 * whitelisted, unknown values ignored); the salary column appears only under
 * {@code employees:read_salary}; string cells get TS formula-injection
 * neutralization (= + - @ | leading) before quoting. Both operations append a
 * tenant audit row through the foundation {@link TenantAuditPort}
 * ({@code employees.exported} / {@code employees.imported}) in the caller's
 * transaction, without importing the settings module.
 *
 * <p>Import: case-insensitive headers, firstname/lastname/joiningdate
 * required (email optional per TS, validated + de-duplicated when present),
 * max 500 data rows. Per-row failures are collected as
 * {@link ImportResultResponse} rows (row = CSV line, header is row 1) and
 * valid rows are created with the next EMP-xxxx code. Seat-limit gating is
 * TODO(billing); department/designation names resolve inside the tenant.
 */
@Service
@Transactional
public class EmployeeImportExportServiceImpl implements EmployeeImportExportService {

    private static final int IMPORT_MAX_ROWS = 500;
    private static final Set<String> EXPORT_STATUSES = Set.of("PROBATION", "ACTIVE", "NOTICE_PERIOD", "EXITED");
    private static final Pattern EMAIL_RE = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final EmployeeEventRepository eventRepository;
    private final TenantAuditPort tenantAuditPort; // null = audit disabled (unit tests / legacy wiring)

    @Autowired
    public EmployeeImportExportServiceImpl(EmployeeRepository employeeRepository,
                                           DepartmentRepository departmentRepository,
                                           DesignationRepository designationRepository,
                                           EmployeeEventRepository eventRepository,
                                           TenantAuditPort tenantAuditPort) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.eventRepository = eventRepository;
        this.tenantAuditPort = tenantAuditPort;
    }

    /** Legacy/testing constructor: same behaviour, audit writes disabled. */
    public EmployeeImportExportServiceImpl(EmployeeRepository employeeRepository,
                                           DepartmentRepository departmentRepository,
                                           DesignationRepository designationRepository,
                                           EmployeeEventRepository eventRepository) {
        this(employeeRepository, departmentRepository, designationRepository, eventRepository, (TenantAuditPort) null);
    }

    @Override
    @Transactional
    public String exportEmployeesCsv(EmployeeActorContext ctx, EmployeeExportFilters filters) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        EmployeeExportFilters f = filters == null
                ? new EmployeeExportFilters(null, null, null, null) : filters;

        String rawStatus = EmployeeMappingSupport.blankToNull(f.status());
        String status = rawStatus != null && EXPORT_STATUSES.contains(rawStatus) ? rawStatus : null;
        String rawType = EmployeeMappingSupport.blankToNull(f.employmentType());
        String employmentType = rawType != null && EmployeeMappingSupport.EMPLOYMENT_TYPES.contains(rawType) ? rawType : null;

        Page<Employee> result = employeeRepository.findDirectory(
                tenantId,
                EmployeeMappingSupport.blankToNull(f.search()),
                EmployeeMappingSupport.blankToNull(f.departmentId()),
                status,
                employmentType,
                PageRequest.of(0, Integer.MAX_VALUE, Sort.by(Sort.Direction.ASC, "firstName", "lastName")));
        List<Employee> employees = result == null || result.getContent() == null ? List.of() : result.getContent();

        Map<String, String> deptNames = new HashMap<>();
        List<Department> departments = departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        if (departments != null) {
            for (Department d : departments) {
                if (d.getId() != null) deptNames.put(d.getId(), d.getName());
            }
        }
        Map<String, String> desigTitles = new HashMap<>();
        List<Designation> designations = designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(tenantId);
        if (designations != null) {
            for (Designation d : designations) {
                if (d.getId() != null) desigTitles.put(d.getId(), d.getTitle());
            }
        }

        boolean withSalary = EmployeeMappingSupport.hasSalaryPermission(ctx);
        List<String> headers = new ArrayList<>(List.of(
                "Code", "First name", "Last name", "Email", "Phone", "Department", "Designation",
                "Manager", "Type", "Status", "Joining date"));
        if (withSalary) {
            headers.add("Monthly salary");
        }

        Map<String, String> managerNames = new HashMap<>();
        List<String> lines = new ArrayList<>();
        lines.add(joinCsv(headers.stream().map(h -> csvEscape(h, true)).toList()));
        for (Employee e : employees) {
            List<String> row = new ArrayList<>(List.of(
                    nullToEmpty(e.getEmployeeCode()),
                    nullToEmpty(e.getFirstName()),
                    nullToEmpty(e.getLastName()),
                    nullToEmpty(e.getEmail()),
                    nullToEmpty(e.getPhone()),
                    e.getDepartmentId() == null ? "" : nullToEmpty(deptNames.get(e.getDepartmentId())),
                    e.getDesignationId() == null ? "" : nullToEmpty(desigTitles.get(e.getDesignationId())),
                    managerName(tenantId, e.getManagerId(), managerNames),
                    nullToEmpty(e.getEmploymentType()),
                    nullToEmpty(e.getEmploymentStatus()),
                    nullToEmpty(e.getJoiningDate())));
            List<String> escaped = new ArrayList<>(row.size());
            for (String cell : row) {
                escaped.add(csvEscape(cell, true));
            }
            if (withSalary) {
                escaped.add(csvEscape(e.getSalaryMonthly() == null ? "" : e.getSalaryMonthly().toPlainString(), false));
            }
            lines.add(joinCsv(escaped));
        }
        writeAudit(ctx, tenantId, "employees.exported", "EMPLOYEE",
                "Exported " + employees.size() + " employee row(s)"
                        + (withSalary ? " including monthly salary" : "")
                        + " (status=" + (status == null ? "all" : status)
                        + ", type=" + (employmentType == null ? "all" : employmentType) + ").");
        return String.join("\r\n", lines);
    }

    @Override
    public ImportResultResponse importEmployees(EmployeeActorContext ctx, String csvText) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        List<List<String>> rows = parseCsv(csvText);
        if (rows.size() < 2) {
            throw new BusinessException("The CSV file is empty or has no data rows.");
        }

        List<String> header = new ArrayList<>();
        for (String h : rows.get(0)) {
            header.add(h == null ? "" : h.trim().toLowerCase(Locale.ROOT));
        }
        List<String> requiredCols = List.of("firstname", "lastname", "joiningdate");
        List<String> missing = new ArrayList<>();
        for (String col : requiredCols) {
            if (!header.contains(col)) {
                missing.add(col);
            }
        }
        if (!missing.isEmpty()) {
            throw new BusinessException("Missing required column(s): " + String.join(", ", missing) + ".");
        }

        List<List<String>> dataRows = rows.subList(1, rows.size());
        if (dataRows.size() > IMPORT_MAX_ROWS) {
            throw new BusinessException("Imports are limited to " + IMPORT_MAX_ROWS + " rows per file.");
        }

        Map<String, String> deptIdByName = new HashMap<>();
        List<Department> departments = departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        if (departments != null) {
            for (Department d : departments) {
                if (d.getName() != null) {
                    deptIdByName.put(d.getName().trim().toLowerCase(Locale.ROOT), d.getId());
                }
            }
        }
        Map<String, String> desigIdByTitle = new HashMap<>();
        List<Designation> designations = designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(tenantId);
        if (designations != null) {
            for (Designation d : designations) {
                if (d.getTitle() != null) {
                    desigIdByTitle.put(d.getTitle().trim().toLowerCase(Locale.ROOT), d.getId());
                }
            }
        }

        Set<String> takenEmails = new HashSet<>();
        List<String> existingEmails = employeeRepository.findAllEmailsByTenantId(tenantId);
        if (existingEmails != null) {
            for (String email : existingEmails) {
                if (email != null && !email.isBlank()) {
                    takenEmails.add(email.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        Set<String> takenCodes = new HashSet<>();
        List<String> existingCodes = employeeRepository.findAllEmployeeCodesByTenantId(tenantId);
        if (existingCodes != null) {
            for (String code : existingCodes) {
                if (code != null) {
                    takenCodes.add(code.trim());
                }
            }
        }

        List<ImportRowErrorDTO> failed = new ArrayList<>();
        int created = 0;
        for (int i = 0; i < dataRows.size(); i++) {
            int rowNum = i + 2; // header is row 1
            List<String> row = dataRows.get(i);
            try {
                String firstName = cell(header, row, "firstname");
                String lastName = cell(header, row, "lastname");
                if (firstName.isEmpty()) {
                    throw new BusinessException("Missing first name.");
                }
                if (lastName.isEmpty()) {
                    throw new BusinessException("Missing last name.");
                }
                String joiningDate = cell(header, row, "joiningdate");
                if (!EmployeeMappingSupport.isRealDate(joiningDate)) {
                    throw new BusinessException("Invalid joining date (expected YYYY-MM-DD).");
                }
                String emailText = cell(header, row, "email");
                String email = emailText.isEmpty() ? null : emailText.toLowerCase(Locale.ROOT);
                if (email != null && !EMAIL_RE.matcher(email).matches()) {
                    throw new BusinessException("Invalid email address.");
                }
                if (email != null && takenEmails.contains(email)) {
                    throw new BusinessException("Duplicate email \"" + email + "\".");
                }

                String deptName = cell(header, row, "department");
                String departmentId = null;
                if (!deptName.isEmpty()) {
                    departmentId = deptIdByName.get(deptName.toLowerCase(Locale.ROOT));
                    if (departmentId == null) {
                        throw new BusinessException("Unknown department \"" + deptName + "\".");
                    }
                }
                String desigName = cell(header, row, "designation");
                String designationId = null;
                if (!desigName.isEmpty()) {
                    designationId = desigIdByTitle.get(desigName.toLowerCase(Locale.ROOT));
                    if (designationId == null) {
                        throw new BusinessException("Unknown designation \"" + desigName + "\".");
                    }
                }

                String typeText = cell(header, row, "employmenttype");
                String employmentType = typeText.isEmpty() ? "FULL_TIME"
                        : typeText.toUpperCase(Locale.ROOT).replaceAll("\\s+", "_");
                if (!EmployeeMappingSupport.EMPLOYMENT_TYPES.contains(employmentType)) {
                    throw new BusinessException("Invalid employment type \"" + typeText + "\".");
                }

                String employeeCode = EmployeeMappingSupport.nextEmployeeCode(takenCodes);
                if (takenCodes.contains(employeeCode)) {
                    throw new BusinessException("Duplicate email or employee code.");
                }

                Employee employee = new Employee();
                employee.setTenantId(tenantId);
                employee.setEmployeeCode(employeeCode);
                employee.setFirstName(firstName);
                employee.setLastName(lastName);
                employee.setEmail(email);
                String phone = cell(header, row, "phone");
                employee.setPhone(phone.isEmpty() ? null : phone);
                employee.setDepartmentId(departmentId);
                employee.setDesignationId(designationId);
                employee.setEmploymentType(employmentType);
                employee.setEmploymentStatus("ACTIVE");
                employee.setJoiningDate(joiningDate);
                employee.setCountry("India");
                Instant now = Instant.now();
                employee.setCreatedAt(now);
                employee.setUpdatedAt(now);

                Employee saved = employeeRepository.save(employee);
                Employee result = saved != null ? saved : employee;
                eventRepository.save(EmployeeMappingSupport.newEvent(tenantId, result.getId(), "HIRED",
                        "Imported via CSV - joined " + joiningDate + ".", ctx.actorEmail()));

                created++;
                takenCodes.add(employeeCode);
                if (email != null) {
                    takenEmails.add(email);
                }
            } catch (BusinessException ex) {
                failed.add(new ImportRowErrorDTO(rowNum, ex.getMessage()));
            }
        }
        writeAudit(ctx, tenantId, "employees.imported", "EMPLOYEE",
                "Imported " + created + " of " + (rows.size() - 1) + " data row(s); "
                        + failed.size() + " row(s) rejected.");
        return new ImportResultResponse(created, failed);
    }

    /** Append-only tenant audit row; a missing port (unit tests) is a no-op. */
    private void writeAudit(EmployeeActorContext ctx, String tenantId, String action,
                            String entityType, String summary) {
        if (tenantAuditPort == null) {
            return;
        }
        tenantAuditPort.write(tenantId, ctx.actorEmail(), ctx.actorRole(), action, entityType,
                null, summary, null);
    }

    // ---- CSV helpers (port of TS shared/utils/csv.ts) ----

    /** TS csvEscape: formula-injection neutralization for string cells, then RFC-4180 quoting. */
    static String csvEscape(String value, boolean isStringCell) {
        String s = value == null ? "" : value;
        if (isStringCell && (s.matches("^\\s*[=+\\-@|].*") || s.startsWith("\t") || s.startsWith("\r"))) {
            s = "'" + s;
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    /** TS parseCSV: quoted fields with embedded commas/newlines and "" escapes; empty rows skipped. */
    static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<>();
        if (text == null) {
            return rows;
        }
        String src = text.startsWith("\uFEFF") ? text.substring(1) : text;
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < src.length(); i++) {
            char ch = src.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < src.length() && src.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"') {
                inQuotes = true;
            } else if (ch == ',') {
                row.add(field.toString());
                field.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < src.length() && src.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(field.toString());
                field.setLength(0);
                if (row.size() > 1 || !row.get(0).isEmpty()) {
                    rows.add(new ArrayList<>(row));
                }
                row = new ArrayList<>();
            } else {
                field.append(ch);
            }
        }
        row.add(field.toString());
        if (row.size() > 1 || !row.get(0).isEmpty()) {
            rows.add(new ArrayList<>(row));
        }
        return rows;
    }

    private static String cell(List<String> header, List<String> row, String name) {
        int idx = header.indexOf(name);
        if (idx == -1 || idx >= row.size() || row.get(idx) == null) {
            return "";
        }
        return row.get(idx).trim();
    }

    private String managerName(String tenantId, String managerId, Map<String, String> cache) {
        if (managerId == null) {
            return "";
        }
        if (cache.containsKey(managerId)) {
            return cache.get(managerId);
        }
        String name = employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(managerId, tenantId)
                .map(EmployeeMappingSupport::fullName).orElse("");
        cache.put(managerId, name);
        return name;
    }

    private static String joinCsv(List<String> cells) {
        return String.join(",", cells);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
