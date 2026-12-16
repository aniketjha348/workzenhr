package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.workzenhr.common.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Wave V6 golden tests for {@link SettlementManualLinesCsvParser}: the
 * stateless CSV -> ManualSettlementLine transform behind
 * {@code POST /payroll/runs/settlement-lines/import-csv}. Mirrors the
 * employees-import conventions (header = row 1, per-row errors collected,
 * whole-request 400 for empty/header-only/missing-column/over-cap files).
 */
class SettlementManualLinesCsvParserTest {

    private final SettlementManualLinesCsvParser parser = new SettlementManualLinesCsvParser();

    private static PayrollRunCreateRequest.ManualSettlementLine lineAt(
            SettlementManualLinesImportResponse result, int index) {
        return result.lines().get(index);
    }

    @Test
    void goldenParseCanonicalHeaderBlanksBecomeNullAndZeroIsSupplied() {
        SettlementManualLinesImportResponse result = parser.parse(String.join("\n",
                "employeeId,noticePay,gratuity,reimbursement,advances,otherCredits,recoveries,statutoryDeductions",
                "emp-1,3000,9000,,,1200,300,700",
                "emp-2,,0,,,,,"));

        assertThat(result.imported()).isEqualTo(2);
        assertThat(result.errors()).isEmpty();

        PayrollRunCreateRequest.ManualSettlementLine first = lineAt(result, 0);
        assertThat(first.employeeId()).isEqualTo("emp-1");
        assertThat(first.noticePay()).isEqualByComparingTo("3000");
        assertThat(first.gratuity()).isEqualByComparingTo("9000");
        assertThat(first.reimbursement()).isNull();
        assertThat(first.advances()).isNull();
        assertThat(first.otherCredits()).isEqualByComparingTo("1200");
        assertThat(first.recoveries()).isEqualByComparingTo("300");
        assertThat(first.statutoryDeductions()).isEqualByComparingTo("700");

        PayrollRunCreateRequest.ManualSettlementLine second = lineAt(result, 1);
        assertThat(second.employeeId()).isEqualTo("emp-2");
        assertThat(second.noticePay()).isNull();
        // An explicit 0 is supplied (>= 0), distinct from a blank null.
        assertThat(second.gratuity()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void headerNamesAreCaseInsensitiveOrderFreeAndUnknownColumnsIgnored() {
        SettlementManualLinesImportResponse result = parser.parse(String.join("\n",
                "Note,GRATUITY,EmployeeId,NOTICEPAY",
                "ignored,9000,emp-1,3000"));

        assertThat(result.errors()).isEmpty();
        assertThat(result.imported()).isEqualTo(1);
        PayrollRunCreateRequest.ManualSettlementLine line = lineAt(result, 0);
        assertThat(line.employeeId()).isEqualTo("emp-1");
        assertThat(line.noticePay()).isEqualByComparingTo("3000");
        assertThat(line.gratuity()).isEqualByComparingTo("9000");
        assertThat(line.reimbursement()).isNull();
        assertThat(line.statutoryDeductions()).isNull();
    }

    @Test
    void quotedFieldsCarryCommasQuotesAndGroupedNumbersAreRejected() {
        SettlementManualLinesImportResponse result = parser.parse(String.join("\n",
                "employeeId,noticePay,gratuity",
                "\"emp-1\",\"100.50\",9000",
                "\"a,b\",,",
                "emp-3,\"1,000\","));

        // Row 2: quoted id + quoted decimal parse cleanly.
        // Row 3: the quoted comma stays inside employeeId.
        // Row 4: numbers are plain decimals — "1,000" is NOT grouped to 1000.
        assertThat(result.imported()).isEqualTo(2);
        assertThat(lineAt(result, 0).employeeId()).isEqualTo("emp-1");
        assertThat(lineAt(result, 0).noticePay()).isEqualByComparingTo("100.50");
        assertThat(lineAt(result, 1).employeeId()).isEqualTo("a,b");

        assertThat(result.errors()).hasSize(1);
        assertThat(result.errors().get(0).row()).isEqualTo(4);
        assertThat(result.errors().get(0).field()).isEqualTo("noticePay");
        assertThat(result.errors().get(0).message()).contains("1,000");
    }

    @Test
    void parseCsvHandlesEscapedQuotesEmbeddedNewlinesAndBom() {
        List<List<String>> rows = SettlementManualLinesCsvParser.parseCsv(
                "\uFEFFemployeeId,noticePay\r\n\"say \"\"hi\"\"\",1\r\n\"line1\nline2\",2");
        assertThat(rows).containsExactly(
                List.of("employeeId", "noticePay"),
                List.of("say \"hi\"", "1"),
                List.of("line1\nline2", "2"));
    }

    @Test
    void missingEmployeeIdColumnIsWholeRequest400NotRowError() {
        assertThatThrownBy(() -> parser.parse("noticePay,gratuity\n3000,9000"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.errorCode()).isEqualTo("VALIDATION_FAILED");
                    assertThat(error.getMessage()).contains("employeeId");
                });
    }

    @Test
    void rowErrorsAreCollectedAndValidRowsStillPass() {
        SettlementManualLinesImportResponse result = parser.parse(String.join("\n",
                "employeeId,noticePay,gratuity,recoveries",
                "emp-ok,100,,",            // row 2: valid
                ",100,,",                   // row 3: missing employeeId
                "emp-neg,,-5,",             // row 4: negative gratuity
                "emp-nan,,,abc",            // row 5: non-numeric recoveries
                "emp-multi,-1,-2,",         // row 6: two bad fields, two errors
                "emp-ok2,,50,"));           // row 7: valid again after failures

        assertThat(result.imported()).isEqualTo(2);
        assertThat(result.lines()).extracting(PayrollRunCreateRequest.ManualSettlementLine::employeeId)
                .containsExactly("emp-ok", "emp-ok2");

        assertThat(result.errors()).hasSize(5);
        assertThat(result.errors().get(0).row()).isEqualTo(3);
        assertThat(result.errors().get(0).field()).isEqualTo("employeeId");
        assertThat(result.errors().get(1).row()).isEqualTo(4);
        assertThat(result.errors().get(1).field()).isEqualTo("gratuity");
        assertThat(result.errors().get(1).message()).contains(">= 0");
        assertThat(result.errors().get(2).row()).isEqualTo(5);
        assertThat(result.errors().get(2).field()).isEqualTo("recoveries");
        assertThat(result.errors().get(2).message()).contains("abc");
        assertThat(result.errors().get(3).row()).isEqualTo(6);
        assertThat(result.errors().get(3).field()).isEqualTo("noticePay");
        assertThat(result.errors().get(4).row()).isEqualTo(6);
        assertThat(result.errors().get(4).field()).isEqualTo("gratuity");
    }

    @Test
    void duplicateEmployeeKeepsFirstAcceptedRowAndErrorsLaterRows() {
        SettlementManualLinesImportResponse result = parser.parse(String.join("\n",
                "employeeId,noticePay",
                "emp-1,3000",
                "emp-2,100",
                "emp-1,9999"));

        assertThat(result.imported()).isEqualTo(2);
        assertThat(lineAt(result, 0).noticePay()).isEqualByComparingTo("3000");
        assertThat(result.errors()).hasSize(1);
        assertThat(result.errors().get(0).row()).isEqualTo(4);
        assertThat(result.errors().get(0).field()).isEqualTo("employeeId");
        assertThat(result.errors().get(0).message()).contains("Duplicate").contains("emp-1");
    }

    @Test
    void rejectedFirstAttemptDoesNotBlockLaterCleanRowForSameEmployee() {
        // Duplicates are judged against accepted rows only (employees-import
        // taken-set semantics): the negative first attempt is dropped, so the
        // clean later row for the same employee is kept, not a duplicate.
        SettlementManualLinesImportResponse result = parser.parse(String.join("\n",
                "employeeId,noticePay",
                "emp-1,-5",
                "emp-1,3000"));

        assertThat(result.imported()).isEqualTo(1);
        assertThat(lineAt(result, 0).noticePay()).isEqualByComparingTo("3000");
        assertThat(result.errors()).hasSize(1);
        assertThat(result.errors().get(0).field()).isEqualTo("noticePay");
    }

    @Test
    void headerOnlyAndEmptyFilesAreWholeRequest400() {
        // Decision (documented on the parser): header-only reads as "no data
        // rows" 400, mirroring the employees import refusal — not a 200 with
        // an empty lines list.
        assertThatThrownBy(() -> parser.parse("employeeId,noticePay"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("no data rows");
                });
        assertThatThrownBy(() -> parser.parse("employeeId,noticePay\r\n"))
                .isInstanceOfSatisfying(BusinessException.class, error ->
                        assertThat(error.status()).isEqualTo(400));
        assertThatThrownBy(() -> parser.parse(null))
                .isInstanceOfSatisfying(BusinessException.class, error ->
                        assertThat(error.status()).isEqualTo(400));
        assertThatThrownBy(() -> parser.parse(""))
                .isInstanceOfSatisfying(BusinessException.class, error ->
                        assertThat(error.status()).isEqualTo(400));
        assertThatThrownBy(() -> parser.parse("  \n"))
                .isInstanceOfSatisfying(BusinessException.class, error ->
                        assertThat(error.status()).isEqualTo(400));
    }

    @Test
    void moreThan1000DataRowsIs400AndExactly1000Passes() {
        String thousand = csvOf(1000);
        assertThat(parser.parse(thousand).imported()).isEqualTo(1000);

        assertThatThrownBy(() -> parser.parse(csvOf(1001)))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.getMessage()).contains("1000");
                });
    }

    private static String csvOf(int dataRows) {
        String body = IntStream.rangeClosed(1, dataRows)
                .mapToObj(i -> "emp-" + i + ",1")
                .collect(Collectors.joining("\n"));
        return "employeeId,noticePay\n" + body;
    }

    @Test
    void crlfLineEndingsParseAndRowNumbersStayAligned() {
        SettlementManualLinesImportResponse result = parser.parse(
                "employeeId,noticePay\r\nemp-1,3000\r\nemp-2,-1\r\nemp-3,50\r\n");

        assertThat(result.imported()).isEqualTo(2);
        assertThat(result.errors()).hasSize(1);
        assertThat(result.errors().get(0).row()).isEqualTo(3);
        assertThat(result.errors().get(0).field()).isEqualTo("noticePay");
    }

    @Test
    void allBlankRowsAreSkippedWithoutRenumberingFollowingRows() {
        SettlementManualLinesImportResponse result = parser.parse(String.join("\n",
                "employeeId,noticePay",
                "emp-1,3000",
                ",,",
                "emp-2,-1",
                "emp-3,50"));

        assertThat(result.imported()).isEqualTo(2);
        assertThat(result.errors()).hasSize(1);
        assertThat(result.errors().get(0).row()).isEqualTo(4);
    }

    @Test
    void shortRowsReadMissingTrailingCellsAsNull() {
        SettlementManualLinesImportResponse result = parser.parse(String.join("\n",
                "employeeId,noticePay,gratuity,recoveries",
                "emp-1,3000"));

        assertThat(result.errors()).isEmpty();
        PayrollRunCreateRequest.ManualSettlementLine line = lineAt(result, 0);
        assertThat(line.noticePay()).isEqualByComparingTo("3000");
        assertThat(line.gratuity()).isNull();
        assertThat(line.recoveries()).isNull();
    }

    @Test
    void responseImportedAlwaysEqualsLineCount() {
        SettlementManualLinesImportResponse result = new SettlementManualLinesImportResponse(
                List.of(), List.of(), 99);
        assertThat(result.imported()).isZero();
        assertThat(result.lines()).isEmpty();
        assertThat(result.errors()).isEmpty();
    }
}
