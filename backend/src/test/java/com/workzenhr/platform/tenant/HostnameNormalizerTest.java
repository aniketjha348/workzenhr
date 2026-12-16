package com.workzenhr.platform.tenant;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostnameNormalizerTest {

    // -- normalize: happy paths -------------------------------------------

    @Test
    void lowercasesUppercaseHost() {
        assertEquals("acme.example.com", HostnameNormalizer.normalize("ACME.Example.COM"));
    }

    @Test
    void trimsSurroundingWhitespace() {
        assertEquals("acme.example.com", HostnameNormalizer.normalize("  acme.example.com  "));
    }

    @Test
    void stripsSingleTrailingDot() {
        assertEquals("acme.example.com", HostnameNormalizer.normalize("acme.example.com."));
    }

    @Test
    void stripsPort() {
        assertEquals("acme.example.com", HostnameNormalizer.normalize("acme.example.com:8443"));
    }

    @Test
    void stripsTrailingDotWithPortAndLowercases() {
        assertEquals("acme.example.com", HostnameNormalizer.normalize("ACME.example.com.:8443"));
    }

    @Test
    void decodesPunycodeLabelToUnicode() {
        assertEquals("bücher.example.com", HostnameNormalizer.normalize("xn--bcher-kva.example.com"));
    }

    @Test
    void decodesUppercasePunycodeWithPortAndTrailingDot() {
        assertEquals("bücher.example.com", HostnameNormalizer.normalize("XN--BCHER-KVA.example.COM.:8443"));
    }

    @Test
    void keepsUnicodeLabelAndConvergesWithPunycode() {
        assertEquals("bücher.example.com", HostnameNormalizer.normalize("bücher.example.com"));
        assertEquals(
                HostnameNormalizer.normalize("bücher.example.com"),
                HostnameNormalizer.normalize("xn--bcher-kva.example.com"));
    }

    @Test
    void acceptsLocalhostAsSyntacticallyValidHost() {
        assertEquals("localhost", HostnameNormalizer.normalize("LOCALHOST:3000"));
    }

    // -- normalize: rejections ---------------------------------------------

    @Test
    void rejectsNullEmptyAndBlank() {
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize(null));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize(""));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("   "));
    }

    @Test
    void rejectsSlashAndAtSign() {
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("acme.example.com/path"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("user@acme.example.com"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("https://acme.example.com"));
    }

    @Test
    void rejectsUnderscoreAndInteriorWhitespace() {
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("ac_me.example.com"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("acme .example.com"));
    }

    @Test
    void rejectsEmptyLabelsAndEdgeHyphens() {
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("acme..example.com"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize(".acme.example.com"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("acme.example.com.."));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("-acme.example.com"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("acme-.example.com"));
    }

    @Test
    void rejectsMalformedPortsAndIpLiterals() {
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("acme.example.com:abc"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("acme.example.com:"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("acme.example.com:99999"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("acme.example.com:0"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("[::1]:8443"));
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("::1"));
    }

    @Test
    void rejectsMalformedPunycodeAndOverlongLabel() {
        assertThrows(IllegalArgumentException.class, () -> HostnameNormalizer.normalize("xn--.example.com"));
        String longLabel = "a".repeat(HostnameNormalizer.MAX_LABEL_LENGTH + 1);
        assertThrows(
                IllegalArgumentException.class,
                () -> HostnameNormalizer.normalize(longLabel + ".example.com"));
    }

    @Test
    void tryNormalizeIsEmptyForInvalidInput() {
        assertEquals(Optional.of("acme.example.com"), HostnameNormalizer.tryNormalize("ACME.example.com:443"));
        assertTrue(HostnameNormalizer.tryNormalize("bad/host").isEmpty());
        assertTrue(HostnameNormalizer.tryNormalize(null).isEmpty());
    }

    // -- isAdminHost --------------------------------------------------------

    @Test
    void isAdminHostComparesNormalizedForms() {
        assertTrue(HostnameNormalizer.isAdminHost("ADMIN.example.com:443", "admin.example.com."));
        assertTrue(HostnameNormalizer.isAdminHost("admin.example.com", "Admin.Example.Com"));
        assertFalse(HostnameNormalizer.isAdminHost("acme.example.com", "admin.example.com"));
        assertFalse(HostnameNormalizer.isAdminHost("admin.example.com", "platform.example.com"));
    }

    @Test
    void isAdminHostIsFalseForInvalidOrNullInput() {
        assertFalse(HostnameNormalizer.isAdminHost("bad/host", "admin.example.com"));
        assertFalse(HostnameNormalizer.isAdminHost(null, "admin.example.com"));
        assertFalse(HostnameNormalizer.isAdminHost("admin.example.com", null));
    }

    // -- tenantSlugFromHost --------------------------------------------------

    @Test
    void extractsTenantSubdomain() {
        assertEquals(
                Optional.of("acme"),
                HostnameNormalizer.tenantSlugFromHost("acme.example.com", "example.com"));
        assertEquals(
                Optional.of("acme"),
                HostnameNormalizer.tenantSlugFromHost("ACME.example.com.:8443", "EXAMPLE.com."));
    }

    @Test
    void apexIsNotATenant() {
        assertTrue(HostnameNormalizer.tenantSlugFromHost("example.com", "example.com").isEmpty());
    }

    @Test
    void adminPlatformAndWwwAreNotTenants() {
        assertTrue(HostnameNormalizer.tenantSlugFromHost("admin.example.com", "example.com").isEmpty());
        assertTrue(HostnameNormalizer.tenantSlugFromHost("platform.example.com", "example.com").isEmpty());
        assertTrue(HostnameNormalizer.tenantSlugFromHost("www.example.com", "example.com").isEmpty());
    }

    @Test
    void configuredAdminHostIsNotATenant() {
        assertTrue(HostnameNormalizer
                .tenantSlugFromHost("ops.example.com", "example.com", "ops.example.com")
                .isEmpty());
        assertEquals(
                Optional.of("acme"),
                HostnameNormalizer.tenantSlugFromHost("acme.example.com", "example.com", "ops.example.com"));
    }

    @Test
    void nestedAndForeignHostsYieldNoSlug() {
        assertTrue(HostnameNormalizer.tenantSlugFromHost("foo.bar.example.com", "example.com").isEmpty());
        assertTrue(HostnameNormalizer.tenantSlugFromHost("acme.other.com", "example.com").isEmpty());
        assertTrue(HostnameNormalizer.tenantSlugFromHost("localhost", "example.com").isEmpty());
    }

    @Test
    void nonSlugShapedLabelsYieldNoSlug() {
        // Slugs are 3-30 chars (legacy SLUG_RE) with no edge hyphens.
        assertTrue(HostnameNormalizer.tenantSlugFromHost("ab.example.com", "example.com").isEmpty());
        String thirtyOneChars = "a".repeat(31);
        assertTrue(HostnameNormalizer
                .tenantSlugFromHost(thirtyOneChars + ".example.com", "example.com")
                .isEmpty());
        assertTrue(HostnameNormalizer.tenantSlugFromHost("-acme.example.com", "example.com").isEmpty());
    }

    @Test
    void invalidInputsYieldEmptySlugNeverThrow() {
        assertTrue(HostnameNormalizer.tenantSlugFromHost("bad/host", "example.com").isEmpty());
        assertTrue(HostnameNormalizer.tenantSlugFromHost(null, "example.com").isEmpty());
        assertTrue(HostnameNormalizer.tenantSlugFromHost("acme.example.com", null).isEmpty());
        assertTrue(HostnameNormalizer.tenantSlugFromHost("acme.example.com", "bad_suffix.com").isEmpty());
    }
}
