package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.application.PayrollRunVarianceResponse.EmployeeVariance;
import com.workzenhr.modules.payroll.application.PayrollRunVarianceResponse.Headcount;
import com.workzenhr.modules.payroll.application.PayrollRunVarianceResponse.Metric;
import com.workzenhr.modules.payroll.domain.PayrollRun;
import com.workzenhr.modules.payroll.domain.Payslip;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

/**
 * Pure assembly of the run variance report (current vs previous comparable
 * run). Run-level metrics come from the persisted run totals -- the same
 * numbers the cockpit shows -- while the per-employee rows compare the two
 * runs' payslips. Nothing here mutates state or blocks a lifecycle action.
 *
 * <p>Employee rows are the union of both runs' payslips so a joiner and a
 * leaver are both visible. {@code change} is derived from presence plus the
 * gross/net deltas; a row with identical pay is UNCHANGED and stays in the
 * list (sorted last) rather than being silently dropped.
 */
@Component
public class PayrollRunVarianceAssembler {

    static final String NEW = "NEW";
    static final String LEFT = "LEFT";
    static final String CHANGED = "CHANGED";
    static final String UNCHANGED = "UNCHANGED";

    PayrollRunVarianceResponse build(PayrollRun run, List<Payslip> payslips,
                                     PayrollRun previousRun, List<Payslip> previousPayslips) {
        Map<String, Payslip> currentByEmployee = byEmployee(payslips);
        Map<String, Payslip> previousByEmployee = previousRun == null
                ? Map.of() : byEmployee(previousPayslips);
        TreeSet<String> employeeIds = new TreeSet<>(currentByEmployee.keySet());
        employeeIds.addAll(previousByEmployee.keySet());

        List<EmployeeVariance> employees = new ArrayList<>();
        for (String employeeId : employeeIds) {
            Payslip current = currentByEmployee.get(employeeId);
            Payslip previous = previousByEmployee.get(employeeId);
            BigDecimal currentGross = grossOf(current);
            BigDecimal previousGross = grossOf(previous);
            BigDecimal currentNet = netOf(current);
            BigDecimal previousNet = netOf(previous);
            BigDecimal grossDelta = currentGross.subtract(previousGross);
            BigDecimal netDelta = currentNet.subtract(previousNet);
            String change;
            if (current == null) {
                change = LEFT;
            } else if (previous == null) {
                change = NEW;
            } else if (grossDelta.signum() != 0 || netDelta.signum() != 0) {
                change = CHANGED;
            } else {
                change = UNCHANGED;
            }
            employees.add(new EmployeeVariance(employeeId, change,
                    currentGross, previousGross, grossDelta,
                    currentNet, previousNet, netDelta));
        }
        employees.sort(Comparator
                .comparing((EmployeeVariance row) -> row.netDelta().abs())
                .reversed()
                .thenComparing(EmployeeVariance::employeeId));

        return new PayrollRunVarianceResponse(
                run.getId(), run.getPeriodMonth(), run.getPeriodYear(),
                PayrollMapper.runTypeOf(run), run.getPayGroupId(),
                previousRun == null ? null : previousRun.getId(),
                previousRun == null ? null : previousRun.getPeriodMonth(),
                previousRun == null ? null : previousRun.getPeriodYear(),
                Headcount.of(run.getEmployeeCount(), previousRun == null ? null : previousRun.getEmployeeCount()),
                metric(run.getTotalGross(), previousRun, previousRun == null ? null : previousRun.getTotalGross()),
                metric(run.getTotalDeductions(), previousRun, previousRun == null ? null : previousRun.getTotalDeductions()),
                metric(run.getTotalNet(), previousRun, previousRun == null ? null : previousRun.getTotalNet()),
                metric(run.getTotalTds(), previousRun, previousRun == null ? null : previousRun.getTotalTds()),
                metric(run.getEmployerCost(), previousRun, previousRun == null ? null : previousRun.getEmployerCost()),
                List.copyOf(employees));
    }

    /** Explicit previous-run branch: a null stored total is zero, not "no comparison". */
    private static Metric metric(BigDecimal current, PayrollRun previousRun, BigDecimal previousValue) {
        if (previousRun == null) {
            return Metric.of(current, null);
        }
        return Metric.of(current, previousValue == null ? BigDecimal.ZERO : previousValue);
    }

    private static Map<String, Payslip> byEmployee(List<Payslip> payslips) {
        Map<String, Payslip> byEmployee = new LinkedHashMap<>();
        if (payslips == null) {
            return byEmployee;
        }
        for (Payslip payslip : payslips) {
            if (payslip != null && payslip.getEmployeeId() != null) {
                byEmployee.put(payslip.getEmployeeId(), payslip);
            }
        }
        return byEmployee;
    }

    private static BigDecimal grossOf(Payslip payslip) {
        return payslip == null ? BigDecimal.ZERO : PayrollMapper.zeroIfNull(payslip.getGross());
    }

    private static BigDecimal netOf(Payslip payslip) {
        return payslip == null ? BigDecimal.ZERO : PayrollMapper.zeroIfNull(payslip.getNet());
    }
}
