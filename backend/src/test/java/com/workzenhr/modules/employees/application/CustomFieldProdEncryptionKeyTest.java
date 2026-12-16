package com.workzenhr.modules.employees.application;

import com.workzenhr.modules.employees.infrastructure.CustomFieldDefRepository;
import com.workzenhr.modules.employees.infrastructure.CustomFieldValueRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Prod-profile fail-closed rule for the custom-field encryption key: with the
 * {@code prod} profile active, a blank/absent
 * {@code workzenhr.custom-fields.encryption-key} must be rejected at startup
 * ({@link CustomFieldServiceImpl#initEncryptionKey()}) instead of silently
 * disabling encryption (plaintext storage). Outside prod, blank keeps the
 * legacy opt-in behaviour (encryption disabled).
 *
 * <p>Fields are wired by reflection — the same direct-construction pattern
 * {@link CustomFieldServiceImplTest} uses via {@code setEncryptionKeyBase64} —
 * because this service is unit-tested without a Spring context.
 */
class CustomFieldProdEncryptionKeyTest {

    private static final String VALID_KEY = Base64.getEncoder().encodeToString(new byte[32]);

    /** Service over mock repos with the raw key config + active profiles set as Spring would inject them. */
    private CustomFieldServiceImpl newService(String encryptionKeyBase64, boolean prod) throws Exception {
        CustomFieldServiceImpl service = new CustomFieldServiceImpl(
                mock(EmployeeRepository.class),
                mock(CustomFieldDefRepository.class),
                mock(CustomFieldValueRepository.class));
        setField(service, "encryptionKeyBase64", encryptionKeyBase64);
        if (prod) {
            StandardEnvironment environment = new StandardEnvironment();
            environment.setActiveProfiles("prod");
            setField(service, "environment", environment);
        }
        return service;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = CustomFieldServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    // ---- prod profile: blank/absent key rejected at startup ----

    @Test
    void prodProfileRejectsEmptyEncryptionKey() throws Exception {
        CustomFieldServiceImpl service = newService("", true);
        IllegalStateException ex = assertThrows(IllegalStateException.class, service::initEncryptionKey);
        assertTrue(ex.getMessage().contains("encryption-key"), ex.getMessage());
    }

    @Test
    void prodProfileRejectsAbsentEncryptionKey() throws Exception {
        CustomFieldServiceImpl service = newService(null, true);
        IllegalStateException ex = assertThrows(IllegalStateException.class, service::initEncryptionKey);
        assertTrue(ex.getMessage().contains("encryption-key"), ex.getMessage());
    }

    @Test
    void prodProfileRejectsWhitespaceEncryptionKey() throws Exception {
        CustomFieldServiceImpl service = newService("   ", true);
        IllegalStateException ex = assertThrows(IllegalStateException.class, service::initEncryptionKey);
        assertTrue(ex.getMessage().contains("encryption-key"), ex.getMessage());
    }

    @Test
    void prodProfileAcceptsValidEncryptionKey() throws Exception {
        CustomFieldServiceImpl service = newService(VALID_KEY, true);
        assertDoesNotThrow(service::initEncryptionKey);
        assertTrue(service.encryptionEnabled());
    }

    // ---- non-prod: legacy opt-in behaviour unchanged ----

    @Test
    void nonProdBlankEncryptionKeyStillDisablesEncryption() throws Exception {
        CustomFieldServiceImpl service = newService("", false);
        assertDoesNotThrow(service::initEncryptionKey);
        assertFalse(service.encryptionEnabled());
    }

    @Test
    void nonProdNullEncryptionKeyStillDisablesEncryption() throws Exception {
        CustomFieldServiceImpl service = newService(null, false);
        assertDoesNotThrow(service::initEncryptionKey);
        assertFalse(service.encryptionEnabled());
    }

    /** Sanity: the fixture key really is 32 bytes, so prod acceptance above is not vacuous. */
    @Test
    void fixtureKeyDecodesTo32Bytes() {
        assertTrue(Arrays.equals(Base64.getDecoder().decode(VALID_KEY), new byte[32]));
    }
}
