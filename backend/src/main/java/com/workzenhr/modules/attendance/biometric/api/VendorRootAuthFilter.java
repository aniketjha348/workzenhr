package com.workzenhr.modules.attendance.biometric.api;

import com.workzenhr.modules.attendance.biometric.application.DirectPushService;
import com.workzenhr.modules.attendance.biometric.application.DirectPushService.DirectPushBinding;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContext;
import com.workzenhr.modules.attendance.biometric.application.MachineAuthContextHolder;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.platform.tenant.MachineTenantContextHolder;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Root-mode direct-push authentication (Wave BG fallback): ADMS firmwares
 * fix the {@code /iclock/**} path and Matrix COSEC devices also accept root
 * paths, so these requests carry NO connector token. The device serial
 * ({@code SN}/{@code sn} for ADMS, {@code serial-no} for Matrix) is resolved
 * GLOBALLY by {@link DirectPushService#resolveBySerial} before any tenant
 * binding exists; unknown or cross-tenant-ambiguous serials are rejected
 * (vendor-shaped text), never guessed.
 *
 * <p>Caveat (documented): serial knowledge is weaker than the prefixed
 * connector token — prefixed mode stays primary wherever firmware allows a
 * full server URL. The tenant/session holders are saved, cleared (so the
 * lookup transaction takes the platform binding) and restored around the
 * resolution; the resulting machine holders are then set for the chain and
 * always cleared in a finally. NOT a {@code @Component}; chain-registered
 * only, with container auto-registration disabled.
 */
public class VendorRootAuthFilter extends OncePerRequestFilter {

    private static final Set<String> MATRIX_ROOT_PATHS = Set.of(
            "/login", "/poll", "/setevent", "/getcmd", "/getconfig", "/updatecmd", "/updateconfig");
    private static final int BURST_CAPACITY = 600;
    private static final long REFILL_PER_SECOND = 60L;

    private final ObjectProvider<DirectPushService> directPushProvider;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public VendorRootAuthFilter(ObjectProvider<DirectPushService> directPushProvider) {
        this.directPushProvider = directPushProvider;
    }

    /** Direct-instantiation constructor (tests / hand-built wiring). */
    public VendorRootAuthFilter(DirectPushService directPushService) {
        this(providerOf(directPushService));
    }

    private static ObjectProvider<DirectPushService> providerOf(DirectPushService service) {
        return new ObjectProvider<>() {
            @Override public DirectPushService getObject() { return service; }
            @Override public DirectPushService getObject(Object... args) { return service; }
            @Override public DirectPushService getIfAvailable() { return service; }
            @Override public DirectPushService getIfUnique() { return service; }
            @Override public DirectPushService getIfAvailable(
                    java.util.function.Supplier<DirectPushService> supplier) { return service; }
            @Override public java.util.stream.Stream<DirectPushService> orderedStream() {
                return service == null ? java.util.stream.Stream.empty() : java.util.stream.Stream.of(service);
            }
        };
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null || !isRootVendorPath(uri);
    }

    static boolean isRootVendorPath(String uri) {
        return uri != null && (uri.startsWith("/iclock/") || MATRIX_ROOT_PATHS.contains(uri));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean adms = request.getRequestURI() != null && request.getRequestURI().startsWith("/iclock/");
        DirectPushService service = directPushProvider.getIfAvailable();
        String serial = extractSerial(request);
        if (service == null || serial == null || serial.isBlank()) {
            rejectVendor(response, adms);
            return;
        }

        // Global lookup must run unscoped (platform binding): save + clear the
        // host/session holders, resolve, then restore before continuing.
        Optional<TenantContext> savedTenant = TenantContextHolder.get();
        Optional<CurrentUser> savedUser = SessionContextHolder.currentUser();
        Optional<String> savedSession = SessionContextHolder.currentSessionId();
        TenantContextHolder.clear();
        SessionContextHolder.clear();
        Optional<DirectPushBinding> binding;
        try {
            binding = service.resolveBySerial(serial);
        } catch (RuntimeException ex) {
            binding = Optional.empty();
        } finally {
            savedTenant.ifPresent(TenantContextHolder::set);
            savedUser.ifPresent(user -> SessionContextHolder.set(user, savedSession.orElse(null)));
        }
        if (binding.isEmpty()) {
            rejectVendor(response, adms);
            return;
        }
        if (!tryAcquire("serial:" + serial)) {
            response.setHeader("Retry-After", "1");
            rejectVendor(response, adms);
            return;
        }
        MachineAuthContext machine = binding.get().machine();
        MachineAuthContextHolder.set(machine);
        MachineTenantContextHolder.set(machine.tenantId(), machine.connectorId());
        request.setAttribute("machineContext", machine);
        request.setAttribute("directPushDeviceId", binding.get().deviceId());
        try {
            chain.doFilter(request, response);
        } finally {
            MachineTenantContextHolder.clear();
            MachineAuthContextHolder.clear();
        }
    }

    /** Serial from ADMS ({@code SN}/{@code sn}) or Matrix ({@code serial-no}) params. */
    static String extractSerial(HttpServletRequest request) {
        String serial = firstNonBlank(
                request.getParameter("SN"),
                request.getParameter("sn"),
                request.getParameter("serial-no"));
        return serial == null ? null : serial.trim();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    /** Vendor-shaped rejection: ADMS text ERROR/403, Matrix status=0/200. */
    static void rejectVendor(HttpServletResponse response, boolean adms) throws IOException {
        response.setContentType(MediaType.TEXT_PLAIN_VALUE);
        response.setCharacterEncoding("UTF-8");
        if (adms) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.getWriter().write("ERROR");
        } else {
            response.setStatus(HttpServletResponse.SC_OK);
            response.getWriter().write("status=0");
        }
    }

    private boolean tryAcquire(String key) {
        Bucket bucket = buckets.computeIfAbsent(key, id -> new Bucket());
        return bucket.tryAcquire();
    }

    /** Fixed-window-ish token bucket: refill {@code REFILL_PER_SECOND}/s up to burst capacity. */
    private static final class Bucket {
        private long tokens = BURST_CAPACITY;
        private long lastRefillNanos = System.nanoTime();

        synchronized boolean tryAcquire() {
            long now = System.nanoTime();
            long elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000L;
            if (elapsedSeconds > 0) {
                tokens = Math.min(BURST_CAPACITY, tokens + elapsedSeconds * REFILL_PER_SECOND);
                lastRefillNanos = now;
            }
            if (tokens <= 0) {
                return false;
            }
            tokens--;
            return true;
        }
    }
}
