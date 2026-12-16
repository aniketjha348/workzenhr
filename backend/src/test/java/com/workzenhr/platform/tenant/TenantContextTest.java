package com.workzenhr.platform.tenant;

import org.junit.jupiter.api.Test;

import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TenantContextTest {

    @Test
    void storesServerDerivedFields() {
        TenantContext context = new TenantContext(
                "tenant-1", "acme", "acme.example.com", ZoneId.of("Asia/Kolkata"), "ACTIVE");

        assertEquals("tenant-1", context.tenantId());
        assertEquals("acme", context.slug());
        assertEquals("acme.example.com", context.host());
        assertEquals(ZoneId.of("Asia/Kolkata"), context.timezone());
        assertEquals("ACTIVE", context.status());
        assertTrue(context.active());
    }

    @Test
    void trimsAndLowercasesSlugAndHost() {
        TenantContext context = new TenantContext(
                " tenant-1 ", " ACME ", " ACME.Example.COM ", ZoneId.of("UTC"), " ACTIVE ");

        assertEquals("tenant-1", context.tenantId());
        assertEquals("acme", context.slug());
        assertEquals("acme.example.com", context.host());
        assertEquals("ACTIVE", context.status());
    }

    @Test
    void suspendedIsNotActive() {
        TenantContext context = new TenantContext(
                "tenant-1", "acme", "acme.example.com", ZoneId.of("UTC"), "SUSPENDED");

        assertFalse(context.active());
    }

    @Test
    void rejectsNullOrBlankIdentityFields() {
        ZoneId utc = ZoneId.of("UTC");
        assertThrows(
                IllegalArgumentException.class,
                () -> new TenantContext(null, "acme", "acme.example.com", utc, "ACTIVE"));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TenantContext(" ", "acme", "acme.example.com", utc, "ACTIVE"));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TenantContext("tenant-1", null, "acme.example.com", utc, "ACTIVE"));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TenantContext("tenant-1", "acme", "", utc, "ACTIVE"));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TenantContext("tenant-1", "acme", "acme.example.com", utc, null));
    }

    @Test
    void rejectsNullTimezone() {
        assertThrows(
                NullPointerException.class,
                () -> new TenantContext("tenant-1", "acme", "acme.example.com", null, "ACTIVE"));
    }
}
