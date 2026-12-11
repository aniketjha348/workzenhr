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
 * full server URL. Root mode can be disabled wholesale via
 * {@code workzenhr.attendance.biometric.root-mode-enabled} (default
 * {@code true} for firmware compatibility; the prod profile forces
 * {@code false}): when disabled every root-vendor request is rejected in
 * vendor shape WITHOUT any serial resolution. When enabled, each serial
 * resolution attempt is throttled per client IP by an atomic
 * reserve-then-refund token bucket (see {@code ATTEMPT_IP_*}): one token
 * is reserved BEFORE resolution, refunded (capped at capacity) on a
 * successful resolution, and kept on a miss/exception — so concurrent miss
 * floods cannot exceed the attempt capacity, while valid serials net zero
 * and legitimate polling is unaffected. The throttle is in-memory per-JVM.
 * The tenant/session holders are saved,
 * cleared (so the lookup transaction takes the platform binding) and
 * restored around the resolution; the resulting machine holders are then
 * set for the chain and always cleared in a finally. NOT a
 * {@code @Component}; chain-registered only, with container
 * auto-registration disabled.
 */
public class VendorRootAuthFilter extends OncePerRequestFilter {

    private static final Set<String> MATRIX_ROOT_PATHS = Set.of(
            "/login", "/poll", "/setevent", "/getcmd", "/getconfig", "/updatecmd", "/updateconfig");
    private static final int BURST_CAPACITY = 600;
    private static final long REFILL_PER_SECOND = 60L;
    // Pre-auth attempt throttle per client IP (reserve-then-refund):
    // capacity 60 concurrent/queued attempts, refill 1 token per 10s.
    // Reserving atomically BEFORE resolution bounds concurrent miss floods
    // to the capacity regardless of interleaving; a miss/exception keeps
    // its token, a successful resolution refunds it, so valid devices
    // (Matrix polls /poll every ~5s) net zero and are unaffected over time.
    // Tradeoff: more than 60 SIMULTANEOUS polls from one IP (e.g. many
    // devices behind one NAT polling at the same instant) are transiently
    // rejected in vendor shape until in-flight valid resolutions refund
    // their tokens; devices retry on their next poll cycle. A shared IP
    // whose budget is exhausted by misses likewise recovers 1 attempt
    // per 10s (valid serials from that IP stay blocked until then).
    private static final long ATTEMPT_IP_CAPACITY = 60L;
    private static final long ATTEMPT_IP_REFILL_INTERVAL_NANOS =
            java.util.concurrent.TimeUnit.SECONDS.toNanos(10);

    private final ObjectProvider<DirectPushService> directPushProvider;
    private final boolean rootModeEnabled;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> attemptIpBuckets = new ConcurrentHashMap<>();

    public VendorRootAuthFilter(ObjectProvider<DirectPushService> directPushProvider) {
        this(directPushProvider, true);
    }

    public VendorRootAuthFilter(ObjectProvider<DirectPushService> directPushProvider,
                                boolean rootModeEnabled) {
        this.directPushProvider = directPushProvider;
        this.rootModeEnabled = rootModeEnabled;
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
        if (!rootModeEnabled) {
            rejectVendor(response, adms);
            return;
        }
        DirectPushService service = directPushProvider.getIfAvailable();
        String serial = extractSerial(request);
        if (service == null || serial == null || serial.isBlank()) {
            rejectVendor(response, adms);
            return;
        }
        // Atomic reserve BEFORE resolution (single synchronized tryAcquire):
        // parallel attempts can never collectively exceed the capacity.
        Bucket attemptBucket = attemptIpBuckets.computeIfAbsent(
                clientIp(request),
                id -> new Bucket(ATTEMPT_IP_CAPACITY, 1L, ATTEMPT_IP_REFILL_INTERVAL_NANOS));
        if (!attemptBucket.tryAcquire()) {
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
            // Miss/exception: the reserved token stays consumed.
            rejectVendor(response, adms);
            return;
        }
        // Successful resolution: refund the reserved token (capped at
        // capacity) so valid serials consume no attempt budget net.
        attemptBucket.refund();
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

    private static String clientIp(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr == null || remoteAddr.isBlank() ? "unknown" : remoteAddr;
    }

    private boolean tryAcquire(String key) {
        Bucket bucket = buckets.computeIfAbsent(key, id -> new Bucket(
                BURST_CAPACITY, REFILL_PER_SECOND,
                java.util.concurrent.TimeUnit.SECONDS.toNanos(1)));
        return bucket.tryAcquire();
    }

    /**
     * Token bucket: starts full, refills {@code refillTokens} per
     * {@code refillIntervalNanos} up to capacity. The post-resolution serial
     * bucket uses 600 / 60-per-second. The pre-auth attempt bucket uses
     * 60 / 1-per-10-seconds with reserve-then-refund semantics:
     * {@link #tryAcquire()} atomically reserves one token before resolution
     * and {@link #refund()} returns it (capped) on success.
     */
    private static final class Bucket {
        private final long capacity;
        private final long refillTokens;
        private final long refillIntervalNanos;
        private long tokens;
        private long lastRefillNanos = System.nanoTime();

        Bucket(long capacity, long refillTokens, long refillIntervalNanos) {
            this.capacity = capacity;
            this.refillTokens = refillTokens;
            this.refillIntervalNanos = refillIntervalNanos;
            this.tokens = capacity;
        }

        synchronized boolean tryAcquire() {
            refill();
            if (tokens <= 0) {
                return false;
            }
            tokens--;
            return true;
        }

        /** Returns one previously reserved token, capped at capacity. */
        synchronized void refund() {
            refill();
            if (tokens < capacity) {
                tokens++;
            }
        }

        private void refill() {
            long now = System.nanoTime();
            long intervals = (now - lastRefillNanos) / refillIntervalNanos;
            if (intervals > 0) {
                tokens = Math.min(capacity, tokens + intervals * refillTokens);
                lastRefillNanos += intervals * refillIntervalNanos;
            }
        }
    }
}
