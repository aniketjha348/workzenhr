package com.workzenhr.modules.attendance.biometric.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.biometric.application.BiometricConnectorService;
import com.workzenhr.modules.attendance.biometric.application.ConnectorTokenService;
import com.workzenhr.modules.attendance.biometric.application.DirectPushService;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContext;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContextHolder;
import com.workzenhr.modules.attendance.biometric.domain.BiometricConnector;
import com.workzenhr.platform.tenant.MachineTenantContextHolder;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import jakarta.servlet.FilterChain;
import java.time.ZoneId;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Vendor filter behaviour (Wave BG): prefixed token auth (vendor-shaped
 * rejects), root serial auth (unknown/ambiguous reject), holder lifecycle.
 */
class VendorAuthFilterTest {

    @AfterEach
    void clearHolders() {
        MachineTenantContextHolder.clear();
        MachineAuthContextHolder.clear();
        TenantContextHolder.clear();
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> providerReturning(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private BiometricConnector connector() {
        BiometricConnector connector = new BiometricConnector("tenant-1", "Gate");
        connector.setId("conn-1");
        return connector;
    }

    private FilterChain recordingChain(AtomicBoolean called,
                                       AtomicReference<String> tenantDuring,
                                       AtomicReference<Object> machineAttrDuring) {
        return (request, response) -> {
            called.set(true);
            tenantDuring.set(MachineTenantContextHolder.tenantId().orElse(null));
            machineAttrDuring.set(request.getAttribute("machineContext"));
        };
    }

    @Test
    void prefixedValidTokenSetsMachineContextAndClearsAfter() throws Exception {
        BiometricConnectorService service = mock(BiometricConnectorService.class);
        when(service.authenticateByTokenHash(anyString())).thenReturn(Optional.of(connector()));
        ConnectorTokenService tokenService = new ConnectorTokenService();
        VendorPrefixedAuthFilter filter = new VendorPrefixedAuthFilter(providerReturning(service), tokenService);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/vendors/bzk_conn_ok/iclock/cdata");
        request.setRequestURI("/api/v1/vendors/bzk_conn_ok/iclock/cdata");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();
        AtomicReference<String> tenantDuring = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();

        filter.doFilter(request, response, recordingChain(called, tenantDuring, attr));

        assertThat(called.get()).isTrue();
        assertThat(tenantDuring.get()).isEqualTo("tenant-1");
        assertThat(attr.get()).isInstanceOf(MachineAuthContext.class);
        assertThat(((MachineAuthContext) attr.get()).connectorId()).isEqualTo("conn-1");
        assertThat(MachineTenantContextHolder.tenantId()).isEmpty();
        assertThat(MachineAuthContextHolder.current()).isEmpty();
    }

    @Test
    void prefixedWrongTokenGetsVendorShapedRejects() throws Exception {
        BiometricConnectorService service = mock(BiometricConnectorService.class);
        when(service.authenticateByTokenHash(anyString())).thenReturn(Optional.empty());
        VendorPrefixedAuthFilter filter = new VendorPrefixedAuthFilter(providerReturning(service), new ConnectorTokenService());
        AtomicBoolean called = new AtomicBoolean();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();

        MockHttpServletRequest adms = new MockHttpServletRequest("GET", "/api/v1/vendors/bad/iclock/cdata");
        adms.setRequestURI("/api/v1/vendors/bad/iclock/cdata");
        MockHttpServletResponse admsResponse = new MockHttpServletResponse();
        filter.doFilter(adms, admsResponse, recordingChain(called, tenant, attr));
        assertThat(called.get()).isFalse();
        assertThat(admsResponse.getStatus()).isEqualTo(403);
        assertThat(admsResponse.getContentAsString()).isEqualTo("ERROR");

        MockHttpServletRequest matrix = new MockHttpServletRequest("GET", "/api/v1/vendors/bad/setevent");
        matrix.setRequestURI("/api/v1/vendors/bad/setevent");
        MockHttpServletResponse matrixResponse = new MockHttpServletResponse();
        filter.doFilter(matrix, matrixResponse, recordingChain(called, tenant, attr));
        assertThat(called.get()).isFalse();
        assertThat(matrixResponse.getStatus()).isEqualTo(200);
        assertThat(matrixResponse.getContentAsString()).isEqualTo("status=0");
    }

    @Test
    void rootUnknownSerialRejectedAndHostTenantRestored() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        when(service.resolveBySerial(anyString())).thenReturn(Optional.empty());
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service));

        TenantContext hostTenant = new TenantContext(
                "host-tenant", "host", "host.example.com", ZoneId.of("UTC"), "ACTIVE");
        TenantContextHolder.set(hostTenant);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/iclock/cdata");
        request.setRequestURI("/iclock/cdata");
        request.setParameter("SN", "NOPE-1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();

        filter.doFilter(request, response, recordingChain(called, tenant, attr));

        assertThat(called.get()).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).isEqualTo("ERROR");
        assertThat(TenantContextHolder.get()).contains(hostTenant);
    }

    @Test
    void rootKnownSerialSetsMachineHoldersAndClearsAfter() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        MachineAuthContext machine = MachineAuthContext.of("tenant-9", "sys-1");
        when(service.resolveBySerial("SN-9"))
                .thenReturn(Optional.of(new DirectPushService.DirectPushBinding(machine, "dev-9")));
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/setevent");
        request.setRequestURI("/setevent");
        request.setParameter("serial-no", "SN-9");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();

        filter.doFilter(request, response, recordingChain(called, tenant, attr));

        assertThat(called.get()).isTrue();
        assertThat(tenant.get()).isEqualTo("tenant-9");
        assertThat(attr.get()).isEqualTo(machine);
        assertThat(request.getAttribute("directPushDeviceId")).isEqualTo("dev-9");
        assertThat(MachineTenantContextHolder.tenantId()).isEmpty();
        assertThat(MachineAuthContextHolder.current()).isEmpty();
    }

    @Test
    void rootFilterIgnoresNonVendorPaths() {
        VendorRootAuthFilter filter = new VendorRootAuthFilter(mock(DirectPushService.class));
        MockHttpServletRequest tenantApi = new MockHttpServletRequest("GET", "/api/v1/tenant/employees");
        tenantApi.setRequestURI("/api/v1/tenant/employees");
        assertThat(filter.shouldNotFilter(tenantApi)).isTrue();

        MockHttpServletRequest iclock = new MockHttpServletRequest("GET", "/iclock/cdata");
        iclock.setRequestURI("/iclock/cdata");
        assertThat(filter.shouldNotFilter(iclock)).isFalse();

        MockHttpServletRequest matrix = new MockHttpServletRequest("GET", "/login");
        matrix.setRequestURI("/login");
        assertThat(filter.shouldNotFilter(matrix)).isFalse();
    }

    private MockHttpServletRequest rootRequest(String uri, String serialParam, String serial, String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        if (serialParam != null) {
            request.setParameter(serialParam, serial);
        }
        if (remoteAddr != null) {
            request.setRemoteAddr(remoteAddr);
        }
        return request;
    }

    private AtomicBoolean chainCounter() {
        return new AtomicBoolean();
    }

    @Test
    void rootFailedResolutionsThrottledPerIpBeforeResolve() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        when(service.resolveBySerial(anyString())).thenReturn(Optional.empty());
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service));
        AtomicBoolean called = chainCounter();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();
        FilterChain chain = recordingChain(called, tenant, attr);

        // 65 invalid-serial attempts from one IP: only the attempt budget
        // (capacity 60, reserved atomically before resolution) may reach
        // resolveBySerial; the rest are rejected pre-resolution.
        for (int i = 0; i < 65; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(rootRequest("/iclock/cdata", "SN", "BAD-" + i, "203.0.113.1"),
                    response, chain);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsString()).isEqualTo("ERROR");
        }

        verify(service, times(60)).resolveBySerial(anyString());
        assertThat(called.get()).isFalse();
    }

    @Test
    void rootThrottleIsPerIpDifferentIpStillResolves() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        when(service.resolveBySerial(anyString())).thenReturn(Optional.empty());
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service));
        AtomicBoolean called = chainCounter();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();
        FilterChain chain = recordingChain(called, tenant, attr);

        for (int i = 0; i < 65; i++) {
            filter.doFilter(rootRequest("/iclock/cdata", "SN", "BAD-" + i, "203.0.113.1"),
                    new MockHttpServletResponse(), chain);
        }
        // Exhausted IP: no further resolution.
        filter.doFilter(rootRequest("/iclock/cdata", "SN", "BAD-again", "203.0.113.1"),
                new MockHttpServletResponse(), chain);
        verify(service, times(60)).resolveBySerial(anyString());

        // A different IP is unaffected and still resolves (and misses).
        MockHttpServletResponse otherResponse = new MockHttpServletResponse();
        filter.doFilter(rootRequest("/iclock/cdata", "SN", "BAD-other", "203.0.113.2"),
                otherResponse, chain);
        verify(service, times(61)).resolveBySerial(anyString());
        assertThat(otherResponse.getStatus()).isEqualTo(403);
    }

    @Test
    void rootValidSerialFromAnotherIpStillResolvesAfterMisses() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        when(service.resolveBySerial(anyString())).thenReturn(Optional.empty());
        MachineAuthContext machine = MachineAuthContext.of("tenant-9", "sys-1");
        when(service.resolveBySerial("SN-9"))
                .thenReturn(Optional.of(new DirectPushService.DirectPushBinding(machine, "dev-9")));
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service));
        AtomicBoolean called = chainCounter();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();
        FilterChain chain = recordingChain(called, tenant, attr);

        for (int i = 0; i < 65; i++) {
            filter.doFilter(rootRequest("/iclock/cdata", "SN", "BAD-" + i, "198.51.100.7"),
                    new MockHttpServletResponse(), chain);
        }
        assertThat(called.get()).isFalse();

        MockHttpServletResponse ok = new MockHttpServletResponse();
        filter.doFilter(rootRequest("/iclock/cdata", "SN", "SN-9", "198.51.100.8"), ok, chain);

        assertThat(called.get()).isTrue();
        assertThat(tenant.get()).isEqualTo("tenant-9");
    }

    @Test
    void rootValidSerialFromExhaustedIpBlockedUntilRefill() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        when(service.resolveBySerial(anyString())).thenReturn(Optional.empty());
        MachineAuthContext machine = MachineAuthContext.of("tenant-9", "sys-1");
        when(service.resolveBySerial("SN-9"))
                .thenReturn(Optional.of(new DirectPushService.DirectPushBinding(machine, "dev-9")));
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service));
        AtomicBoolean called = chainCounter();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();
        FilterChain chain = recordingChain(called, tenant, attr);

        // Exhaust this IP's attempt budget with misses (capacity 60).
        for (int i = 0; i < 65; i++) {
            filter.doFilter(rootRequest("/iclock/cdata", "SN", "BAD-" + i, "198.51.100.9"),
                    new MockHttpServletResponse(), chain);
        }
        verify(service, times(60)).resolveBySerial(anyString());
        assertThat(called.get()).isFalse();

        // Intended semantics (unchanged): even a VALID serial from the same
        // exhausted IP is rejected pre-resolution until refill — the reserve
        // happens before the serial is known to be valid.
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(rootRequest("/iclock/cdata", "SN", "SN-9", "198.51.100.9"), blocked, chain);
        assertThat(called.get()).isFalse();
        assertThat(blocked.getStatus()).isEqualTo(403);
        assertThat(blocked.getContentAsString()).isEqualTo("ERROR");
        verify(service, never()).resolveBySerial("SN-9");
        verify(service, times(60)).resolveBySerial(anyString());
    }

    @Test
    void rootValidSerialsDoNotConsumeFailureBudget() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        MachineAuthContext machine = MachineAuthContext.of("tenant-9", "sys-1");
        when(service.resolveBySerial(anyString())).thenReturn(Optional.empty());
        when(service.resolveBySerial("SN-9"))
                .thenReturn(Optional.of(new DirectPushService.DirectPushBinding(machine, "dev-9")));
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service));
        AtomicBoolean called = chainCounter();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();
        FilterChain chain = recordingChain(called, tenant, attr);

        // 70 valid polls from one IP (Matrix devices poll ~every 5s) must
        // net zero against the attempt budget: each poll reserves one token
        // atomically before resolution and refunds it on success. 70 > the
        // capacity of 60, so this also proves the refund path — without it
        // the 61st poll would be rejected pre-resolution.
        for (int i = 0; i < 70; i++) {
            filter.doFilter(rootRequest("/poll", "serial-no", "SN-9", "203.0.113.9"),
                    new MockHttpServletResponse(), chain);
        }
        verify(service, times(70)).resolveBySerial("SN-9");
        assertThat(called.get()).isTrue();

        // First miss from the same IP still reaches resolution (budget was
        // fully refunded by the valid polls).
        filter.doFilter(rootRequest("/poll", "serial-no", "BAD-1", "203.0.113.9"),
                new MockHttpServletResponse(), chain);
        verify(service, times(1)).resolveBySerial("BAD-1");
    }

    @Test
    void rootConcurrentMissesFromSameIpNeverExceedAttemptCapacity() throws Exception {
        // Atomic reserve-then-refund invariant (fix round 1): with the old
        // peek-isExhausted()-then-consume-after-resolve design, every thread
        // released together passes the peek before any miss is consumed, so
        // resolveBySerial is invoked by far more than the capacity. The mock
        // sleeps inside resolveBySerial to widen that window deterministically:
        // under peek-then-consume all threads peek while the first resolutions
        // are still in flight; under reserve-first only `capacity` threads
        // ever enter resolveBySerial.
        int threads = 128;
        AtomicInteger resolveCalls = new AtomicInteger();
        DirectPushService service = mock(DirectPushService.class);
        when(service.resolveBySerial(anyString())).thenAnswer(invocation -> {
            resolveCalls.incrementAndGet();
            Thread.sleep(500);
            return Optional.empty();
        });
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service));
        FilterChain noopChain = (request, response) -> {
        };

        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger rejects = new AtomicInteger();
        Queue<Throwable> errors = new ConcurrentLinkedQueue<>();
        try {
            for (int i = 0; i < threads; i++) {
                final int index = i;
                executor.submit(() -> {
                    try {
                        start.await();
                        MockHttpServletResponse response = new MockHttpServletResponse();
                        filter.doFilter(
                                rootRequest("/iclock/cdata", "SN", "BAD-" + index, "203.0.113.200"),
                                response, noopChain);
                        if (response.getStatus() == 403 && "ERROR".equals(response.getContentAsString())) {
                            rejects.incrementAndGet();
                        }
                    } catch (Throwable ex) {
                        errors.add(ex);
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            // Generous bound; the test itself runs in ~1s (refill is 1/10s
            // from a fresh filter, so no refill token accrues mid-test).
            assertThat(done.await(60, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        assertThat(errors).isEmpty();
        assertThat(rejects.get()).isEqualTo(threads);
        // Invariant: resolutions <= capacity (60). Exactly 60 here because
        // 128 attempts race for 60 tokens and no 10s refill interval elapses.
        assertThat(resolveCalls.get()).isLessThanOrEqualTo(60);
        assertThat(resolveCalls.get()).isEqualTo(60);
    }

    @Test
    void rootModeDisabledRejectsAdmsWithoutResolving() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service), false);
        AtomicBoolean called = chainCounter();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(rootRequest("/iclock/cdata", "SN", "SN-9", "203.0.113.50"),
                response, recordingChain(called, tenant, attr));

        assertThat(called.get()).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).isEqualTo("ERROR");
        verify(service, never()).resolveBySerial(anyString());
        assertThat(MachineTenantContextHolder.tenantId()).isEmpty();
        assertThat(MachineAuthContextHolder.current()).isEmpty();
    }

    @Test
    void rootModeDisabledRejectsMatrixWithoutResolving() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service), false);
        AtomicBoolean called = chainCounter();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(rootRequest("/poll", "serial-no", "SN-9", "203.0.113.51"),
                response, recordingChain(called, tenant, attr));

        assertThat(called.get()).isFalse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("status=0");
        verify(service, never()).resolveBySerial(anyString());
    }

    @Test
    void rootModeExplicitlyEnabledValidSerialStillPasses() throws Exception {
        DirectPushService service = mock(DirectPushService.class);
        MachineAuthContext machine = MachineAuthContext.of("tenant-9", "sys-1");
        when(service.resolveBySerial("SN-9"))
                .thenReturn(Optional.of(new DirectPushService.DirectPushBinding(machine, "dev-9")));
        VendorRootAuthFilter filter = new VendorRootAuthFilter(providerReturning(service), true);
        AtomicBoolean called = chainCounter();
        AtomicReference<String> tenant = new AtomicReference<>();
        AtomicReference<Object> attr = new AtomicReference<>();

        filter.doFilter(rootRequest("/setevent", "serial-no", "SN-9", "203.0.113.52"),
                new MockHttpServletResponse(), recordingChain(called, tenant, attr));

        assertThat(called.get()).isTrue();
        assertThat(tenant.get()).isEqualTo("tenant-9");
    }

    @Test
    void prefixedTokenSegmentParsing() {
        assertThat(VendorPrefixedAuthFilter.tokenSegment("/api/v1/vendors/bzk_conn_x/setevent"))
                .isEqualTo("bzk_conn_x");
        assertThat(VendorPrefixedAuthFilter.tokenSegment("/api/v1/vendors/bzk_conn_x"))
                .isEqualTo("bzk_conn_x");
        assertThat(VendorPrefixedAuthFilter.tokenSegment("/api/v1/vendors/")).isNull();
        assertThat(VendorPrefixedAuthFilter.remainderAfterToken("/api/v1/vendors/t/iclock/cdata"))
                .isEqualTo("/iclock/cdata");
        assertThat(VendorPrefixedAuthFilter.remainderAfterToken("/api/v1/vendors/t"))
                .isEqualTo("");
    }
}
