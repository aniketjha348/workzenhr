package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.payroll.application.PayrollRunVarianceResponse.EmployeeVariance;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Variance report assembly: metric deltas, joiner/leaver rows and ordering. */
class PayrollRunVarianceAssemblerTest {

    private final PayrollRunVarianceAssembler assembler = new PayrollRunVarianceAssembler();

    @Test
    void buildsMetricDeltasAndPerEmployeeChanges() {
        PayrollRun current = run("run-12", 12, 2026, "DRAFT", "120000", "20000", "100000", "5000", "140000", 3);
        PayrollRun previous = run("run-11", 11, 2026, "PAID", "90000", "15000", "75000", "4000", "100000", 2);

        List<Payslip> currentSlips = List.of(
                slip("emp-1", "50000", "42000"),
                slip("emp-2", "40000", "33000"),
                slip("emp-3", "30000", "25000"));
        List<Payslip> previousSlips = List.of(
                slip("emp-1", "45000", "38000"),
                slip("emp-2", "45000", "37000"),
                slip("emp-4", "20000", "18000"));

        PayrollRunVarianceResponse report = assembler.build(current, currentSlips, previous, previousSlips);

        assertThat(report.runId()).isEqualTo("run-12");
        assertThat(report.previousRunId()).isEqualTo("run-11");
        assertThat(report.previousPeriodMonth()).isEqualTo(11);
        assertThat(report.previousPeriodYear()).isEqualTo(2026);
        assertThat(report.headcount().current()).isEqualTo(3);
        assertThat(report.headcount().previous()).isEqualTo(2);
        assertThat(report.headcount().delta()).isEqualTo(1);
        assertThat(report.net().current()).isEqualByComparingTo("100000");
        assertThat(report.net().previous()).isEqualByComparingTo("75000");
        assertThat(report.net().delta()).isEqualByComparingTo("25000");
        assertThat(report.tds().delta()).isEqualByComparingTo("1000");
        assertThat(report.employerCost().delta()).isEqualByComparingTo("40000");

        assertThat(report.employees()).hasSize(4);
        assertThat(employee(report, "emp-1").change()).isEqualTo("CHANGED");
        assertThat(employee(report, "emp-1").netDelta()).isEqualByComparingTo("4000");
        assertThat(employee(report, "emp-2").change()).isEqualTo("CHANGED");
        assertThat(employee(report, "emp-3").change()).isEqualTo("NEW");
        assertThat(employee(report, "emp-3").previousNet()).isEqualByComparingTo("0");
        assertThat(employee(report, "emp-4").change()).isEqualTo("LEFT");
        assertThat(employee(report, "emp-4").currentNet()).isEqualByComparingTo("0");
    }

    @Test
    void withoutAPreviousRunOnlyCurrentValuesAreReported() {
        PayrollRun current = run("run-12", 12, 2026, "DRAFT", "50000", "8000", "42000", "2000", "60000", 1);

        PayrollRunVarianceResponse report = assembler.build(
                current, List.of(slip("emp-1", "50000", "42000")), null, List.of());

        assertThat(report.previousRunId()).isNull();
        assertThat(report.previousPeriodMonth()).isNull();
        assertThat(report.headcount().current()).isEqualTo(1);
        assertThat(report.headcount().previous()).isNull();
        assertThat(report.headcount().delta()).isNull();
        assertThat(report.gross().current()).isEqualByComparingTo("50000");
        assertThat(report.gross().previous()).isNull();
        assertThat(report.gross().delta()).isNull();
        assertThat(report.employees()).hasSize(1);
        assertThat(report.employees().get(0).change()).isEqualTo("NEW");
    }

    @Test
    void identicalRowsAreUnchangedAndSortedAfterLargerMovements() {
        PayrollRun current = run("run-12", 12, 2026, "DRAFT", "0", "0", "0", "0", "0", 3);
        PayrollRun previous = run("run-11", 11, 2026, "PAID", "0", "0", "0", "0", "0", 3);
        List<Payslip> currentSlips = List.of(
                slip("emp-same", "10000", "9000"),
                slip("emp-big", "30000", "25000"),
                slip("emp-small", "10000", "9500"));
        List<Payslip> previousSlips = List.of(
                slip("emp-same", "10000", "9000"),
                slip("emp-big", "10000", "9000"),
                slip("emp-small", "10000", "9000"));

        PayrollRunVarianceResponse report = assembler.build(current, currentSlips, previous, previousSlips);

        assertThat(report.employees()).extracting(EmployeeVariance::employeeId)
                .containsExactly("emp-big", "emp-small", "emp-same");
        assertThat(employee(report, "emp-same").change()).isEqualTo("UNCHANGED");
    }

    private static EmployeeVariance employee(PayrollRunVarianceResponse report, String employeeId) {
        return report.employees().stream()
                .filter(row -> row.employeeId().equals(employeeId))
                .findFirst().orElseThrow();
    }

    private static PayrollRun run(String id, int month, int year, String status, String gross,
                                  String deductions, String net, String tds, String employerCost,
                                  int employeeCount) {
        PayrollRun run = new PayrollRun();
        run.setId(id);
        run.setTenantId("tenant-a");
        run.setPeriodMonth(month);
        run.setPeriodYear(year);
        run.setStatus(status);
        run.setRunType("REGULAR");
        run.setTotalGross(new BigDecimal(gross));
        run.setTotalDeductions(new BigDecimal(deductions));
        run.setTotalNet(new BigDecimal(net));
        run.setTotalTds(new BigDecimal(tds));
        run.setEmployerCost(new BigDecimal(employerCost));
        run.setEmployeeCount(employeeCount);
        return run;
    }

    private static Payslip slip(String employeeId, String gross, String net) {
        Payslip payslip = new Payslip();
        payslip.setId("ps-" + employeeId);
        payslip.setTenantId("tenant-a");
        payslip.setPayrollRunId("run");
        payslip.setEmployeeId(employeeId);
        payslip.setGross(new BigDecimal(gross));
        payslip.setNet(new BigDecimal(net));
        return payslip;
    }
}
