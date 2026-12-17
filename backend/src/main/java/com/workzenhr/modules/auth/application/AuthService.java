package com.workzenhr.modules.auth.application;

/**
 * Public / self-service auth operations — port of the TS services
 * {@code tenant-login.service.server}, {@code platform-login.service.server},
 * {@code signup.service.server}, {@code change-password.service.server},
 * {@code workspace.service.server} (slug check + workspace resolve) and
 * {@code razorpay-order.service.server}. HTTP concerns that TS keeps in the
 * route handlers (body parsing, host-surface gate, rate limiting, lockout
 * check, cookie attach) stay controller/filter concerns; this service
 * receives the route-derived {@link AuthAttemptContext} where TS did.
 *
 * <p>Business-rule violations surface as
 * {@code com.workzenhr.common.BusinessException}. Cross-module reads the TS
 * flows depend on (tenant/plan/subscription lookups, platform settings,
 * audit writes, Razorpay client, tenant provisioning side-effects) are
 * implementation TODOs — see docs/modules/auth.md.
 */
public interface AuthService {

    /**
     * Tenant sign-in. The workspace is resolved from the host subdomain in
     * {@code context.host()}, never from the body. On success a tenant
     * session exists and the tenant session payload is returned.
     */
    TenantSessionResponse loginTenant(TenantLoginRequest request, AuthAttemptContext context);

    /** Platform (operator-console) sign-in; separate authorization domain. */
    PlatformSessionResponse loginPlatform(PlatformLoginRequest request, AuthAttemptContext context);

    /**
     * Self-serve signup: provisions a new workspace + owner account and
     * auto-signs the owner in. Self-serve signup may only provision a free
     * plan (priced-plan gate is a service rule, as in TS).
     */
    TenantSessionResponse signup(SignupRequest request, AuthAttemptContext context);

    /**
     * Rotates the signed-in tenant or platform user's password and revokes
     * their other sessions. The only operation allowed while
     * {@code mustChangePassword} is set.
     */
    ChangePasswordResponse changePassword(ChangePasswordRequest request);

    /**
     * Self-service password reset request. Always answers with the same
     * neutral acknowledgement (no account enumeration); when a live ACTIVE
     * account matches, a single-use hashed token with a 30-minute TTL is
     * stored and the reset link is delivered through the mail port.
     */
    ForgotPasswordResponse forgotPassword(ForgotPasswordRequest request, AuthAttemptContext context);

    /**
     * Completes a self-service password reset: validates the single-use token
     * (hash, expiry, tenant scope), enforces password strength, replaces the
     * password hash, clears lockout state, revokes all sessions and records an
     * audit event.
     */
    ResetPasswordResponse resetPassword(ResetPasswordRequest request, AuthAttemptContext context);

    /** Signed-in tenant user's stored account preferences (allow-listed keys only). */
    UserPreferencesResponse getPreferences();

    /** Merges allow-listed account preferences for the signed-in tenant user. */
    UserPreferencesResponse updatePreferences(UpdateUserPreferencesRequest request);

    /** Workspace slug availability probe (normalized server-side). */
    SlugCheckResponse checkSlugAvailability(SlugCheckRequest request);

    /** Public workspace branding for the login screen; BusinessException when unknown. */
    WorkspaceResponse resolveWorkspace(String slug);

    /** Creates a Razorpay order for a paid-plan signup (amount server-side). */
    RazorpayOrderResponse createRazorpayOrder(RazorpayOrderRequest request);
    /** Confirms an email-verification token (raw in body; only SHA-256 hash stored). */
    EmailVerificationResponse verifyEmail(VerifyEmailRequest request);

    /**
     * Issues a fresh token for the signed-in tenant user and, when mail is
     * configured, delivers it via the foundation MailPort. The RAW token is
     * returned once only when mail was NOT sent (not configured/failed), for
     * out-of-band delivery; on a {@code SENT} result it is null. Nothing is
     * ever faked as sent.
     */
    EmailVerificationResponse resendVerification();

    /** Starts TOTP enrolment for the signed-in tenant user: stores a fresh pending secret and returns it once (with otpauth URI). Login stays unaffected until confirmation. */
    MfaSetupResponse mfaSetup(MfaSetupRequest request);

    /** Confirms pending TOTP enrolment with a 6-digit code; enables MFA on success. */
    MfaStatusResponse mfaConfirm(MfaConfirmRequest request);

    /** Disables MFA and clears the stored secret; requires the account password. */
    MfaStatusResponse mfaDisable(MfaDisableRequest request);

    /** Reports MFA state (enabled/pending) for the signed-in tenant user; never exposes the secret. */
    MfaStatusResponse mfaStatus();
}
