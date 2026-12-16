package com.workzenhr.platform.tenant;

import com.workzenhr.common.BusinessException;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostTenantResolverTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");

    /** In-memory registry fake: host map + slug map, recording nothing fancy. */
    private static final class FakeRegistry implements TenantRegistryPort {
        private final Map<String, TenantContext> byHost = new HashMap<>();
        private final Map<String, TenantContext> bySlug = new HashMap<>();

        FakeRegistry withHost(TenantContext context) {
            byHost.put(context.host(), context);
            return this;
        }

        FakeRegistry withSlug(TenantContext context) {
            bySlug.put(context.slug(), context);
            return this;
        }

        @Override
        public Optional<TenantContext> findByHost(String normalizedHost) {
            return Optional.ofNullable(byHost.get(normalizedHost));
        }

        @Override
        public Optional<TenantContext> findBySlug(String slug) {
            return Optional.ofNullable(bySlug.get(slug));
        }
    }

    private static TenantContext acmeOn(String host) {
        return new TenantContext("tenant-1", "acme", host, KOLKATA, "ACTIVE");
    }

    @Test
    void resolvesByNormalizedHost() {
        TenantResolver resolver = new HostTenantResolver(new FakeRegistry().withHost(acmeOn("acme.example.com")));

        TenantContext resolved = resolver.resolve("  ACME.example.com.:8443 ");

        assertEquals("tenant-1", resolved.tenantId());
        assertEquals("acme", resolved.slug());
        assertEquals("acme.example.com", resolved.host());
        assertEquals(KOLKATA, resolved.timezone());
        assertEquals("ACTIVE", resolved.status());
    }

    @Test
    void resolvesBySlugFallbackThroughSuffixAndRebindsHost() {
        // Registry knows the tenant by slug; its canonical host differs from
        // the requested custom host shape, resolver rebinds to the request host.
        TenantResolver resolver = new HostTenantResolver(
                new FakeRegistry().withSlug(acmeOn("acme.example.com")),
                "example.com",
                "admin.example.com");

        TenantContext resolved = resolver.resolve("acme.example.com");

        assertEquals("tenant-1", resolved.tenantId());
        assertEquals("acme.example.com", resolved.host());
    }

    @Test
    void unknownHostThrowsTenantNotResolved() {
        TenantResolver resolver = new HostTenantResolver(new FakeRegistry(), "example.com", "admin.example.com");

        TenantNotResolvedException thrown = assertThrows(
                TenantNotResolvedException.class,
                () -> resolver.resolve("unknown.example.com"));

        assertInstanceOf(BusinessException.class, thrown);
        assertTrue(thrown.getMessage().contains("unknown.example.com"));
        assertTrue(resolver.tryResolve("unknown.example.com").isEmpty());
    }

    @Test
    void malformedAndNullHostsThrowTenantNotResolvedWithoutEchoingRawInput() {
        TenantResolver resolver = new HostTenantResolver(new FakeRegistry());

        TenantNotResolvedException thrown = assertThrows(
                TenantNotResolvedException.class,
                () -> resolver.resolve("evil.example.com/path"));
        assertTrue(thrown.getMessage().contains("supplied host"));
        assertThrows(TenantNotResolvedException.class, () -> resolver.resolve(null));
        assertTrue(resolver.tryResolve("bad@@host").isEmpty());
    }

    @Test
    void adminHostNeverResolvesToTenantEvenIfRegistryHasMappings() {
        FakeRegistry registry = new FakeRegistry()
                .withHost(new TenantContext("tenant-admin", "admin", "admin.example.com", KOLKATA, "ACTIVE"))
                .withSlug(new TenantContext("tenant-admin", "admin", "admin.example.com", KOLKATA, "ACTIVE"));
        TenantResolver resolver = new HostTenantResolver(registry, "example.com", "admin.example.com");

        assertThrows(TenantNotResolvedException.class, () -> resolver.resolve("admin.example.com"));
        assertThrows(TenantNotResolvedException.class, () -> resolver.resolve("ADMIN.example.com:443"));
    }

    @Test
    void apexAndReservedHostsDoNotFallThroughToSlugLookup() {
        FakeRegistry registry = new FakeRegistry()
                .withSlug(new TenantContext("tenant-www", "www", "www.example.com", KOLKATA, "ACTIVE"));
        TenantResolver resolver = new HostTenantResolver(registry, "example.com", "admin.example.com");

        assertThrows(TenantNotResolvedException.class, () -> resolver.resolve("example.com"));
        assertThrows(TenantNotResolvedException.class, () -> resolver.resolve("www.example.com"));
        assertThrows(TenantNotResolvedException.class, () -> resolver.resolve("foo.bar.example.com"));
    }

    @Test
    void carriesStatusThroughUnchanged() {
        TenantContext suspended = new TenantContext("tenant-2", "globex", "globex.example.com", KOLKATA, "SUSPENDED");
        TenantResolver resolver = new HostTenantResolver(new FakeRegistry().withHost(suspended));

        assertEquals("SUSPENDED", resolver.resolve("globex.example.com").status());
    }

    @Test
    void constructorRejectsNullRegistryAndMalformedConfigHosts() {
        assertThrows(NullPointerException.class, () -> new HostTenantResolver(null));
        FakeRegistry registry = new FakeRegistry();
        assertThrows(
                IllegalArgumentException.class,
                () -> new HostTenantResolver(registry, "exa_mple.com", null));
        assertThrows(
                IllegalArgumentException.class,
                () -> new HostTenantResolver(registry, "example.com", "bad/host"));
    }
}
