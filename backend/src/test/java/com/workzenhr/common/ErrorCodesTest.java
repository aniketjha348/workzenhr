package com.workzenhr.common;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ErrorCodes} holds the small set of stable, generic codes modules
 * throw around. Values are part of the wire contract — renaming one is a
 * breaking change for clients that switch on {@code errorCode}.
 */
class ErrorCodesTest {

    @Test
    void constantsHaveStableWireValues() {
        assertEquals("NOT_FOUND", ErrorCodes.NOT_FOUND);
        assertEquals("VALIDATION_FAILED", ErrorCodes.VALIDATION_FAILED);
        assertEquals("UNAUTHORIZED", ErrorCodes.UNAUTHORIZED);
        assertEquals("FORBIDDEN", ErrorCodes.FORBIDDEN);
        assertEquals("CONFLICT", ErrorCodes.CONFLICT);
        assertEquals("INTERNAL_ERROR", ErrorCodes.INTERNAL_ERROR);
    }

    @Test
    void classIsFinalWithNoAccessibleConstructor() throws Exception {
        assertTrue(Modifier.isFinal(ErrorCodes.class.getModifiers()));
        Constructor<ErrorCodes> ctor = ErrorCodes.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        InvocationTargetException thrown = assertThrows(InvocationTargetException.class, ctor::newInstance);
        assertTrue(thrown.getCause() instanceof AssertionError);
    }
}
