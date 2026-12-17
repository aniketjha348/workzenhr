package com.workzenhr.modules.auth.infrastructure;

import com.workzenhr.modules.auth.application.SessionTokenFactory;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * {@link SessionTokenFactory} adapter: {@link SecureRandom} 32-byte tokens
 * (Base64Url, no padding, 43 chars) and SHA-256 hex digests for storage.
 *
 * <p>{@link #SESSION_TTL} is the absolute expiry applied at session creation
 * (30 days). On top of that absolute cap, {@code AuthSessionFilter} enforces
 * an idle timeout ({@code workzenhr.auth.session.idle-timeout}, default 8h,
 * #21): a session unused for longer is revoked on its next request.
 */
@Component
public class SecureSessionTokenFactory implements SessionTokenFactory {

    public static final Duration SESSION_TTL = Duration.ofDays(30);
    private static final int TOKEN_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();

    @Override
    public String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Override
    public String hashToken(String token) {
        Objects.requireNonNull(token, "token must not be null");
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is guaranteed on every Java platform.
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    @Override
    public Duration timeToLive() {
        return SESSION_TTL;
    }
}
