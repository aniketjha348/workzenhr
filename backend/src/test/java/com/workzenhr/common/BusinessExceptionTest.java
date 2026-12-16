package com.workzenhr.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * {@link BusinessException} defaults: the legacy message-only constructor
 * must keep its old behaviour (message via {@code super}), now documented
 * as errorCode {@code null} / status {@code 400}.
 */
class BusinessExceptionTest {

    @Test
    void legacyMessageOnlyConstructorDefaultsToNullCodeAnd400() {
        BusinessException ex = new BusinessException("plain failure");
        assertEquals("plain failure", ex.getMessage());
        assertNull(ex.errorCode());
        assertEquals(400, ex.status());
    }

    @Test
    void codedConstructorKeepsCodeStatusAndMessage() {
        BusinessException ex = new BusinessException("NOT_FOUND", 404, "Employee not found");
        assertEquals("Employee not found", ex.getMessage());
        assertEquals("NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
    }

    @Test
    void codedConstructorAcceptsConflict409() {
        BusinessException ex = new BusinessException(ErrorCodes.CONFLICT, 409, "Already exists");
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertEquals(409, ex.status());
        assertEquals("Already exists", ex.getMessage());
    }
}
