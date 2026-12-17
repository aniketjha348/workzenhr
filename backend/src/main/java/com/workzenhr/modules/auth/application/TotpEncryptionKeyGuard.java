package com.workzenhr.modules.auth.application;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Production-only startup guard for the TOTP encryption key (issue #20).
 *
 * <p>{@code application-prod.yml} requires
 * {@code WORKZENHR_AUTH_TOTP_ENCRYPTION_KEY} with no fallback, but a
 * present-but-empty value would still resolve and boot with plaintext MFA
 * storage. This mirrors the custom-fields prod check: refuse to start instead
 * of silently persisting TOTP shared secrets unencrypted.
 *
 * <p>@Profile("prod") keeps local/dev and test contexts unaffected.
 */
@Component
@Profile("prod")
public class TotpEncryptionKeyGuard implements InitializingBean {

    private final String key;

    public TotpEncryptionKeyGuard(
            @Value("${workzenhr.auth.totp-encryption-key:}") String key) {
        this.key = key;
    }

    @Override
    public void afterPropertiesSet() {
        if (key == null || key.isBlank()) {
            throw new IllegalStateException(
                    "workzenhr.auth.totp-encryption-key is required in production: "
                            + "MFA shared secrets must never be stored as plaintext (issue #20)");
        }
    }
}
