package com.workzenhr.modules.employees.api;
import com.workzenhr.modules.auth.application.CurrentUserProvider;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.modules.employees.application.EmployeeCreateRequest;
import com.workzenhr.modules.employees.application.EmployeeDetailResponse;
import com.workzenhr.modules.employees.application.EmployeeEnvelopeResponse;
import com.workzenhr.modules.employees.application.EmployeeExportFilters;
import com.workzenhr.modules.employees.application.EmployeeImportExportService;
import com.workzenhr.modules.employees.application.EmployeeLifecycleService;
import com.workzenhr.modules.employees.application.EmployeeListQuery;
import com.workzenhr.modules.employees.application.EmployeeListResponse;
import com.workzenhr.modules.employees.application.EmployeeOptionsQuery;
import com.workzenhr.modules.employees.application.EmployeeOptionsResponse;
import com.workzenhr.modules.employees.application.EmployeeHistoryDTO;
import com.workzenhr.modules.employees.application.EmployeePatchRequest;
import com.workzenhr.modules.employees.application.EmployeeService;
import com.workzenhr.modules.employees.application.EmployeeStatusActionRequest;
import com.workzenhr.modules.employees.application.ImportResultResponse;
import com.workzenhr.modules.employees.application.PasswordResetResponse;
import com.workzenhr.modules.employees.application.RehireRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Real paths from src/app/api/v1/tenant/employees/** (thin stubs in TS,
 * implementations in modules/employees/api/employees/**). One method per TS
 * route; tenant/actor context comes from {@link EmployeeActorContextResolver}
 * (session/tenant-context first, legacy headers only as fallback),
 * permission + maintenance gates belong to the service/impl or
 * the future security layer.
 */
@RestController
@RequestMapping("/api/v1/tenant/employees")
public class EmployeeController {
    private static final String READ = "employees:read";

    private static final String WRITE = "employees:write";


    private static final long MAX_IMPORT_BYTES = 2L * 1024 * 1024;

    private final EmployeeService employeeService;
    private final EmployeeLifecycleService lifecycleService;
    private final EmployeeImportExportService importExportService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public EmployeeController(EmployeeService employeeService,
                              EmployeeLifecycleService lifecycleService,
                              EmployeeImportExportService importExportService,
                              EmployeeActorContextResolver actorContextResolver,
                              CurrentUserProvider currentUserProvider) {
        this.employeeService = employeeService;
        this.lifecycleService = lifecycleService;
        this.importExportService = importExportService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/employees — paginated directory (employees:read). */
    @GetMapping
    public ApiResponse<EmployeeListResponse> listEmployees(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String employmentType,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        currentUserProvider.requireTenantUser(READ);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        EmployeeListQuery query = new EmployeeListQuery(search, departmentId, status, employmentType, sort, direction, page, pageSize);
        return ApiResponse.ok(employeeService.listEmployees(ctx, query));
    }

    /** POST /api/v1/tenant/employees — create (employees:write), 201 like TS. */
    @PostMapping
    public ResponseEntity<ApiResponse<EmployeeEnvelopeResponse>> createEmployee(
            @Valid @RequestBody EmployeeCreateRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        EmployeeEnvelopeResponse created = new EmployeeEnvelopeResponse(employeeService.createEmployee(ctx, body));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    /** GET /api/v1/tenant/employees/options — cheap picker rows (employees:read), salary-free. */
    @GetMapping("/options")
    public ApiResponse<EmployeeOptionsResponse> listEmployeeOptions(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer limit) {
        currentUserProvider.requireTenantUser(READ);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(employeeService.listEmployeeOptions(ctx, new EmployeeOptionsQuery(search, status, limit)));
    }

    /**
     * GET /api/v1/tenant/employees/export — CSV download (employees:read).
     * Mirrors the TS NextResponse text/csv body, so this route intentionally
     * does not wrap the payload in ApiResponse.
     */
    @GetMapping(value = "/export", produces = "text/csv")
    public ResponseEntity<String> exportEmployees(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String employmentType) {
        currentUserProvider.requireTenantUser(READ);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        String csv = importExportService.exportEmployeesCsv(ctx, new EmployeeExportFilters(search, departmentId, status, employmentType));
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"employees.csv\"")
                .body(csv);
    }

    /** POST /api/v1/tenant/employees/import — multipart CSV (employees:write), field "file", max 2 MB. */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ImportResultResponse> importEmployees(
            @RequestParam("file") MultipartFile file) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Upload a CSV file in the 'file' form field.");
        }
        if (file.getSize() > MAX_IMPORT_BYTES) {
            throw new BusinessException("The CSV file must be under 2 MB.");
        }
        try {
            String text = new String(file.getBytes(), StandardCharsets.UTF_8);
            return ApiResponse.ok(importExportService.importEmployees(ctx, text));
        } catch (IOException e) {
            throw new BusinessException("Could not read the uploaded CSV file.");
        }
    }

    /** GET /api/v1/tenant/employees/[id] — full profile (employees:read). */
    @GetMapping("/{id}")
    public ApiResponse<EmployeeDetailResponse> getEmployeeDetail(
            @PathVariable String id) {
        currentUserProvider.requireTenantUser(READ);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(employeeService.getEmployeeDetail(ctx, id));
    }

    /** PATCH /api/v1/tenant/employees/[id] — partial update (employees:write). */
    @PatchMapping("/{id}")
    public ApiResponse<EmployeeEnvelopeResponse> patchEmployee(
            @PathVariable String id,
            @Valid @RequestBody EmployeePatchRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(new EmployeeEnvelopeResponse(employeeService.patchEmployee(ctx, id, body)));
    }

    /** DELETE /api/v1/tenant/employees/[id] — soft delete (employees:write); POST /restore undoes it. */
    @DeleteMapping("/{id}")
    public ApiResponse<EmployeeEnvelopeResponse> deleteEmployee(
            @PathVariable String id) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(new EmployeeEnvelopeResponse(lifecycleService.deleteEmployee(ctx, id)));
    }

    /** POST /api/v1/tenant/employees/[id]/status — lifecycle actions (employees:write). */
    @PostMapping("/{id}/status")
    public ApiResponse<EmployeeEnvelopeResponse> updateEmployeeStatus(
            @PathVariable String id,
            @Valid @RequestBody EmployeeStatusActionRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(new EmployeeEnvelopeResponse(lifecycleService.updateEmployeeStatus(ctx, id, body)));
    }

    /** POST /api/v1/tenant/employees/[id]/restore — undo soft delete (employees:write). */
    @PostMapping("/{id}/restore")
    public ApiResponse<EmployeeEnvelopeResponse> restoreEmployee(
            @PathVariable String id) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(new EmployeeEnvelopeResponse(lifecycleService.restoreEmployee(ctx, id)));
    }

    /** POST /api/v1/tenant/employees/[id]/rehire — new record linked to the EXITED source (employees:write, V15), 201. */
    @PostMapping("/{id}/rehire")
    public ResponseEntity<ApiResponse<EmployeeEnvelopeResponse>> rehireEmployee(
            @PathVariable String id,
            @Valid @RequestBody RehireRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        EmployeeEnvelopeResponse created = new EmployeeEnvelopeResponse(employeeService.rehireEmployee(ctx, id, body));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    /** GET /api/v1/tenant/employees/[id]/history — effective-dated field changes (employees:read, V15). */
    @GetMapping("/{id}/history")
    public ApiResponse<List<EmployeeHistoryDTO>> listEmployeeHistory(
            @PathVariable String id) {
        currentUserProvider.requireTenantUser(READ);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(employeeService.listEmployeeHistory(ctx, id));
    }

    /** POST /api/v1/tenant/employees/[id]/reset-password — temporary password for the linked login (employees:write). */
    @PostMapping("/{id}/reset-password")
    public ApiResponse<PasswordResetResponse> resetEmployeePassword(
            @PathVariable String id) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(lifecycleService.resetEmployeePassword(ctx, id));
    }
}
