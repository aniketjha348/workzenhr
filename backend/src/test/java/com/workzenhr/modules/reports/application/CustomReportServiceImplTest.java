package com.workzenhr.modules.reports.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.workzenhr.common.BusinessException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Allowlist and privacy proof for the custom report builder (issue #114):
 * only server-defined fields/operators reach the SQL, user values are bound as
 * arguments, and grouped aggregates below the cohort threshold are hidden.
 */
class CustomReportServiceImplTest {

    private final CustomReportServiceImpl service =
            new CustomReportServiceImpl(mock(JdbcTemplate.class));

    private static CustomReportRequest detail(String entity, List<String> columns,
                                              List<CustomReportFilter> filters) {
        return new CustomReportRequest(entity, columns, filters, null, null, null, null);
    }

    @Test
    void metadataExposesTheRealAllowlistOnly() {
        ReportBuilderMetadataResponse metadata = service.metadata();

        assertThat(metadata.minCohortSize()).isEqualTo(CustomReportServiceImpl.MIN_COHORT_SIZE);
        assertThat(metadata.maxRows()).isEqualTo(CustomReportServiceImpl.MAX_ROWS);
        assertThat(metadata.operators()).contains("EQ", "BETWEEN", "CONTAINS");
        assertThat(metadata.aggregates()).contains("COUNT", "SUM", "AVG");
        ReportEntityDto employees = metadata.entities().stream()
                .filter(entity -> "EMPLOYEE".equals(entity.key())).findFirst().orElseThrow();
        assertThat(employees.fields()).extracting(ReportEntityFieldDto::key)
                .contains("name", "department", "location", "employmentStatus", "employmentType");
    }

    @Test
    void unknownEntityAndFieldAreRejected() {
        assertThatThrownBy(() -> service.prepare("tenant-9", detail("NOPE", List.of("name"), null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Unknown entity");
        assertThatThrownBy(() -> service.prepare("tenant-9",
                detail("EMPLOYEE", List.of("passwordHash"), null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Unknown field");
    }

    @Test
    void fieldNameCannotInjectSql() {
        assertThatThrownBy(() -> service.prepare("tenant-9",
                detail("EMPLOYEE", List.of("name; drop table employee"), null)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void filterValuesAreBoundNotInterpolated() {
        CustomReportServiceImpl.PreparedQuery prepared = service.prepare("tenant-9",
                detail("EMPLOYEE", List.of("name", "department"),
                        List.of(new CustomReportFilter("department", "EQ", "Pune'; drop table employee --", null))));

        assertThat(prepared.sql()).doesNotContain("Pune").doesNotContain("drop table");
        assertThat(prepared.sql()).contains("d.name = ?");
        assertThat(prepared.args()).containsExactly(
                "tenant-9", "Pune'; drop table employee --", 501);
    }

    @Test
    void tenantIsAlwaysTheFirstBoundArgument() {
        CustomReportServiceImpl.PreparedQuery prepared =
                service.prepare("tenant-9", detail("LEAVE_REQUEST", List.of("employeeName"), null));

        assertThat(prepared.args().get(0)).isEqualTo("tenant-9");
        assertThat(prepared.sql()).contains("lr.tenant_id = ?");
    }

    @Test
    void inAndBetweenBindEveryValue() {
        CustomReportServiceImpl.PreparedQuery prepared = service.prepare("tenant-9",
                detail("EMPLOYEE", List.of("name"),
                        List.of(new CustomReportFilter("department", "IN", "Pune, Mumbai", null),
                                new CustomReportFilter("joiningDate", "BETWEEN", "2026-01-01", "2026-03-31"))));

        assertThat(prepared.sql()).contains("d.name in (?, ?)").contains("e.joining_date between ? and ?");
        assertThat(prepared.args()).containsExactly(
                "tenant-9", "Pune", "Mumbai", "2026-01-01", "2026-03-31", 501);
    }

    @Test
    void badOperatorOrNumberIsRejected() {
        assertThatThrownBy(() -> service.prepare("tenant-9",
                detail("EMPLOYEE", List.of("name"),
                        List.of(new CustomReportFilter("department", "DROP", "x", null)))))
                .hasMessageContaining("Unknown filter operator");
        assertThatThrownBy(() -> service.prepare("tenant-9",
                detail("LEAVE_REQUEST", List.of("employeeName"),
                        List.of(new CustomReportFilter("days", "GT", "six", null)))))
                .hasMessageContaining("expects a number");
    }

    @Test
    void textSearchOnANumberIsRejected() {
        assertThatThrownBy(() -> service.prepare("tenant-9",
                detail("LEAVE_REQUEST", List.of("employeeName"),
                        List.of(new CustomReportFilter("days", "CONTAINS", "1", null)))))
                .hasMessageContaining("not text search");
    }

    @Test
    void groupingUsesOnlyAllowlistedFragments() {
        CustomReportServiceImpl.PreparedQuery prepared = service.prepare("tenant-9",
                new CustomReportRequest("EMPLOYEE", null, null, "department", "AVG", "probationMonths", 10));

        assertThat(prepared.grouped()).isTrue();
        assertThat(prepared.sql()).contains("d.name as \"group\"")
                .contains("round(avg(e.probation_months), 2) as \"value\"")
                .contains("group by d.name");
        assertThat(prepared.args()).containsExactly("tenant-9", 11);
    }

    @Test
    void groupingRejectsNonGroupableFieldsAndUnsupportedAggregates() {
        assertThatThrownBy(() -> service.prepare("tenant-9",
                new CustomReportRequest("EMPLOYEE", null, null, "email", "COUNT", null, null)))
                .hasMessageContaining("cannot be grouped");
        assertThatThrownBy(() -> service.prepare("tenant-9",
                new CustomReportRequest("EMPLOYEE", null, null, "department", "SUM", "employmentStatus", null)))
                .hasMessageContaining("does not support SUM");
    }

    @Test
    void limitIsClampedToTheHardCap() {
        CustomReportServiceImpl.PreparedQuery prepared = service.prepare("tenant-9",
                new CustomReportRequest("EMPLOYEE", List.of("name"), null, null, null, null, 999_999));

        assertThat(prepared.limit()).isEqualTo(CustomReportServiceImpl.MAX_ROWS);
        assertThat(prepared.args()).containsExactly("tenant-9", CustomReportServiceImpl.MAX_ROWS + 1);
    }

    @Test
    void groupsBelowTheCohortThresholdAreCollapsedWithANotice() {
        List<Map<String, Object>> groups = new ArrayList<>();
        groups.add(group("Engineering", 12L, 10L));
        groups.add(group("Founders", 42L, 2L));
        groups.add(group("Legal", 7L, 4L));

        CustomReportServiceImpl.CohortOutcome outcome =
                CustomReportServiceImpl.suppressGroups(groups, 5);

        assertThat(outcome.rows()).hasSize(2);
        assertThat(outcome.suppressedGroups()).isEqualTo(2);
        assertThat(outcome.privacyNotice()).contains("fewer than 5 records");
        Map<String, Object> collapsed = outcome.rows().get(1);
        assertThat(collapsed.get("group")).isEqualTo("Small cohort (suppressed)");
        assertThat(collapsed.get("value")).isNull();
    }

    @Test
    void noSuppressionMeansNoNotice() {
        CustomReportServiceImpl.CohortOutcome outcome = CustomReportServiceImpl.suppressGroups(
                List.of(group("Engineering", 12L, 10L)), 5);

        assertThat(outcome.suppressedGroups()).isZero();
        assertThat(outcome.privacyNotice()).isNull();
        assertThat(outcome.rows()).hasSize(1);
    }

    private static Map<String, Object> group(String label, long value, long count) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("group", label);
        row.put("value", value);
        row.put("count", count);
        return row;
    }
}
