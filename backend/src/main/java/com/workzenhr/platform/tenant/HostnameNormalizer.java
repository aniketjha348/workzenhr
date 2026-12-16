package com.workzenhr.platform.tenant;

import java.net.IDN;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure hostname normalization and host-topology helpers (no I/O, no state).
 *
 * <p>Ports the concepts of the legacy TS {@code host-topology.ts} /
 * {@code normalizeDomain} (trim, lowercase, strip port and trailing dot) to
 * the Java foundation, hardened per master prompt §5.1: validate
 * canonicalization, IDN/punycode, ports, case and trailing dots, and reject
 * unknown/malformed hosts fail-closed.
 *
 * <h2>Normalization rules (documented decisions)</h2>
 * <ul>
 *   <li>{@code null}/blank, interior whitespace or control characters are
 *       rejected ({@link IllegalArgumentException}).</li>
 *   <li>Trimmed and lowercased ({@link Locale#ROOT}).</li>
 *   <li>A single trailing dot (FQDN root) is stripped; a second trailing
 *       dot, a leading dot, or any empty label ({@code ..}) is rejected.</li>
 *   <li>{@code host:port}: a single colon separates a numeric port
 *       (1-65535, digits only); the port is stripped. Zero-padded ports are
 *       accepted if in range. Multiple colons and bracketed IPv6 literals
 *       ({@code [::1]}) are rejected — IP literals are never tenant hosts.</li>
 *   <li>Forbidden anywhere in the host: {@code /}, {@code \}, {@code @}
 *       (userinfo/path trickery in a Host header), {@code ?}, {@code #},
 *       {@code %} (percent-encoding tricks), and {@code _}. Underscore is
 *       rejected per DNS hostname (LDH) rules: host labels are
 *       letters/digits/hyphen only (underscore labels belong to SRV/TXT
 *       records, not hostnames).</li>
 *   <li>Schemes are NOT accepted: the input must be a bare host
 *       ({@code acme.example.com}), never a URL. Configured suffix/admin
 *       values must likewise be bare hosts; strip any scheme at the config
 *       layer before calling.</li>
 *   <li>Labels: 1-63 chars, total host &le; 253 chars, ASCII labels must
 *       match LDH ({@code [a-z0-9-]}) and must not start/end with a hyphen.</li>
 *   <li>IDN: {@code xn--} (punycode) labels are decoded with
 *       {@link IDN#toUnicode}; malformed or non-canonical punycode (decoded
 *       form does not re-encode to the same label, or does not decode at
 *       all) is rejected. Raw Unicode labels are validated via
 *       {@link IDN#toASCII} and NFC-normalized. The result is the Unicode
 *       form, so {@code xn--bcher-kva.example.com} and
 *       {@code bücher.example.com} converge to the same normalized host.</li>
 * </ul>
 *
 * <p>This class is syntactic only: a syntactically valid host (including
 * {@code localhost} or an IPv4 literal) is normalized, but that does not
 * make it a tenant host — tenant-ness is decided by
 * {@link #tenantSlugFromHost} plus the server-side registry.
 */
public final class HostnameNormalizer {

    /** Maximum total hostname length (excluding any trailing dot/port). */
    public static final int MAX_HOST_LENGTH = 253;

    /** Maximum single DNS label length. */
    public static final int MAX_LABEL_LENGTH = 63;

    /**
     * Labels that are never tenant slugs under a tenant suffix, even though
     * {@code admin}/{@code platform}/{@code www} could match the slug shape:
     * {@code admin} is the master-prompt platform host label, {@code platform}
     * is the legacy TS canonical console label, {@code www} is the marketing
     * alias. Fail-closed: they can never resolve to a tenant via subdomain.
     */
    private static final Set<String> RESERVED_LABELS = Set.of("admin", "platform", "www");

    /**
     * Tenant slug shape (legacy TS {@code SLUG_RE}): 3-30 chars, lowercase
     * letters/digits/hyphens, no leading/trailing hyphen.
     */
    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$");

    private HostnameNormalizer() {
    }

    /**
     * Normalize a raw host value.
     *
     * @param rawHost bare host, optionally with {@code :port} and/or a
     *                trailing dot; case-insensitive
     * @return normalized Unicode hostname, port and trailing dot stripped
     * @throws IllegalArgumentException if the host is null/blank/malformed
     *                                  per the rules documented above
     */
    public static String normalize(String rawHost) {
        if (rawHost == null) {
            throw new IllegalArgumentException("host must not be null");
        }
        String host = rawHost.trim();
        if (host.isEmpty()) {
            throw new IllegalArgumentException("host must not be blank");
        }
        rejectForbiddenCharacters(host);
        host = stripPort(host);
        if (host.isEmpty()) {
            throw new IllegalArgumentException("host must not be blank");
        }
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        host = host.toLowerCase(Locale.ROOT);
        if (host.isEmpty() || host.length() > MAX_HOST_LENGTH) {
            throw new IllegalArgumentException("host length must be 1.." + MAX_HOST_LENGTH);
        }

        String[] labels = host.split("\\.", -1);
        StringBuilder normalized = new StringBuilder(host.length());
        for (int i = 0; i < labels.length; i++) {
            if (i > 0) {
                normalized.append('.');
            }
            normalized.append(normalizeLabel(labels[i]));
        }
        return normalized.toString();
    }

    /** Non-throwing variant of {@link #normalize}: empty for any invalid input. */
    public static Optional<String> tryNormalize(String rawHost) {
        try {
            return Optional.of(normalize(rawHost));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * True when {@code host} and {@code adminHost} are the same normalized
     * host. Both arguments may be raw (any case, with port/trailing dot);
     * invalid or null inputs yield {@code false} (fail-closed, never throws).
     */
    public static boolean isAdminHost(String host, String adminHost) {
        if (host == null || adminHost == null) {
            return false;
        }
        Optional<String> normalizedHost = tryNormalize(host);
        Optional<String> normalizedAdmin = tryNormalize(adminHost);
        return normalizedHost.isPresent()
                && normalizedAdmin.isPresent()
                && normalizedHost.get().equals(normalizedAdmin.get());
    }

    /**
     * Extract the tenant slug from a subdomain host under {@code suffix},
     * e.g. {@code acme.example.com} with suffix {@code example.com} -&gt;
     * {@code acme}. Returns empty (fail-closed) for: the apex itself
     * ({@code example.com}), the {@code www} alias, reserved console labels
     * ({@code admin}, {@code platform}), nested subdomains
     * ({@code foo.bar.example.com}), foreign suffixes, invalid hosts or
     * suffixes, and labels that are not a valid tenant slug shape
     * (3-30 LDH chars, no edge hyphens). Never throws.
     *
     * <p>Both arguments may be raw; they are normalized internally.
     */
    public static Optional<String> tenantSlugFromHost(String host, String suffix) {
        return tenantSlugFromHost(host, suffix, null);
    }

    /**
     * As {@link #tenantSlugFromHost(String, String)}, additionally excluding
     * the configured admin host (exact normalized match) — e.g. a deployment
     * whose console lives on {@code ops.example.com} rather than an
     * {@code admin} label. A null/blank/invalid admin host adds no exclusion
     * beyond the always-reserved labels.
     */
    public static Optional<String> tenantSlugFromHost(String host, String suffix, String adminHost) {
        Optional<String> normalizedHost = tryNormalize(host);
        Optional<String> normalizedSuffix = tryNormalize(suffix);
        if (normalizedHost.isEmpty() || normalizedSuffix.isEmpty()) {
            return Optional.empty();
        }
        String h = normalizedHost.get();
        String s = normalizedSuffix.get();
        if (h.equals(s)) {
            return Optional.empty(); // apex / marketing host, never a tenant
        }
        if (adminHost != null && isAdminHost(h, adminHost)) {
            return Optional.empty();
        }
        String dotSuffix = "." + s;
        if (!h.endsWith(dotSuffix)) {
            return Optional.empty();
        }
        String tenantLabel = h.substring(0, h.length() - dotSuffix.length());
        if (tenantLabel.isEmpty() || tenantLabel.contains(".")) {
            return Optional.empty(); // nested subdomain must not masquerade as a tenant
        }
        if (RESERVED_LABELS.contains(tenantLabel)) {
            return Optional.empty();
        }
        if (!SLUG_PATTERN.matcher(tenantLabel).matches()) {
            return Optional.empty();
        }
        return Optional.of(tenantLabel);
    }

    // -- internals ---------------------------------------------------------

    private static void rejectForbiddenCharacters(String host) {
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (c <= ' ' || c == 0x7F) {
                throw new IllegalArgumentException("host must not contain whitespace or control characters");
            }
            switch (c) {
                case '/':
                case '\\':
                case '@':
                case '_':
                case '?':
                case '#':
                case '%':
                    throw new IllegalArgumentException("host contains forbidden character '" + c + "'");
                case '[':
                case ']':
                    throw new IllegalArgumentException("IP-literal hosts are not tenant hosts");
                default:
                    break;
            }
        }
    }

    private static String stripPort(String host) {
        int firstColon = host.indexOf(':');
        if (firstColon < 0) {
            return host;
        }
        if (firstColon != host.lastIndexOf(':')) {
            throw new IllegalArgumentException("host contains multiple colons (IPv6 literal?)");
        }
        String port = host.substring(firstColon + 1);
        if (port.isEmpty()) {
            throw new IllegalArgumentException("host port must not be empty");
        }
        for (int i = 0; i < port.length(); i++) {
            if (!Character.isDigit(port.charAt(i))) {
                throw new IllegalArgumentException("host port must be numeric");
            }
        }
        if (port.length() > 5) {
            throw new IllegalArgumentException("host port out of range");
        }
        int portNumber = Integer.parseInt(port);
        if (portNumber < 1 || portNumber > 65535) {
            throw new IllegalArgumentException("host port out of range");
        }
        return host.substring(0, firstColon);
    }

    private static String normalizeLabel(String label) {
        if (label.isEmpty()) {
            throw new IllegalArgumentException("host must not contain empty labels");
        }
        if (label.length() > MAX_LABEL_LENGTH) {
            throw new IllegalArgumentException("host label exceeds " + MAX_LABEL_LENGTH + " characters");
        }
        if (label.startsWith("xn--")) {
            return decodePunycodeLabel(label);
        }
        if (isAscii(label)) {
            validateAsciiLabel(label);
            return label;
        }
        return normalizeUnicodeLabel(label);
    }

    private static String decodePunycodeLabel(String label) {
        String decoded;
        try {
            decoded = IDN.toUnicode(label);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("malformed punycode label '" + label + "'", e);
        }
        // IDN.toUnicode returns the input unchanged for malformed labels on
        // some JDKs; treat "did not decode" as malformed. The round-trip
        // check below also rejects non-canonical encodings.
        if (decoded == null || decoded.isEmpty() || decoded.equalsIgnoreCase(label)) {
            throw new IllegalArgumentException("malformed punycode label '" + label + "'");
        }
        String unicodeLabel = Normalizer.normalize(decoded.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        validateUnicodeLabel(unicodeLabel);
        String reEncoded;
        try {
            reEncoded = IDN.toASCII(unicodeLabel);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("malformed punycode label '" + label + "'", e);
        }
        if (!reEncoded.equalsIgnoreCase(label)) {
            throw new IllegalArgumentException("non-canonical punycode label '" + label + "'");
        }
        return unicodeLabel;
    }

    private static String normalizeUnicodeLabel(String label) {
        String unicodeLabel = Normalizer.normalize(label, Normalizer.Form.NFC);
        validateUnicodeLabel(unicodeLabel);
        String encoded;
        try {
            encoded = IDN.toASCII(unicodeLabel);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("malformed IDN label '" + label + "'", e);
        }
        if (encoded.isEmpty() || encoded.length() > MAX_LABEL_LENGTH) {
            throw new IllegalArgumentException("IDN label exceeds " + MAX_LABEL_LENGTH + " characters when encoded");
        }
        return unicodeLabel;
    }

    private static void validateAsciiLabel(String label) {
        if (label.startsWith("-") || label.endsWith("-")) {
            throw new IllegalArgumentException("host label must not start or end with '-'");
        }
        for (int i = 0; i < label.length(); i++) {
            char c = label.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-';
            if (!ok) {
                throw new IllegalArgumentException("host label contains forbidden character '" + c + "'");
            }
        }
    }

    private static void validateUnicodeLabel(String label) {
        if (label.isEmpty() || label.length() > MAX_LABEL_LENGTH) {
            throw new IllegalArgumentException("host label length invalid");
        }
        if (label.startsWith("-") || label.endsWith("-")) {
            throw new IllegalArgumentException("host label must not start or end with '-'");
        }
        label.codePoints().forEach(cp -> {
            if (cp != '-' && !Character.isLetterOrDigit(cp)) {
                throw new IllegalArgumentException("host label contains forbidden character");
            }
        });
    }

    private static boolean isAscii(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 0x7F) {
                return false;
            }
        }
        return true;
    }
}
