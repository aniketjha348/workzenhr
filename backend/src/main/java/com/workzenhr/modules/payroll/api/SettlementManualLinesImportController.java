package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.SettlementManualLinesCsvParser;
import com.workzenhr.modules.payroll.application.SettlementManualLinesImportResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Wave V6: stateless CSV import transform for FINAL_SETTLEMENT manual
 * settlement lines.
 *
 * <p>{@code POST /api/v1/tenant/payroll/runs/settlement-lines/import-csv}
 * takes the raw CSV text as the request body ({@code text/csv} or
 * {@code text/plain}) and returns
 * {@code {lines, errors[{row, field, message}], imported}} — the valid
 * rows as {@code manualSettlementLines} entries plus one error entry per
 * rejected field/row (header is row 1). Nothing is persisted and no
 * payroll run is touched: the frontend sends the returned {@code lines}
 * verbatim in the {@code manualSettlementLines} field of the
 * FINAL_SETTLEMENT create-run payload, where the existing facade
 * validation and merge semantics apply.
 *
 * <p>Gated on {@code payroll:process} — the same permission as payroll-run
 * creation, since the lines only ever feed a run the caller could create.
 * Whole-request problems (empty/header-only file, missing
 * {@code employeeId} column, more than 1000 data rows) are 400s; see
 * {@link SettlementManualLinesCsvParser} for the full CSV contract.
 *
 * <p>Wave W6 adds a multipart variant of the same endpoint
 * ({@code POST .../import-csv/upload}, form field {@code file}) for clients
 * that prefer a real file upload over a raw text body. Both variants decode
 * to the same text and delegate to the same
 * {@link SettlementManualLinesCsvParser#parse(String)}, so the response
 * envelope and every parser whole-request 400 are identical.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/runs/settlement-lines")
public class SettlementManualLinesImportController {

    private static final String PROCESS = "payroll:process";

    /** Documented cap for the multipart variant: files over 1 MB are refused with 400 before parsing. */
    private static final long MAX_CSV_BYTES = 1024L * 1024L;

    private final SettlementManualLinesCsvParser settlementManualLinesCsvParser;
    private final CurrentUserProvider currentUserProvider;

    public SettlementManualLinesImportController(
            SettlementManualLinesCsvParser settlementManualLinesCsvParser,
            CurrentUserProvider currentUserProvider) {
        this.settlementManualLinesCsvParser = settlementManualLinesCsvParser;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping(value = "/import-csv",
            consumes = {MediaType.TEXT_PLAIN_VALUE, "text/csv"})
    public ApiResponse<SettlementManualLinesImportResponse> importSettlementLinesCsv(
            @RequestBody(required = false) String csvText) {
        currentUserProvider.requireTenantUser(PROCESS);
        return ApiResponse.ok(settlementManualLinesCsvParser.parse(csvText));
    }

    /**
     * POST /api/v1/tenant/payroll/runs/settlement-lines/import-csv/upload
     * (Wave W6) — multipart variant of {@link #importSettlementLinesCsv}:
     * consumes {@code multipart/form-data} with the CSV in the {@code file}
     * field, decodes it as UTF-8 (a leading BOM is stripped by the parser,
     * exactly as on the raw-body variant) and delegates to the same parser,
     * so the {@code {lines, errors, imported}} response and the parser's
     * whole-request 400s (missing {@code employeeId} column, header-only,
     * more than 1000 data rows) are unchanged.
     *
     * <p>The filename extension is <em>not</em> enforced — content is king:
     * the parser validates the header row, so a file named anything (or
     * nothing) parses the same. Guards run after the
     * {@code payroll:process} gate and before parsing: an empty file is a
     * 400 {@code VALIDATION_FAILED} ("CSV file is empty.") and a file over
     * {@value #MAX_CSV_BYTES} bytes (1 MB) is a 400
     * {@code VALIDATION_FAILED}, checked via {@code getSize()} before the
     * bytes are read.
     */
    @PostMapping(value = "/import-csv/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<SettlementManualLinesImportResponse> importSettlementLinesCsvUpload(
            @RequestParam("file") MultipartFile file) {
        currentUserProvider.requireTenantUser(PROCESS);
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "CSV file is empty.");
        }
        if (file.getSize() > MAX_CSV_BYTES) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "CSV files are limited to 1 MB.");
        }
        try {
            String csvText = new String(file.getBytes(), StandardCharsets.UTF_8);
            return ApiResponse.ok(settlementManualLinesCsvParser.parse(csvText));
        } catch (IOException e) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Could not read the uploaded CSV file.");
        }
    }
}
