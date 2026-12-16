package com.workzenhr.modules.documents.infrastructure;

import java.util.Set;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Fails fast on an unknown storage driver name. Without this, a typo (e.g.
 * {@code S3}) matches neither driver bean, and the context dies later with an
 * obscure missing-bean error on {@code DocumentStorageService}.
 */
@Configuration
class DocumentStorageValidationConfig {

    static final Set<String> DRIVERS = Set.of("local", "s3");

    static void validateDriver(String driver) {
        if (driver == null || !DRIVERS.contains(driver)) {
            throw new IllegalStateException(
                    "Unknown storage driver '" + driver + "' (expected one of " + DRIVERS + ")");
        }
    }

    @Bean
    InitializingBean storageDriverCheck(@Value("${workzenhr.documents.storage-driver}") String driver) {
        return () -> validateDriver(driver);
    }
}
