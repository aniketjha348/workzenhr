package com.workzenhr.modules.auth.api;

import com.workzenhr.modules.auth.application.AuthAttemptContext;
import com.workzenhr.modules.auth.application.AuthService;
import com.workzenhr.modules.auth.application.ChangePasswordRequest;
import com.workzenhr.modules.auth.application.ChangePasswordResponse;
import com.workzenhr.modules.auth.application.EmailVerificationResponse;
import com.workzenhr.modules.auth.application.ForgotPasswordRequest;
import com.workzenhr.modules.auth.application.ForgotPasswordResponse;
import com.workzenhr.modules.auth.application.IssuedTokenHolder;
import com.workzenhr.modules.auth.application.LogoutRequest;
import com.workzenhr.modules.auth.application.LogoutResponse;
import com.workzenhr.modules.auth.application.MeResponse;
import com.workzenhr.modules.auth.application.MfaConfirmRequest;
import com.workzenhr.modules.auth.application.MfaDisableRequest;
import com.workzenhr.modules.auth.application.MfaSetupRequest;
import com.workzenhr.modules.auth.application.MfaSetupResponse;
import com.workzenhr.modules.auth.application.MfaStatusResponse;
import com.workzenhr.modules.auth.application.PlatformLoginRequest;
import com.workzenhr.modules.auth.application.PlatformSessionResponse;
import com.workzenhr.modules.auth.application.ResetPasswordRequest;
import com.workzenhr.modules.auth.application.ResetPasswordResponse;
import com.workzenhr.modules.auth.application.RevokeSessionsResponse;
import com.workzenhr.modules.auth.application.SessionListResponse;
import com.workzenhr.modules.auth.application.SessionService;
import com.workzenhr.modules.auth.application.SignupRequest;
import com.workzenhr.modules.auth.application.SlugCheckRequest;
import com.workzenhr.modules.auth.application.SlugCheckResponse;
import com.workzenhr.modules.auth.application.TenantLoginRequest;
import com.workzenhr.modules.auth.application.TenantSessionResponse;
import com.workzenhr.modules.auth.application.UpdateUserPreferencesRequest;
import com.workzenhr.modules.auth.application.UserPreferencesResponse;
import com.workzenhr.modules.auth.application.VerifyEmailRequest;
import com.workzenhr.modules.auth.application.WorkspaceResponse;
import com.workzenhr.modules.auth.application.WorkspaceResponse;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Auth endpoints under {@code /api/v1/auth} — mirrors the nine TS routes in
 * {@code src/app/api/v1/auth/*} (implementations in
 * {@code src/modules/auth/api/auth/*}). Host-surface gates and rate limiting /
 * lockout remain filter-layer concerns (see docs/modules/auth.md); this
 * controller forwards request facts to the application services and owns the
 * session-cookie transport: on a successful login/signup it consumes the raw
 * token deposited in {@link IssuedTokenHolder} and writes the host-only
 * {@code workzenhr_session} cookie (see {@link SessionCookieSupport}); on
 * logout it clears that cookie after the service revokes the session.
 *
 * <p>CSRF: the {@code workzenhr_csrf} cookie is written on session creation
 * and cleared on logout; {@code ServerIdentityBoundaryFilter} (backed by
 * {@code CsrfSupport}'s constant-time compare) enforces the double-submit
 * header check on cookie-authenticated mutations.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final SessionService sessionService;

    public AuthController(AuthService authService, SessionService sessionService) {
        this.authService = authService;
        this.sessionService = sessionService;
    }

    private AuthAttemptContext attemptContext(HttpServletRequest request) {
        return new AuthAttemptContext(
                request.getHeader("Host"),
                request.getRemoteAddr(),
                request.getHeader("User-Agent"));
    }

    /**
     * Runs a minting action and, only on success, turns a deposited raw token
     * into the session cookie. The holder is consumed (one-shot) and cleared
     * in {@code finally} so no token leaks across pooled-thread requests.
     * An empty holder (e.g. {@code changePassword}, which mints nothing and
     * keeps the current session/token valid) sets no cookie and — crucially
     * there — does not clear the existing cookie either.
     */
    private <T> T withIssuedSessionCookie(HttpServletRequest httpRequest,
                                          HttpServletResponse httpResponse,
                                          Supplier<T> action) {
        try {
            T result = action.get();
            IssuedTokenHolder.consume().ifPresent(token ->
                    {
                        boolean secure = SessionCookieSupport.isSecureRequest(httpRequest);
                        SessionCookieSupport.writeSessionCookie(httpResponse, token, secure);
                        CsrfSupport.writeCookie(httpResponse, CsrfSupport.newToken(), secure);
                    });
            return result;
        } finally {
            IssuedTokenHolder.clear();
        }
    }

    /** POST /api/v1/auth/login — tenant sign-in (workspace from the host subdomain). */
    @PostMapping("/login")
    public ApiResponse<TenantSessionResponse> loginTenant(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse,
            @Valid @RequestBody TenantLoginRequest request) {
        return ApiResponse.ok(withIssuedSessionCookie(httpRequest, httpResponse,
                () -> authService.loginTenant(request, attemptContext(httpRequest))));
    }

    /** POST /api/v1/auth/platform-login — platform (operator console) sign-in. */
    @PostMapping("/platform-login")
    public ApiResponse<PlatformSessionResponse> loginPlatform(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse,
            @Valid @RequestBody PlatformLoginRequest request) {
        return ApiResponse.ok(withIssuedSessionCookie(httpRequest, httpResponse,
                () -> authService.loginPlatform(request, attemptContext(httpRequest))));
    }

    /** POST /api/v1/auth/signup — self-serve workspace provisioning + owner auto-login. */
    @PostMapping("/signup")
    public ApiResponse<TenantSessionResponse> signup(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse,
            @Valid @RequestBody SignupRequest request) {
        return ApiResponse.ok(withIssuedSessionCookie(httpRequest, httpResponse,
                () -> authService.signup(request, attemptContext(httpRequest))));
    }

    /** POST /api/v1/auth/logout — revokes the current session for one scope. */
    @PostMapping("/logout")
    public ApiResponse<LogoutResponse> logout(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse,
            @Valid @RequestBody LogoutRequest request) {
        try {
            LogoutResponse result = sessionService.logout(SessionScope.fromApiValue(request.scope()));
            {
                boolean secure = SessionCookieSupport.isSecureRequest(httpRequest);
                SessionCookieSupport.writeClearCookie(httpResponse, secure);
                CsrfSupport.writeClearCookie(httpResponse, secure);
            }
            return ApiResponse.ok(result);
        } finally {
            IssuedTokenHolder.clear();
        }
    }

    /** GET /api/v1/auth/me — session resolution for both authorization domains. */
    @GetMapping("/me")
    public ApiResponse<MeResponse> me() {
        return ApiResponse.ok(sessionService.getMe());
    }

    /** GET /api/v1/auth/sessions - live sessions/devices of the caller in one scope. */
    @GetMapping("/sessions")
    public ApiResponse<SessionListResponse> sessions(
            @RequestParam(name = "scope", required = false, defaultValue = "TENANT") String scope) {
        return ApiResponse.ok(sessionService.listSessions(SessionScope.fromApiValue(scope)));
    }

    /** DELETE /api/v1/auth/sessions/{id} - revoke one of the caller's own sessions. */
    @DeleteMapping("/sessions/{id}")
    public ApiResponse<RevokeSessionsResponse> revokeSession(
            @PathVariable String id,
            @RequestParam(name = "scope", required = false, defaultValue = "TENANT") String scope) {
        return ApiResponse.ok(sessionService.revokeSession(SessionScope.fromApiValue(scope), id));
    }

    /** POST /api/v1/auth/sessions/revoke-others - sign out every other device. */
    @PostMapping("/sessions/revoke-others")
    public ApiResponse<RevokeSessionsResponse> revokeOtherSessions(
            @RequestParam(name = "scope", required = false, defaultValue = "TENANT") String scope) {
        return ApiResponse.ok(sessionService.revokeOtherSessions(SessionScope.fromApiValue(scope)));
    }

    /**
     * POST /api/v1/auth/forgot-password — starts the self-service reset flow.
     * Always 202 with the same neutral body (no account enumeration).
     */
    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<ForgotPasswordResponse> forgotPassword(
            HttpServletRequest httpRequest,
            @Valid @RequestBody ForgotPasswordRequest request) {
        return ApiResponse.ok(authService.forgotPassword(request, attemptContext(httpRequest)));
    }

    /**
     * POST /api/v1/auth/reset-password — completes the flow with the emailed
     * single-use token: sets the new password, clears lockout and revokes all
     * sessions for the account.
     */
    @PostMapping("/reset-password")
    public ApiResponse<ResetPasswordResponse> resetPassword(
            HttpServletRequest httpRequest,
            @Valid @RequestBody ResetPasswordRequest request) {
        return ApiResponse.ok(authService.resetPassword(request, attemptContext(httpRequest)));
    }

    /** GET /api/v1/auth/preferences - caller's stored account preferences. */
    @GetMapping("/preferences")
    public ApiResponse<UserPreferencesResponse> getPreferences() {
        return ApiResponse.ok(authService.getPreferences());
    }

    /** PUT /api/v1/auth/preferences - merge allow-listed account preferences. */
    @PutMapping("/preferences")
    public ApiResponse<UserPreferencesResponse> updatePreferences(
            @Valid @RequestBody UpdateUserPreferencesRequest request) {
        return ApiResponse.ok(authService.updatePreferences(request));
    }

    /** POST /api/v1/auth/slug-check — workspace slug availability probe. */
    @PostMapping("/slug-check")
    public ApiResponse<SlugCheckResponse> slugCheck(@Valid @RequestBody SlugCheckRequest request) {
        return ApiResponse.ok(authService.checkSlugAvailability(request));
    }

    /** GET /api/v1/auth/workspace?slug= — public workspace branding for the login screen. */
    @GetMapping("/workspace")
    public ApiResponse<WorkspaceResponse> workspace(@RequestParam String slug) {
        return ApiResponse.ok(authService.resolveWorkspace(slug));
    }

    /** POST /api/v1/auth/verify-email - confirms an email-verification token (Wave AE). */
    @PostMapping("/verify-email")
    public ApiResponse<EmailVerificationResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        return ApiResponse.ok(authService.verifyEmail(request));
    }

    /** POST /api/v1/auth/resend-verification - issues a fresh token for the signed-in tenant user (Wave AE). */
    @PostMapping("/resend-verification")
    public ApiResponse<EmailVerificationResponse> resendVerification() {
        return ApiResponse.ok(authService.resendVerification());
    }

    /** POST /api/v1/auth/mfa/setup - starts TOTP enrolment after current-password re-authentication. */
    @PostMapping("/mfa/setup")
    public ApiResponse<MfaSetupResponse> mfaSetup(@Valid @RequestBody MfaSetupRequest request) {
        return ApiResponse.ok(authService.mfaSetup(request));
    }

    /** POST /api/v1/auth/mfa/confirm - confirms enrolment with a 6-digit code and enables MFA (Wave BI). */
    @PostMapping("/mfa/confirm")
    public ApiResponse<MfaStatusResponse> mfaConfirm(@Valid @RequestBody MfaConfirmRequest request) {
        return ApiResponse.ok(authService.mfaConfirm(request));
    }

    /** POST /api/v1/auth/mfa/disable - disables MFA after password re-check (Wave BI). */
    @PostMapping("/mfa/disable")
    public ApiResponse<MfaStatusResponse> mfaDisable(@Valid @RequestBody MfaDisableRequest request) {
        return ApiResponse.ok(authService.mfaDisable(request));
    }

    /** GET /api/v1/auth/mfa/status - MFA state for the signed-in tenant user; never exposes the secret (Wave BI). */
    @GetMapping("/mfa/status")
    public ApiResponse<MfaStatusResponse> mfaStatus() {
        return ApiResponse.ok(authService.mfaStatus());
    }

    /**
     * POST /api/v1/auth/change-password — self-service password change (signed-in user).
     * The service revokes other sessions and keeps the current one, minting no
     * new token; the helper therefore sends no {@code Set-Cookie} here and the
     * browser keeps its still-valid cookie.
     */
    @PostMapping("/change-password")
    public ApiResponse<ChangePasswordResponse> changePassword(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse,
            @Valid @RequestBody ChangePasswordRequest request) {
        return ApiResponse.ok(withIssuedSessionCookie(httpRequest, httpResponse,
                () -> authService.changePassword(request)));
    }
}
