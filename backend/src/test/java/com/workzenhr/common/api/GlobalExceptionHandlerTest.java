package com.workzenhr.common.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Client mistakes must answer 4xx with the shared envelope — never a 500.
 * Guards the regression where the catch-all {@code Exception} handler
 * (which runs before Spring's DefaultHandlerExceptionResolver) turned
 * malformed JSON, bad parameter types and wrong verbs into internal errors.
 */
class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void malformedJsonBodyIsA400Not500() throws Exception {
        mockMvc.perform(post("/probe/body")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ this is not json "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error").value("Malformed request body."));
    }

    @Test
    void wrongParameterTypeIsA400() throws Exception {
        mockMvc.perform(get("/probe/page").param("page", "not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error").value("Invalid value for 'page'."));
    }

    @Test
    void missingRequiredParameterIsA400() throws Exception {
        mockMvc.perform(get("/probe/required"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error").value("Missing required parameter 'name'."));
    }

    @Test
    void wrongVerbIsA405WithStableCode() throws Exception {
        mockMvc.perform(post("/probe/only-get"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.METHOD_NOT_ALLOWED));
    }

    @Test
    void unsupportedContentTypeIsA415() throws Exception {
        mockMvc.perform(post("/probe/body")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("plain text"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void maxUploadSizeExceededIsA413Envelope() throws Exception {
        mockMvc.perform(get("/probe/too-large"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.PAYLOAD_TOO_LARGE));
    }

    @Test
    void missingRequestPartIsA400Not500() throws Exception {
        // Fix round 1 (Task 12): a multipart POST without the required file
        // part throws MissingServletRequestPartException before the handler
        // runs; without an explicit mapping the catch-all answered 500.
        mockMvc.perform(multipart("/probe/upload"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error").value("Missing required file part 'file'."));
    }

    @Test
    void constraintViolationIsA400WithJoinedMessages() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        Set<ConstraintViolation<LimitsProbe>> violations = validator.validate(new LimitsProbe(0));
        ConstraintViolationException ex = new ConstraintViolationException(violations);

        ResponseEntity<ApiResponse<Object>> response =
                new GlobalExceptionHandler().handleConstraintViolation(ex);

        assertEquals(400, response.getStatusCode().value());
        assertEquals(ErrorCodes.VALIDATION_FAILED, response.getBody().errorCode());
        assertTrue(response.getBody().error().contains("limit must be at least 1"));
    }

    @Test
    void dataIntegrityViolationIsA409WithoutSqlDetail() {
        ResponseEntity<ApiResponse<Object>> response = new GlobalExceptionHandler()
                .handleDataIntegrity(new DataIntegrityViolationException(
                        "duplicate key value violates unique constraint \"uq_employee_tenant_code\""));

        assertEquals(409, response.getStatusCode().value());
        assertEquals(ErrorCodes.CONFLICT, response.getBody().errorCode());
        assertFalse(response.getBody().error().contains("uq_employee"));
    }

    @Test
    void optimisticLockIsA409() {
        ResponseEntity<ApiResponse<Object>> response = new GlobalExceptionHandler()
                .handleOptimisticLock(new OptimisticLockingFailureException("stale row"));

        assertEquals(409, response.getStatusCode().value());
        assertEquals(ErrorCodes.CONFLICT, response.getBody().errorCode());
    }

    @Test
    void businessExceptionKeepsItsStatusAndCode() {
        ResponseEntity<ApiResponse<Object>> response = new GlobalExceptionHandler()
                .handleBusiness(new BusinessException("RATE_LIMITED", 429, "Too many attempts"));

        assertEquals(429, response.getStatusCode().value());
        assertEquals("RATE_LIMITED", response.getBody().errorCode());
        assertEquals("Too many attempts", response.getBody().error());
    }

    @Test
    void businessExceptionWithInvalidStatusFallsBackTo400() {
        ResponseEntity<ApiResponse<Object>> response = new GlobalExceptionHandler()
                .handleBusiness(new BusinessException("WEIRD", 999, "bad"));

        assertEquals(400, response.getStatusCode().value());
        assertNull(response.getBody().data());
    }

    @Test
    void unexpectedExceptionIsA500AndNeverLeaksTheCause() {
        ResponseEntity<ApiResponse<Object>> response = new GlobalExceptionHandler()
                .handleUnexpected(new IllegalStateException("connection string postgres://secret"));

        assertEquals(500, response.getStatusCode().value());
        assertEquals(ErrorCodes.INTERNAL_ERROR, response.getBody().errorCode());
        assertEquals("Internal server error", response.getBody().error());
    }

    // ---- probe controller --------------------------------------------------

    record Body(String name) {
    }

    record LimitsProbe(@jakarta.validation.constraints.Min(value = 1, message = "limit must be at least 1")
                       int limit) {
    }

    @RestController
    @RequestMapping("/probe")
    static class ProbeController {

        @PostMapping("/body")
        void body(@RequestBody Body body) {
        }

        @GetMapping("/page")
        String page(@RequestParam int page) {
            return String.valueOf(page);
        }

        @GetMapping("/required")
        String required(@RequestParam String name) {
            return name;
        }

        @GetMapping("/only-get")
        String onlyGet() {
            return "ok";
        }

        @GetMapping("/too-large")
        String tooLarge() {
            throw new MaxUploadSizeExceededException(5_242_880L);
        }

        @PostMapping("/upload")
        void upload(@RequestPart("file") MultipartFile file) {
        }
    }
}
