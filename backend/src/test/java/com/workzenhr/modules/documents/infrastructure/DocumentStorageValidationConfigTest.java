package com.workzenhr.modules.documents.infrastructure;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DocumentStorageValidationConfigTest {

    @Test
    void acceptsKnownDrivers() {
        assertThatCode(() -> DocumentStorageValidationConfig.validateDriver("local")).doesNotThrowAnyException();
        assertThatCode(() -> DocumentStorageValidationConfig.validateDriver("s3")).doesNotThrowAnyException();
    }

    @Test
    void rejectsUnknownDriverLoudly() {
        assertThatThrownBy(() -> DocumentStorageValidationConfig.validateDriver("S3"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unknown storage driver");
        assertThatThrownBy(() -> DocumentStorageValidationConfig.validateDriver(null))
                .isInstanceOf(IllegalStateException.class);
    }
}
