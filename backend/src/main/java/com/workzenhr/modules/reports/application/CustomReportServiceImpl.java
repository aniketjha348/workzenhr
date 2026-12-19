package com.workzenhr.modules.reports.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Custom report builder over read-only JDBC projections (issue #114).
 *
 * <p><strong>Safety model:</strong> the entity/field/operator/aggregate
 * vocabulary is a server-side allowlist in this class. User input only selects
 * entries from it; SQL fragments are never built from request strings, and all
 * values are bound JDBC parameters. The tenant predicate is the first bound
 * argument and comes from {@link ReportTenant}, never from the definition.
 *
 * <p><strong>Privacy:</strong> grouped aggregates below
 * {@value #MIN_COHORT_SIZE} records are collapsed into a single hidden row
 * with a notice, so a 2-person department's average cannot be inferred.
 *
 * <p><strong>Export contract:</strong> {@link #exportCsv} refuses truncated
 * results (the hard row cap was hit) rather than exporting a partial dataset.
 */
@Service
@Transactional(readOnly = true)
public class CustomReportServiceImpl implements CustomReportService {

    static final int MIN_COHORT_SIZE = 5;
    static final int MAX_ROWS = 5000;
    static final int DEFAULT_ROWS = 500;
    private static final int MAX_COLUMNS = 25;
    private static final int MAX_FILTERS = 10;
    private static final int MAX_IN_VALUES = 50;

    private static final List<String> OPERATORS = List.of(
            "EQ", "NEQ", "CONTAINS", "STARTS_WITH", "IN",
            "GT", "GTE", "LT", "LTE", "BETWEEN", "IS_NULL", "IS_NOT_NULL");
    private static final List<String> AGGREGATES = List.of(
            "COUNT", "COUNT_DISTINCT", "SUM", "AVG", "MIN", "MAX");

    private final JdbcTemplate jdbc;
    private final Map<String, EntitySpec> entities;

    public CustomReportServiceImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.entities = buildEntities();
    }

    @Override
    public ReportBuilderMetadataResponse metadata() {
        List<ReportEntityDto> entityDtos = entities.values().stream()
                .map(entity -> new ReportEntityDto(entity.key(), entity.label(), entity.description(),
                        entity.fields().values().stream()
                                .map(field -> new ReportEntityFieldDto(field.key(), field.label(),
                                        field.type(), field.filterable(), field.groupable(),
                                        field.aggregates()))
                                .toList()))
                .toList();
        // Sort entities alphabetically for a stable picker (fields keep their
        // deliberate logical order).
        return new ReportBuilderMetadataResponse(
                entityDtos.stream()
                        .sorted((a, b) -> a.label().compareToIgnoreCase(b.label()))
                        .toList(),
                OPERATORS, AGGREGATES, ReportSharingRoles.CODES, MIN_COHORT_SIZE, MAX_ROWS);
    }

    @Override
    public CustomReportResultDto run(CustomReportRequest request) {
        PreparedQuery prepared = prepare(ReportTenant.tenantId(), request);
        if (prepared.grouped()) {
            List<Map<String, Object>> raw = jdbc.query(prepared.sql(),
                    (rs, index) -> {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("group", normalize(rs.getObject("group")));
                        row.put("value", normalize(rs.getObject("value")));
                        row.put("count", rs.getLong("count"));
                        return row;
                    },
                    prepared.args().toArray());
            boolean truncated = raw.size() > prepared.limit();
            if (truncated) {
                raw = new ArrayList<>(raw.subList(0, prepared.limit()));
            }
            CohortOutcome outcome = suppressGroups(raw, MIN_COHORT_SIZE);
            return new CustomReportResultDto(prepared.columns(), outcome.rows(),
                    outcome.rows().size(), true, outcome.suppressedGroups(),
                    outcome.privacyNotice(), truncated);
        }
        List<Map<String, Object>> raw = jdbc.query(prepared.sql(),
                (rs, index) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (CustomReportColumnDto column : prepared.columns()) {
                        row.put(column.key(), normalize(rs.getObject(column.key())));
                    }
                    return row;
                },
                prepared.args().toArray());
        boolean truncated = raw.size() > prepared.limit();
        if (truncated) {
            raw = new ArrayList<>(raw.subList(0, prepared.limit()));
        }
        return new CustomReportResultDto(prepared.columns(), raw, raw.size(), false, 0, null, truncated);
    }

    @Override
    public void validate(CustomReportRequest request) {
        prepare(ReportTenant.tenantId(), request);
    }

    @Override
    public String exportCsv(CustomReportRequest request) {
        CustomReportResultDto result = run(request);
        if (result.truncated()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Narrow the filters before exporting: the result hit the " + MAX_ROWS
                            + "-row cap, so an export would silently drop rows.");
        }
        StringBuilder csv = new StringBuilder();
        csv.append(result.columns().stream()
                .map(column -> escape(column.label()))
                .reduce((a, b) -> a + "," + b).orElse(""));
        csv.append('\n');
        for (Map<String, Object> row : result.rows()) {
            List<String> cells = new ArrayList<>();
            for (CustomReportColumnDto column : result.columns()) {
                cells.add(escape(row.get(column.key()) == null ? "" : String.valueOf(row.get(column.key()))));
            }
            csv.append(String.join(",", cells)).append('\n');
        }
        return csv.toString();
    }

    // ------------------------------------------------------------------ query

    /**
     * Validates the definition against the allowlist and builds the SQL +
     * bound arguments. Package-private so unit tests can prove that unknown
     * fields/operators are rejected and that only allowlisted fragments reach
     * the SQL string.
     */
    PreparedQuery prepare(String tenantId, CustomReportRequest request) {
        if (request == null) {
            throw bad("A report definition is required.");
        }
        EntitySpec entity = entity(request.entity());
        boolean grouped = request.groupBy() != null && !request.groupBy().isBlank();
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(entity.baseWhere());
        args.add(tenantId);
        appendFilters(request.filters(), entity, where, args);
        int limit = limit(request.limit());

        if (grouped) {
            return prepareGrouped(entity, request, where, args, limit);
        }
        return prepareDetail(entity, request, where, args, limit);
    }

    private PreparedQuery prepareDetail(EntitySpec entity, CustomReportRequest request,
                                        StringBuilder where, List<Object> args, int limit) {
        List<String> requested = request.columns() == null ? List.of() : request.columns();
        if (requested.isEmpty()) {
            throw bad("Pick at least one column.");
        }
        if (requested.size() > MAX_COLUMNS) {
            throw bad("Pick at most " + MAX_COLUMNS + " columns.");
        }
        List<FieldSpec> fields = new ArrayList<>();
        List<CustomReportColumnDto> columns = new ArrayList<>();
        for (String key : requested) {
            FieldSpec field = field(entity, key);
            fields.add(field);
            columns.add(new CustomReportColumnDto(field.key(), field.label(), field.type()));
        }
        String select = fields.stream()
                .map(field -> field.sql() + " as \"" + field.key() + "\"")
                .reduce((a, b) -> a + ", " + b).orElse("");
        String sql = "select " + select + " from " + entity.from()
                + " where " + where + " order by 1 limit ?";
        args.add(limit + 1);
        return new PreparedQuery(sql, args, columns, false, limit);
    }

    private PreparedQuery prepareGrouped(EntitySpec entity, CustomReportRequest request,
                                         StringBuilder where, List<Object> args, int limit) {
        FieldSpec group = field(entity, request.groupBy());
        if (!group.groupable()) {
            throw bad("\"" + group.label() + "\" cannot be grouped.");
        }
        String aggregate = request.aggregate() == null || request.aggregate().isBlank()
                ? "COUNT" : request.aggregate().trim().toUpperCase(Locale.ROOT);
        if (!AGGREGATES.contains(aggregate)) {
            throw bad("Unknown aggregate \"" + aggregate + "\".");
        }
        FieldSpec aggregateField = null;
        if (!"COUNT".equals(aggregate)) {
            aggregateField = field(entity, request.aggregateField());
            if (!aggregateField.aggregates().contains(aggregate)) {
                throw bad("\"" + aggregateField.label() + "\" does not support " + aggregate + ".");
            }
        }
        String aggregateSql = switch (aggregate) {
            case "COUNT" -> "count(*)";
            case "COUNT_DISTINCT" -> "count(distinct " + aggregateField.sql() + ")";
            case "SUM" -> "coalesce(sum(" + aggregateField.sql() + "), 0)";
            case "AVG" -> "round(avg(" + aggregateField.sql() + "), 2)";
            case "MIN" -> "min(" + aggregateField.sql() + ")";
            case "MAX" -> "max(" + aggregateField.sql() + ")";
            default -> throw bad("Unknown aggregate \"" + aggregate + "\".");
        };
        String valueType = switch (aggregate) {
            case "COUNT", "COUNT_DISTINCT", "SUM", "AVG" -> "NUMBER";
            default -> aggregateField.type();
        };
        String valueLabel = "COUNT".equals(aggregate)
                ? "Records"
                : aggregateLabel(aggregate) + " of " + aggregateField.label();
        List<CustomReportColumnDto> columns = List.of(
                new CustomReportColumnDto("group", group.label(), group.type()),
                new CustomReportColumnDto("value", valueLabel, valueType),
                new CustomReportColumnDto("count", "Group size", "NUMBER"));
        String sql = "select " + group.sql() + " as \"group\", " + aggregateSql
                + " as \"value\", count(*) as \"count\" from " + entity.from()
                + " where " + where + " group by " + group.sql()
                + " order by count(*) desc, 1 limit ?";
        args.add(limit + 1);
        return new PreparedQuery(sql, args, columns, true, limit);
    }

    private void appendFilters(List<CustomReportFilter> filters, EntitySpec entity,
                               StringBuilder where, List<Object> args) {
        if (filters == null || filters.isEmpty()) {
            return;
        }
        if (filters.size() > MAX_FILTERS) {
            throw bad("Use at most " + MAX_FILTERS + " filters.");
        }
        for (CustomReportFilter filter : filters) {
            if (filter == null) {
                continue;
            }
            FieldSpec field = field(entity, filter.field());
            if (!field.filterable()) {
                throw bad("\"" + field.label() + "\" cannot be filtered.");
            }
            String operator = filter.operator() == null ? "" : filter.operator().trim().toUpperCase(Locale.ROOT);
            if (!OPERATORS.contains(operator)) {
                throw bad("Unknown filter operator \"" + operator + "\".");
            }
            switch (operator) {
                case "IS_NULL" -> where.append(" and ").append(field.sql()).append(" is null");
                case "IS_NOT_NULL" -> where.append(" and ").append(field.sql()).append(" is not null");
                case "CONTAINS" -> {
                    requireTextSearch(field);
                    where.append(" and ").append(field.sql()).append(" ilike ? escape '\\'");
                    args.add("%" + escapeLike(requireValue(filter, field)) + "%");
                }
                case "STARTS_WITH" -> {
                    requireTextSearch(field);
                    where.append(" and ").append(field.sql()).append(" ilike ? escape '\\'");
                    args.add(escapeLike(requireValue(filter, field)) + "%");
                }
                case "IN" -> {
                    List<String> values = inValues(filter, field);
                    where.append(" and ").append(field.sql()).append(" in (")
                            .append(String.join(", ", java.util.Collections.nCopies(values.size(), "?")))
                            .append(')');
                    values.forEach(value -> args.add(bind(field, value)));
                }
                case "BETWEEN" -> {
                    where.append(" and ").append(field.sql()).append(" between ? and ?");
                    args.add(bind(field, requireValue(filter, field)));
                    if (filter.valueTo() == null || filter.valueTo().isBlank()) {
                        throw bad("A second value is required for BETWEEN on \"" + field.label() + "\".");
                    }
                    args.add(bind(field, filter.valueTo()));
                }
                case "EQ", "NEQ", "GT", "GTE", "LT", "LTE" -> {
                    String sqlOperator = switch (operator) {
                        case "EQ" -> "=";
                        case "NEQ" -> "<>";
                        case "GT" -> ">";
                        case "GTE" -> ">=";
                        case "LT" -> "<";
                        default -> "<=";
                    };
                    where.append(" and ").append(field.sql()).append(' ')
                            .append(sqlOperator).append(" ?");
                    args.add(bind(field, requireValue(filter, field)));
                }
                default -> throw bad("Unknown filter operator \"" + operator + "\".");
            }
        }
    }

    private static String requireValue(CustomReportFilter filter, FieldSpec field) {
        if (filter.value() == null || filter.value().isBlank()) {
            throw bad("A value is required for the \"" + field.label() + "\" filter.");
        }
        return filter.value().trim();
    }

    /** Text search operators only make sense on text fields (never on numbers/dates). */
    private static void requireTextSearch(FieldSpec field) {
        if (!"TEXT".equals(field.type())) {
            throw bad("\"" + field.label() + "\" only supports equals/range filters, not text search.");
        }
    }

    private static List<String> inValues(CustomReportFilter filter, FieldSpec field) {
        String raw = requireValue(filter, field);
        List<String> values = new ArrayList<>();
        for (String part : raw.split(",")) {
            String value = part.trim();
            if (!value.isEmpty()) {
                values.add(value);
            }
        }
        if (values.isEmpty()) {
            throw bad("The \"" + field.label() + "\" IN filter needs at least one value.");
        }
        if (values.size() > MAX_IN_VALUES) {
            throw bad("The \"" + field.label() + "\" IN filter supports at most " + MAX_IN_VALUES + " values.");
        }
        return values;
    }

    private static Object bind(FieldSpec field, String raw) {
        String value = raw.trim();
        return switch (field.bind()) {
            case "NUMBER" -> {
                try {
                    yield new BigDecimal(value);
                } catch (NumberFormatException ex) {
                    throw bad("\"" + field.label() + "\" expects a number.");
                }
            }
            case "DATE" -> {
                try {
                    yield java.sql.Date.valueOf(java.time.LocalDate.parse(
                            value.substring(0, Math.min(10, value.length()))));
                } catch (RuntimeException ex) {
                    throw bad("\"" + field.label() + "\" expects a date (YYYY-MM-DD).");
                }
            }
            default -> value;
        };
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private EntitySpec entity(String key) {
        if (key == null || key.isBlank()) {
            throw bad("Pick an entity to report on.");
        }
        EntitySpec entity = entities.get(key.trim().toUpperCase(Locale.ROOT));
        if (entity == null) {
            throw bad("Unknown entity \"" + key + "\".");
        }
        return entity;
    }

    private static FieldSpec field(EntitySpec entity, String key) {
        if (key == null || key.isBlank()) {
            throw bad("Pick a field.");
        }
        FieldSpec field = entity.fields().get(key.trim());
        if (field == null) {
            throw bad("Unknown field \"" + key + "\" for " + entity.label() + ".");
        }
        return field;
    }

    private static int limit(Integer requested) {
        if (requested == null) {
            return DEFAULT_ROWS;
        }
        return Math.max(1, Math.min(requested, MAX_ROWS));
    }

    private static String aggregateLabel(String aggregate) {
        return switch (aggregate) {
            case "COUNT_DISTINCT" -> "Distinct count";
            case "SUM" -> "Sum";
            case "AVG" -> "Average";
            case "MIN" -> "Minimum";
            case "MAX" -> "Maximum";
            default -> aggregate;
        };
    }

    private static BusinessException bad(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    // ------------------------------------------------------- cohort privacy

    /**
     * Collapses groups below {@code minCohort} into one hidden row so a small
     * department's aggregate cannot be inferred. Package-private for tests.
     */
    static CohortOutcome suppressGroups(List<Map<String, Object>> groups, int minCohort) {
        List<Map<String, Object>> visible = new ArrayList<>();
        int suppressed = 0;
        for (Map<String, Object> row : groups) {
            Object count = row.get("count");
            long size = count instanceof Number number ? number.longValue() : 0L;
            if (size < minCohort) {
                suppressed++;
                continue;
            }
            visible.add(row);
        }
        if (suppressed > 0) {
            Map<String, Object> collapsed = new LinkedHashMap<>();
            collapsed.put("group", "Small cohort (suppressed)");
            collapsed.put("value", null);
            collapsed.put("count", null);
            collapsed.put("suppressed", true);
            visible.add(collapsed);
        }
        String notice = suppressed == 0 ? null
                : suppressed + (suppressed == 1 ? " group has " : " groups have ")
                        + "fewer than " + minCohort + " records and "
                        + (suppressed == 1 ? "is" : "are")
                        + " hidden to protect individual privacy.";
        return new CohortOutcome(visible, suppressed, notice);
    }

    /** Result of cohort suppression (rows + notice for the UI). */
    record CohortOutcome(List<Map<String, Object>> rows, int suppressedGroups, String privacyNotice) {
    }

    /**
     * A validated, parameterized statement. {@code limit} is the requested row
     * cap (the SQL asks for {@code limit + 1} so truncation is detectable).
     */
    record PreparedQuery(String sql, List<Object> args, List<CustomReportColumnDto> columns,
                         boolean grouped, int limit) {
    }

    private static Object normalize(Object value) {
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().toString();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().toString();
        }
        if (value instanceof java.time.LocalDate date) {
            return date.toString();
        }
        if (value instanceof java.time.LocalDateTime dateTime) {
            return dateTime.toString();
        }
        return value;
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.contains(",") || value.contains("\"") || value.contains("\n")
                ? "\"" + value.replace("\"", "\"\"") + "\""
                : value;
    }

    // ------------------------------------------------------------- allowlist

    private record FieldSpec(String key, String label, String type, String sql, String bind,
                             boolean filterable, boolean groupable, List<String> aggregates) {
    }

    private record EntitySpec(String key, String label, String description, String from,
                              String baseWhere, Map<String, FieldSpec> fields) {
    }

    private static FieldSpec text(String key, String label, String sql,
                                  boolean filterable, boolean groupable) {
        return new FieldSpec(key, label, "TEXT", sql, "TEXT", filterable, groupable,
                List.of("COUNT_DISTINCT", "MIN", "MAX"));
    }

    private static FieldSpec number(String key, String label, String sql,
                                    boolean filterable, boolean groupable) {
        return new FieldSpec(key, label, "NUMBER", sql, "NUMBER", filterable, groupable,
                List.of("COUNT_DISTINCT", "SUM", "AVG", "MIN", "MAX"));
    }

    private static FieldSpec dateText(String key, String label, String sql,
                                      boolean filterable, boolean groupable) {
        return new FieldSpec(key, label, "DATE", sql, "TEXT", filterable, groupable,
                List.of("COUNT_DISTINCT", "MIN", "MAX"));
    }

    private static FieldSpec dateColumn(String key, String label, String sql,
                                        boolean filterable, boolean groupable) {
        return new FieldSpec(key, label, "DATE", sql, "DATE", filterable, groupable,
                List.of("COUNT_DISTINCT", "MIN", "MAX"));
    }

    private static Map<String, FieldSpec> fields(FieldSpec... specs) {
        Map<String, FieldSpec> map = new LinkedHashMap<>();
        for (FieldSpec spec : specs) {
            map.put(spec.key(), spec);
        }
        return map;
    }

    private static Map<String, EntitySpec> buildEntities() {
        Map<String, EntitySpec> entities = new LinkedHashMap<>();
        entities.put("EMPLOYEE", new EntitySpec("EMPLOYEE", "Employees",
                "People with department, designation and location names.",
                """
                employee e
                left join department d on d.id = e.department_id and d.tenant_id = e.tenant_id and d.deleted_at is null
                left join designation dg on dg.id = e.designation_id and dg.tenant_id = e.tenant_id and dg.deleted_at is null
                left join office_location l on l.id = e.location_id and l.tenant_id = e.tenant_id and l.deleted_at is null""",
                "e.tenant_id = ? and e.deleted_at is null",
                fields(
                        text("employeeCode", "Employee code", "e.employee_code", true, true),
                        text("name", "Employee",
                                "coalesce(nullif(trim(e.first_name || ' ' || e.last_name), ''), 'Unnamed')",
                                true, true),
                        text("email", "Email", "e.email", true, false),
                        text("department", "Department", "d.name", true, true),
                        text("designation", "Designation", "dg.title", true, true),
                        text("location", "Location", "l.name", true, true),
                        text("employmentStatus", "Employment status", "e.employment_status", true, true),
                        text("employmentType", "Employment type", "e.employment_type", true, true),
                        dateText("joiningDate", "Joining date", "e.joining_date", true, true),
                        dateText("exitDate", "Exit date", "e.exit_date", true, true),
                        text("city", "City", "e.city", true, true),
                        number("probationMonths", "Probation months", "e.probation_months",
                                false, false))));

        entities.put("LEAVE_REQUEST", new EntitySpec("LEAVE_REQUEST", "Leave requests",
                "Leave requests with employee, department and leave type names.",
                """
                leave_request lr
                left join employee e on e.id = lr.employee_id and e.tenant_id = lr.tenant_id
                left join department d on d.id = e.department_id and d.tenant_id = e.tenant_id and d.deleted_at is null
                left join leave_type lt on lt.id = lr.leave_type_id and lt.tenant_id = lr.tenant_id""",
                "lr.tenant_id = ?",
                fields(
                        text("employeeName", "Employee",
                                "coalesce(nullif(trim(e.first_name || ' ' || e.last_name), ''), 'Unknown employee')",
                                true, true),
                        text("department", "Department", "d.name", true, true),
                        text("leaveType", "Leave type", "lt.name", true, true),
                        text("status", "Status", "lr.status", true, true),
                        number("days", "Days", "lr.days", true, false),
                        dateText("startDate", "Start date", "lr.start_date", true, true),
                        dateText("endDate", "End date", "lr.end_date", true, true),
                        dateColumn("createdDate", "Requested on", "cast(lr.created_at as date)",
                                true, true))));

        entities.put("ATTENDANCE_RECORD", new EntitySpec("ATTENDANCE_RECORD", "Attendance records",
                "Daily attendance with employee and department names.",
                """
                attendance_record a
                left join employee e on e.id = a.employee_id and e.tenant_id = a.tenant_id
                left join department d on d.id = e.department_id and d.tenant_id = e.tenant_id and d.deleted_at is null""",
                "a.tenant_id = ?",
                fields(
                        text("employeeName", "Employee",
                                "coalesce(nullif(trim(e.first_name || ' ' || e.last_name), ''), 'Unknown employee')",
                                true, true),
                        text("department", "Department", "d.name", true, true),
                        dateColumn("date", "Date", "a.date", true, true),
                        text("status", "Status", "a.status", true, true),
                        number("lateMinutes", "Late minutes", "a.late_minutes", true, false),
                        number("overtimeMinutes", "Overtime minutes", "a.overtime_minutes", true, false),
                        number("workedMinutes", "Worked minutes", "a.worked_minutes", true, false))));

        entities.put("CANDIDATE", new EntitySpec("CANDIDATE", "Candidates",
                "Recruitment candidates with stage, source and job title.",
                """
                candidate c
                left join job_opening j on j.id = c.job_opening_id and j.tenant_id = c.tenant_id""",
                "c.tenant_id = ?",
                fields(
                        text("name", "Candidate", "c.name", true, true),
                        text("stage", "Stage", "c.stage", true, true),
                        text("source", "Source", "c.source", true, true),
                        text("jobTitle", "Job", "j.title", true, true),
                        dateColumn("appliedDate", "Applied on", "cast(c.applied_at as date)", true, true),
                        dateColumn("hiredDate", "Hired on", "cast(c.hired_at as date)", true, true),
                        number("rating", "Rating", "c.rating", true, false))));
        return entities;
    }
}
