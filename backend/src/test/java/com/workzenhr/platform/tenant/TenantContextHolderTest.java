package com.workzenhr.platform.tenant;

import com.workzenhr.common.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TenantContextHolderTest {

    private static final TenantContext ACME =
            new TenantContext("tenant-1", "acme", "acme.example.com", ZoneId.of("Asia/Kolkata"), "ACTIVE");

    @AfterEach
    void clearHolder() {
        TenantContextHolder.clear();
    }

    @Test
    void setThenGetAndRequireReturnSameContext() {
        TenantContextHolder.set(ACME);

        assertEquals(Optional.of(ACME), TenantContextHolder.get());
        assertSame(ACME, TenantContextHolder.require());
    }

    @Test
    void clearUnbindsContext() {
        TenantContextHolder.set(ACME);
        TenantContextHolder.clear();

        assertTrue(TenantContextHolder.get().isEmpty());
    }

    @Test
    void requireThrowsBusinessExceptionWhenAbsent() {
        TenantContextHolder.clear();

        BusinessException thrown = assertThrows(BusinessException.class, TenantContextHolder::require);
        assertEquals("No tenant context bound to the current thread", thrown.getMessage());
    }

    @Test
    void setReplacesPreviousContext() {
        TenantContext other =
                new TenantContext("tenant-2", "globex", "globex.example.com", ZoneId.of("UTC"), "ACTIVE");
        TenantContextHolder.set(ACME);
        TenantContextHolder.set(other);

        assertSame(other, TenantContextHolder.require());
    }

    @Test
    void setRejectsNull() {
        assertThrows(NullPointerException.class, () -> TenantContextHolder.set(null));
    }
}
