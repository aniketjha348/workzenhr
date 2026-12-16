package com.workzenhr.common;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Backward-compat contract for {@link ApiResponse}: the legacy 3-arg
 * constructor and {@code ok}/{@code fail(String)} factories must keep
 * working unchanged, while the new 4th {@code errorCode} component and
 * {@code fail(code, message)} carry the stable code added in wave C.
 */
class ApiResponseTest {

    @Test
    void legacyThreeArgConstructorCompilesAndNullsErrorCode() {
        ApiResponse<String> ok = new ApiResponse<>(true, "payload", null);
        assertTrue(ok.success());
        assertEquals("payload", ok.data());
        assertNull(ok.error());
        assertNull(ok.errorCode());

        ApiResponse<String> fail = new ApiResponse<>(false, null, "oops");
        assertFalse(fail.success());
        assertNull(fail.data());
        assertEquals("oops", fail.error());
        assertNull(fail.errorCode());
    }

    @Test
    void canonicalFourArgConstructorKeepsErrorCode() {
        ApiResponse<Object> response = new ApiResponse<>(false, null, "Employee not found", "NOT_FOUND");
        assertFalse(response.success());
        assertNull(response.data());
        assertEquals("Employee not found", response.error());
        assertEquals("NOT_FOUND", response.errorCode());
    }

    @Test
    void okHasNullErrorAndNullErrorCode() {
        ApiResponse<String> response = ApiResponse.ok("payload");
        assertTrue(response.success());
        assertEquals("payload", response.data());
        assertNull(response.error());
        assertNull(response.errorCode());
    }

    @Test
    void legacyFailHasNullErrorCode() {
        ApiResponse<Object> response = ApiResponse.fail("oops");
        assertFalse(response.success());
        assertNull(response.data());
        assertEquals("oops", response.error());
        assertNull(response.errorCode());
    }

    @Test
    void failWithCodeSetsErrorCodeAndMessage() {
        ApiResponse<Object> response = ApiResponse.fail("NOT_FOUND", "Employee not found");
        assertFalse(response.success());
        assertNull(response.data());
        assertEquals("Employee not found", response.error());
        assertEquals("NOT_FOUND", response.errorCode());
    }

    @Test
    void recordComponentsAreSuccessDataErrorErrorCodeInOrder() {
        // JSON shape is {success, data, error, errorCode} — the record
        // component order is that shape (frontend ignores the extra field).
        var components = ApiResponse.class.getRecordComponents();
        List<String> names = List.of(components[0].getName(), components[1].getName(),
                components[2].getName(), components[3].getName());
        assertEquals(List.of("success", "data", "error", "errorCode"), names);
    }
}
