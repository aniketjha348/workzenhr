package com.workzenhr.modules.auth.application;

import com.workzenhr.modules.auth.domain.SessionScope;
import java.util.Optional;

/**
 * Session lifecycle for already-authenticated callers — port of TS
 * {@code session.service.server.ts} ({@code getMePayloads}) and the
 * {@code revokeCurrentSession} / {@code currentSessionId} helpers in
 * {@code session-lifecycle.server.ts}. Session creation happens inside the
 * login/signup flows of {@link AuthService}; the credential/cookie mechanism
 * is not expressed here (see docs/modules/auth.md).
 *
 * <p>A browser may hold a tenant and a platform session at once; the two
 * domains never mix, and logging out of one leaves the other alive.
 */
public interface SessionService {

    /** Both-domain session resolution behind {@code GET /auth/me}. */
    MeResponse getMe();

    /** Revokes the caller's current session in {@code scope} (no-op when signed out). */
    LogoutResponse logout(SessionScope scope);

    /** Id of the caller's current session in {@code scope}, if signed in there. */
    Optional<String> currentSessionId(SessionScope scope);
}
