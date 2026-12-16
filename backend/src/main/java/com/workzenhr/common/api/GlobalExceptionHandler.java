package com.workzenhr.common.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.platform.tenant.ApiErrorRecorder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Global error envelope mapping (master prompt §10: consistent envelopes,
 * stable codes, no leaked internals).
 *
 * <ul>
 *   <li>{@link BusinessException} → its own status and {@code errorCode}
 *       (legacy message-only instances: 400, code {@code null}).</li>
 *   <li>Validation failures (body binding, method/parameter constraints,
 *       malformed JSON, bad parameter types, missing parameters/headers/
 *       multipart parts) → 400 {@code VALIDATION_FAILED}.</li>
 *   <li>Wrong verb / media type / unknown path → 405 / 415 / 404 with the
 *       matching stable code, never a 500. An upload over the multipart
 *       size limit → 413 {@code PAYLOAD_TOO_LARGE} (Task 12 Q4).</li>
 *   <li>Database constraint and optimistic-lock races → 409 {@code CONFLICT}
 *       with a generic message (the SQL detail stays in the server log).</li>
 *   <li>Any other {@link Exception} → 500 {@code INTERNAL_ERROR} with the
 *       fixed message {@code "Internal server error"}; the real exception
 *       is logged server-side and never appears in the body.</li>
 * </ul>
 *
 * <p>Why the Spring MVC exceptions are listed explicitly: this advice's
 * catch-all {@code Exception} handler runs before Spring's
 * {@code DefaultHandlerExceptionResolver}, so without these mappings a
 * malformed JSON body or an out-of-range {@code @RequestParam} answered
 * {@code 500 INTERNAL_ERROR} instead of {@code 400}. Client mistakes must
 * never look like server faults.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Optional monitoring sink (platformadmin ring buffer); null in unit-test wiring. */
    private ApiErrorRecorder apiErrorRecorder;

    @Autowired(required = false)
    public void setApiErrorRecorder(ApiErrorRecorder apiErrorRecorder) {
        this.apiErrorRecorder = apiErrorRecorder;
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Object>> handleBusiness(BusinessException ex) {
        int status = ex.status() >= 100 && ex.status() <= 599 ? ex.status() : 400;
        return ResponseEntity.status(status)
                .body(ApiResponse.fail(ex.errorCode(), ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Object>> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("; "));
        if (message.isBlank()) {
            message = "Validation failed";
        }
        return badRequest(message);
    }

    /** Class-level {@code @Validated} method validation ({@code @Min}/{@code @Max} on parameters). */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Object>> handleConstraintViolation(ConstraintViolationException ex) {
        String message = ex.getConstraintViolations() == null ? "" : ex.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining("; "));
        if (message.isBlank()) {
            message = "Validation failed";
        }
        return badRequest(message);
    }

    /** Spring 6.1+ built-in controller method validation. */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Object>> handleHandlerMethodValidation(
            HandlerMethodValidationException ex) {
        String message = ex.getAllErrors().stream()
                .map(error -> error.getDefaultMessage())
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining("; "));
        if (message.isBlank()) {
            message = "Validation failed";
        }
        return badRequest(message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Object>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        // Deliberately generic: the parser detail can echo request content.
        return badRequest("Malformed request body.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Object>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String name = ex.getName() == null ? "parameter" : ex.getName();
        return badRequest("Invalid value for '" + name + "'.");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Object>> handleMissingParameter(
            MissingServletRequestParameterException ex) {
        return badRequest("Missing required parameter '" + ex.getParameterName() + "'.");
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiResponse<Object>> handleMissingHeader(MissingRequestHeaderException ex) {
        return badRequest("Missing required header '" + ex.getHeaderName() + "'.");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiResponse<Object>> handleMissingRequestPart(
            MissingServletRequestPartException ex) {
        // Multipart POST without the required file part (e.g. tax-certificate
        // import without `file`) — a client mistake like a missing parameter,
        // never the catch-all 500 (fix round 1, Task 12).
        return badRequest("Missing required file part '" + ex.getRequestPartName() + "'.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Object>> handleIllegalArgument(IllegalArgumentException ex) {
        return badRequest(ex.getMessage() == null ? "Validation failed" : ex.getMessage());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Object>> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(405)
                .body(ApiResponse.fail(ErrorCodes.METHOD_NOT_ALLOWED,
                        "HTTP method " + ex.getMethod() + " is not supported for this resource."));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Object>> handleMediaType(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(415)
                .body(ApiResponse.fail(ErrorCodes.UNSUPPORTED_MEDIA_TYPE,
                        "Unsupported content type."));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Object>> handleMaxUploadSizeExceeded(
            MaxUploadSizeExceededException ex) {
        // Multipart limit (application.yml: file 5MB / request 10MB) — a
        // client-size mistake, never a 500. The exception detail (exact
        // limit) stays server-side, mirroring the media-type mapping.
        return ResponseEntity.status(413)
                .body(ApiResponse.fail(ErrorCodes.PAYLOAD_TOO_LARGE,
                        "Uploaded file is too large."));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Object>> handleNoResource(NoResourceFoundException ex) {
        return ResponseEntity.status(404)
                .body(ApiResponse.fail(ErrorCodes.NOT_FOUND, "Resource not found."));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Object>> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Database constraint rejected a write: {}", ex.getMostSpecificCause().getMessage());
        return ResponseEntity.status(409)
                .body(ApiResponse.fail(ErrorCodes.CONFLICT,
                        "The request conflicts with existing data."));
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse<Object>> handleOptimisticLock(OptimisticLockingFailureException ex) {
        return ResponseEntity.status(409)
                .body(ApiResponse.fail(ErrorCodes.CONFLICT,
                        "The record was changed by someone else. Reload and retry."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleUnexpected(Exception ex) {
        log.error("Unhandled exception while handling request", ex);
        recordUnexpected(ex);
        return ResponseEntity.internalServerError()
                .body(ApiResponse.fail(ErrorCodes.INTERNAL_ERROR, "Internal server error"));
    }

    /**
     * Feeds the platform monitoring screen's recent-errors list (method, path,
     * short message). Best-effort: a recorder failure never changes the
     * response and the raw exception detail stays server-side.
     */
    private void recordUnexpected(Exception ex) {
        if (apiErrorRecorder == null) {
            return;
        }
        try {
            String method = "";
            String path = "";
            RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
            if (attributes instanceof ServletRequestAttributes servletAttributes) {
                HttpServletRequest request = servletAttributes.getRequest();
                method = request.getMethod();
                path = request.getRequestURI();
            }
            String message = ex == null || ex.getMessage() == null || ex.getMessage().isBlank()
                    ? ex == null ? "Unknown error" : ex.getClass().getSimpleName()
                    : ex.getMessage();
            apiErrorRecorder.record(method, path, "INTERNAL", message);
        } catch (RuntimeException ignored) {
            // Recording is observability only — never break the error response.
        }
    }

    private static ResponseEntity<ApiResponse<Object>> badRequest(String message) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(ErrorCodes.VALIDATION_FAILED, message));
    }
}
