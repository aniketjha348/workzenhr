package com.workzenhr.modules.payroll.calculators;

import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.assertMoney;
import static com.workzenhr.modules.payroll.calculators.CalculatorAssertions.bd;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.workzenhr.modules.payroll.calculators.StatutoryExportEcr.EcrRow;
import com.workzenhr.modules.payroll.calculators.StatutoryExportEcr.EcrTotals;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Golden tests for {@link StatutoryExportEcr}. The pinned shape is
 * WorkZenHR's documented 12-field ECR layout (see the builder javadoc —
 * delimiter/format UNCERTAIN in source docs, so these goldens pin OUR format,
 * not a verified EPFO upload file).
 *
 * <p>Field order: identifier, name, gross, pfWages, epsWages, edliWages,
 * pfEmployee, epsContribution, employerPfNet, edli, ncpDays, refCode.</p>
 */
class StatutoryExportEcrTest {

    private static EcrRow asha() {
        // EPS: 8.33% of 15000 = 1249.50 -> engine round 1250; ER net = 1800-1250 = 550.
        return EcrRow.of("100000000001", "MH/BAN/12345/0001", "Asha Rao",
                bd(30000), bd(15000), bd(15000), bd(1800), bd(1800), bd(1250), bd(75),
                bd(30), 30);
    }

    private static EcrRow vikram() {
        // Half day unpaid: NCP = 30 - 29.5 = 0.5. ER net = 2520-1250 = 1270.
        return EcrRow.of("100000000002", null, "Vikram Shah",
                bd(21000), bd(21000), bd(15000), bd(2520), bd(2520), bd(1250), bd(75),
                bd("29.5"), 30);
    }

    @Test
    void goldenDefaultDelimiterSortedByUan() {
        // Input deliberately reversed: output must sort by identifier ascending.
        String text = StatutoryExportEcr.build(List.of(vikram(), asha()));
        assertEquals(
                "100000000001#~#Asha Rao#~#30000#~#15000#~#15000#~#15000#~#1800#~#1250#~#550#~#75#~#0#~#\r\n"
                        + "100000000002#~#Vikram Shah#~#21000#~#21000#~#15000#~#15000#~#2520#~#1250#~#1270#~#75#~#0.5#~#\r\n",
                text);
    }

    @Test
    void goldenCustomDelimiter() {
        String text = StatutoryExportEcr.build(List.of(asha()), "||");
        assertEquals(
                "100000000001||Asha Rao||30000||15000||15000||15000||1800||1250||550||75||0||\r\n",
                text);
    }

    @Test
    void blankDelimiterFallsBackToDefault() {
        assertEquals(StatutoryExportEcr.build(List.of(asha())),
                StatutoryExportEcr.build(List.of(asha()), "  "));
        assertEquals(StatutoryExportEcr.build(List.of(asha())),
                StatutoryExportEcr.build(List.of(asha()), null));
    }

    @Test
    void pfNumberIsIdentifierWhenUanBlankAndExplicitEdliWagesAndRefCodeWin() {
        EcrRow row = new EcrRow("", "MH/BAN/999/77", "Meena Iyer",
                bd(25000), bd(15000), bd(15000), bd(12000),
                bd(1800), bd(1800), bd(1250), bd(75), bd(26), 30, "REF9");
        assertEquals("MH/BAN/999/77#~#Meena Iyer#~#25000#~#15000#~#15000#~#12000#~#1800#~#1250#~#550#~#75#~#4#~#REF9\r\n",
                StatutoryExportEcr.build(List.of(row)));
    }

    @Test
    void nullMoneyAndNullEpsSplitRenderZeroAndFullEmployerPf() {
        EcrRow row = EcrRow.of("100000000009", null, null,
                null, null, null, null, null, null, null,
                null, null);
        assertEquals("100000000009#~##~#0#~#0#~#0#~#0#~#0#~#0#~#0#~#0#~#0#~#\r\n",
                StatutoryExportEcr.build(List.of(row)));
    }

    @Test
    void delimiterAndNewlinesInTextFieldsAreSanitised() {
        EcrRow row = EcrRow.of("100000000010", null, "A#~#B\nC  D",
                bd(100), bd(100), bd(100), bd(12), bd(12), bd(8), bd(1), bd(30), 30);
        assertEquals("100000000010#~#A B C D#~#100#~#100#~#100#~#100#~#12#~#8#~#4#~#1#~#0#~#\r\n",
                StatutoryExportEcr.build(List.of(row)));
    }

    @Test
    void epsSplitLargerThanEmployerPfIsFlooredAtZero() {
        EcrRow row = EcrRow.of("100000000011", null, "Over Split",
                bd(15000), bd(15000), bd(15000), bd(1800), bd(1000), bd(1250), bd(75),
                bd(30), 30);
        assertMoney("0", StatutoryExportEcr.employerPfNet(row));
        assertEquals("100000000011#~#Over Split#~#15000#~#15000#~#15000#~#15000#~#1800#~#1250#~#0#~#75#~#0#~#\r\n",
                StatutoryExportEcr.build(List.of(row)));
    }

    @Test
    void ncpDaysFloorsAtZeroWhenPaidExceedsWorking() {
        EcrRow row = EcrRow.of("100000000012", null, "Extra Day",
                bd(15000), bd(15000), bd(15000), bd(1800), bd(1800), bd(1250), bd(75),
                bd(31), 30);
        assertMoney("0", StatutoryExportEcr.ncpDays(row));
    }

    @Test
    void emptyAndNullInputYieldEmptyString() {
        assertEquals("", StatutoryExportEcr.build(List.of()));
        assertEquals("", StatutoryExportEcr.build(null));
        EcrTotals totals = StatutoryExportEcr.totals(null);
        assertEquals(0, totals.employeeCount());
        assertMoney("0", totals.pfEmployee());
    }

    @Test
    void totalsSumBothEmployerShapes() {
        EcrTotals totals = StatutoryExportEcr.totals(List.of(asha(), vikram()));
        assertEquals(2, totals.employeeCount());
        assertMoney("51000", totals.gross());
        assertMoney("4320", totals.pfEmployee());
        assertMoney("2500", totals.epsContribution());
        assertMoney("1820", totals.employerPfNet());
        assertMoney("4320", totals.employerPf());
        assertMoney("150", totals.edli());
    }
}
