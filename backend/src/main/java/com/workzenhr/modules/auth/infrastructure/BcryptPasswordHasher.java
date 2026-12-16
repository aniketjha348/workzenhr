package com.workzenhr.modules.auth.infrastructure;

import com.workzenhr.modules.auth.application.PasswordHasher;
import java.util.UUID;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * BCrypt adapter (strength 12) implementing {@link PasswordHasher}.
 * Spring's encoder already returns {@code false} for stored values that are
 * not BCrypt-shaped (e.g. legacy TS scrypt {@code salt:hash} strings); the
 * catch below additionally guarantees {@link #matches} never throws on
 * malformed input.
 */
@Component
public class BcryptPasswordHasher implements PasswordHasher {

    public static final int STRENGTH = 12;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(STRENGTH);

    private volatile String dummyHash;

    @Override
    public String hash(String rawPassword) {
        if (rawPassword == null) {
            throw new IllegalArgumentException("rawPassword must not be null");
        }
        return encoder.encode(rawPassword);
    }

    @Override
    public boolean matches(String rawPassword, String encodedPassword) {
        if (rawPassword == null || encodedPassword == null || encodedPassword.isBlank()) {
            return false;
        }
        try {
            return encoder.matches(rawPassword, encodedPassword);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean verifyAgainstDummy(String rawPassword) {
        return matches(rawPassword, dummyHash());
    }

    private String dummyHash() {
        String local = dummyHash;
        if (local == null) {
            synchronized (this) {
                local = dummyHash;
                if (local == null) {
                    local = encoder.encode(UUID.randomUUID().toString());
                    dummyHash = local;
                }
            }
        }
        return local;
    }
}
