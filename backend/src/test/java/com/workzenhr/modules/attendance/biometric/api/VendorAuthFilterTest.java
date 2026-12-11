package com.workzenhr.modules.attendance.biometric.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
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
import java.util.concurrent.atomic.AtomicBoolean;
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
