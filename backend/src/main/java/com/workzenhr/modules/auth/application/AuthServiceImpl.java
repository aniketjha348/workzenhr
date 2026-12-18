package com.workzenhr.modules.auth.application;

import com.workzenhr.modules.auth.domain.PlatformUser;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.PlatformUserRepository;
import com.workzenhr.modules.auth.infrastructure.SessionRepository;
import com.workzenhr.modules.auth.infrastructure.TenantRoleRepository;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.platform.tenant.MailPort;
import com.workzenhr.platform.tenant.SignupPaymentPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import com.workzenhr.platform.tenant.TenantProvisioningPort;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link AuthService} implementation: tenant + platform login (BCrypt verify,
 * ACTIVE-only, dummy verification for unknown accounts, DB session with
 * hashed opaque token) and self-service password change (verify current,
 * strength + differ checks, revoke other sessions keeping the current one).
 *
 * <p>Tenant resolution note (foundation wave): the login body carries no
 * tenant id and the host slug maps to a tenant id only through the tenant
 * module, which auth must not import in this wave. Login therefore looks up
 * live tenant users by email, disambiguates multiple candidates by host slug
 * (when it equals a candidate {@code tenantId}) and then by password, and
 * binds the session to the authenticated row's {@code tenantId} — always
 * server-derived, never taken from body/headers. Host-surface binding
 * (tenant subdomain enforcement, TS parity) lands with the tenant wave.
 * Employee EXITED/soft-delete gates likewise await the employees module.
 *
 * <p>Cross-module operations go through tenant foundation ports: workspace
 * branding via {@code TenantDirectoryPort}, self-serve signup provisioning via
 * {@link TenantProvisioningPort}. Razorpay ordering still has no honest
 * implementation until the payment provider lands; it fails with a
 * {@link BusinessException} instead of faking success.
 *
 * <p>Transaction orchestration stays here ({@code @Transactional}); the
 * extracted package-private helpers ({@link EmailVerificationService},
 * {@link AccountLockoutService}, {@link AuthSessionIssuer},
 * {@link TenantLoginResolver}, {@link MfaEnrollmentService},
 * {@link PasswordChangeService}) are plain non-transactional collaborators
 * instantiated from the dependencies injected into this facade, so calls run
 * inside this transaction exactly as the former private methods did.
 */
@Service
@Transactional
public class AuthServiceImpl implements AuthService {

    private final TenantUserRepository tenantUserRepository;
    private final PlatformUserRepository platformUserRepository;
    private final PasswordHasher passwordHasher;
    private final CurrentUserProvider currentUserProvider;
    private final TotpService totpService;
    private final TenantSessionInfoService tenantSessionInfoService;
    private final EmailVerificationService emailVerificationService;
    private final AccountLockoutService accountLockoutService;
    private final AuthSessionIssuer authSessionIssuer;
    private final TenantLoginResolver tenantLoginResolver;
    private final MfaEnrollmentService mfaEnrollmentService;
    private LoginEmailOtpService loginEmailOtpService; // optional (legacy tests)

    /** Optional email OTP second factor; absent = feature off. */
    @Autowired(required = false)
    public void setLoginEmailOtpService(LoginEmailOtpService loginEmailOtpService) {
        this.loginEmailOtpService = loginEmailOtpService;
    }
    private final PasswordChangeService passwordChangeService;
    private final PasswordResetService passwordResetService;
    private final UserPreferencesService userPreferencesService;
    private final TenantProvisioningPort tenantProvisioningPort;
    /** Encrypts TOTP shared secrets at rest when a key is configured (plain otherwise). */
    private final TotpSecretCipher totpSecretCipher;
    // Optional billing-side signup checkout port (null in legacy/test wiring).
    private SignupPaymentPort signupPaymentPort;

    /** Wave AE lockout policy (shared tenant+platform): 5 consecutive failures lock 15 min; reset on success. */
    static final int LOCKOUT_THRESHOLD = AccountLockoutService.LOCKOUT_THRESHOLD;
    static final Duration LOCKOUT_DURATION = AccountLockoutService.LOCKOUT_DURATION;
    static final Duration EMAIL_TOKEN_TTL = EmailVerificationService.EMAIL_TOKEN_TTL;

    public AuthServiceImpl(TenantUserRepository tenantUserRepository,
                           PlatformUserRepository platformUserRepository,
                           TenantRoleRepository tenantRoleRepository,
                           SessionRepository sessionRepository,
                           PasswordHasher passwordHasher,
                           SessionTokenFactory sessionTokenFactory,
                           CurrentUserProvider currentUserProvider,
                           SessionService sessionService) {
        this(tenantUserRepository, platformUserRepository, tenantRoleRepository, sessionRepository,
                passwordHasher, sessionTokenFactory, currentUserProvider, sessionService, new TotpService(), null, null, "", null, "");
    }

    /** Test/back-compat constructor: no workspace projection, payload keeps the stub block. */
    @SuppressWarnings("unused")
    AuthServiceImpl(TenantUserRepository tenantUserRepository,
                    PlatformUserRepository platformUserRepository,
                    TenantRoleRepository tenantRoleRepository,
                    SessionRepository sessionRepository,
                    PasswordHasher passwordHasher,
                    SessionTokenFactory sessionTokenFactory,
                    CurrentUserProvider currentUserProvider,
                    SessionService sessionService,
                    TotpService totpService) {
        this(tenantUserRepository, platformUserRepository, tenantRoleRepository, sessionRepository,
                passwordHasher, sessionTokenFactory, currentUserProvider, sessionService, totpService, null, null, "", null, "");
    }

    /** Test constructor: adds the self-serve provisioning port (no workspace projection). */
    @SuppressWarnings("unused")
    AuthServiceImpl(TenantUserRepository tenantUserRepository,
                    PlatformUserRepository platformUserRepository,
                    TenantRoleRepository tenantRoleRepository,
                    SessionRepository sessionRepository,
                    PasswordHasher passwordHasher,
                    SessionTokenFactory sessionTokenFactory,
                    CurrentUserProvider currentUserProvider,
                    SessionService sessionService,
                    TenantProvisioningPort tenantProvisioningPort) {
        this(tenantUserRepository, platformUserRepository, tenantRoleRepository, sessionRepository,
                passwordHasher, sessionTokenFactory, currentUserProvider, sessionService,
                new TotpService(), null, null, "", tenantProvisioningPort, "");
    }

    /** Back-compat wiring (tests): no TOTP encryption key. */
    AuthServiceImpl(TenantUserRepository tenantUserRepository,
                    PlatformUserRepository platformUserRepository,
                    TenantRoleRepository tenantRoleRepository,
                    SessionRepository sessionRepository,
                    PasswordHasher passwordHasher,
                    SessionTokenFactory sessionTokenFactory,
                    CurrentUserProvider currentUserProvider,
                    SessionService sessionService,
                    TotpService totpService,
                    TenantSessionInfoService tenantSessionInfoService,
                    MailPort mailPort,
                    String emailVerificationBaseUrl,
                    TenantProvisioningPort tenantProvisioningPort) {
        this(tenantUserRepository, platformUserRepository, tenantRoleRepository, sessionRepository,
                passwordHasher, sessionTokenFactory, currentUserProvider, sessionService, totpService,
                tenantSessionInfoService, mailPort, emailVerificationBaseUrl, tenantProvisioningPort, "");
    }

    /** Back-compat wiring: no password-reset link base / audit port. */
    AuthServiceImpl(TenantUserRepository tenantUserRepository,
                    PlatformUserRepository platformUserRepository,
                    TenantRoleRepository tenantRoleRepository,
                    SessionRepository sessionRepository,
                    PasswordHasher passwordHasher,
                    SessionTokenFactory sessionTokenFactory,
                    CurrentUserProvider currentUserProvider,
                    SessionService sessionService,
                    TotpService totpService,
                    TenantSessionInfoService tenantSessionInfoService,
                    MailPort mailPort,
                    String emailVerificationBaseUrl,
                    TenantProvisioningPort tenantProvisioningPort,
                    String totpEncryptionKey) {
        this(tenantUserRepository, platformUserRepository, tenantRoleRepository, sessionRepository,
                passwordHasher, sessionTokenFactory, currentUserProvider, sessionService, totpService,
                tenantSessionInfoService, mailPort, emailVerificationBaseUrl, tenantProvisioningPort,
                totpEncryptionKey, "", "", null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AuthServiceImpl(TenantUserRepository tenantUserRepository,
                           PlatformUserRepository platformUserRepository,
                           TenantRoleRepository tenantRoleRepository,
                           SessionRepository sessionRepository,
                           PasswordHasher passwordHasher,
                           SessionTokenFactory sessionTokenFactory,
                           CurrentUserProvider currentUserProvider,
                           SessionService sessionService,
                           TotpService totpService,
                           TenantSessionInfoService tenantSessionInfoService,
                           MailPort mailPort,
                           @org.springframework.beans.factory.annotation.Value("${workzenhr.mail.verification.base-url:}") String emailVerificationBaseUrl,
                           @org.springframework.lang.Nullable TenantProvisioningPort tenantProvisioningPort,
                           @org.springframework.beans.factory.annotation.Value("${workzenhr.auth.totp-encryption-key:}") String totpEncryptionKey,
                           @org.springframework.beans.factory.annotation.Value("${workzenhr.mail.reset.base-url:}") String passwordResetBaseUrl,
                           @org.springframework.beans.factory.annotation.Value("${workzenhr.tenant.admin-host:}") String tenantAdminHost,
                           @org.springframework.lang.Nullable TenantAuditPort tenantAuditPort) {
        this.tenantUserRepository = tenantUserRepository;
        this.platformUserRepository = platformUserRepository;
        this.passwordHasher = passwordHasher;
        this.currentUserProvider = currentUserProvider;
        this.totpService = totpService == null ? new TotpService() : totpService;
        this.tenantSessionInfoService = tenantSessionInfoService;
        this.emailVerificationService = new EmailVerificationService(tenantUserRepository, mailPort, emailVerificationBaseUrl);
        this.accountLockoutService = new AccountLockoutService(tenantUserRepository, platformUserRepository);
        this.authSessionIssuer = new AuthSessionIssuer(sessionRepository, sessionTokenFactory, sessionService);
        this.tenantLoginResolver = new TenantLoginResolver(passwordHasher, tenantRoleRepository);
        this.totpSecretCipher = new TotpSecretCipher(totpEncryptionKey);
        this.mfaEnrollmentService = new MfaEnrollmentService(tenantUserRepository, platformUserRepository,
                currentUserProvider, passwordHasher, this.totpService, this.totpSecretCipher);
        this.passwordChangeService = new PasswordChangeService(passwordHasher);
        this.passwordResetService = new PasswordResetService(tenantUserRepository, platformUserRepository,
                passwordHasher, mailPort, passwordResetBaseUrl, emailVerificationBaseUrl,
                tenantAdminHost, this.authSessionIssuer, tenantAuditPort);
        this.userPreferencesService = new UserPreferencesService(currentUserProvider, tenantUserRepository);
        this.tenantProvisioningPort = tenantProvisioningPort;
    }

    /** Optional per-email password-reset throttle (null in minimal/test wiring). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPasswordResetRateLimiter(LoginRateLimiter loginRateLimiter) {
        this.passwordResetService.setRateLimiter(loginRateLimiter);
    }

    /** Optional billing-side signup checkout port (absent = order creation unavailable). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSignupPaymentPort(SignupPaymentPort signupPaymentPort) {
        this.signupPaymentPort = signupPaymentPort;
    }

    @Override
    public TenantSessionResponse loginTenant(TenantLoginRequest request, AuthAttemptContext context) {
        String email = request == null ? null : trim(request.email());
        String password = request == null ? null : request.password();
        if (email == null || email.isBlank() || password == null) {
            throw invalidCredentials("Incorrect workspace, email or password.");
        }
        String slug = parseHostSlug(context == null ? null : context.host());

        // A host-resolved suspended/deleted workspace must not mint sessions,
        // even though /auth/login is public (the boundary filter only guards
        // /tenant/**). Unknown hosts keep the legacy candidate resolution.
        TenantContextHolder.get().ifPresent(tenant -> {
            if (!tenant.active()) {
                throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                        "This workspace is not active. Contact your administrator.");
            }
        });

        List<TenantUser> candidates = tenantUserRepository.findByEmailAndDeletedAtIsNull(email);
        if (candidates == null || candidates.isEmpty()) {
            passwordHasher.verifyAgainstDummy(password);
            throw invalidCredentials("Incorrect workspace, email or password.");
        }

        // Scope candidates to the host-resolved tenant before lockout handling.
        // Without this, the same email in tenants A and B would let failed
        // logins against one workspace increment (or trip) the other
        // workspace's lockout counter — a cross-tenant denial of service.
        boolean tenantBound = TenantContextHolder.get().isPresent();
        List<TenantUser> scoped = scopeToRequestTenant(candidates);
        if (scoped.isEmpty()) {
            passwordHasher.verifyAgainstDummy(password);
            throw invalidCredentials("Incorrect workspace, email or password.");
        }

        // Wave AE lockout pre-check: locked account -> generic 403, no password/TOTP oracle. Expired locks fall through.
        accountLockoutService.assertNoTenantLocked(scoped);
        TenantUser user;
        try {
            user = tenantLoginResolver.resolveTenantLoginUser(scoped, password, slug);
        } catch (BusinessException ex) {
            // Only attribute a failure when the request is bound to a tenant
            // (normal tenant-host login) or the email is unambiguous. An
            // unbound public/apex host must not be able to lock an account it
            // cannot prove it is targeting.
            if (scoped.size() == 1 && (tenantBound || candidates.size() == 1)) {
                accountLockoutService.registerTenantLoginFailure(scoped.get(0));
            }
            throw ex;
        }
        // Status checked only after password verification (TS parity): account
        // state must not leak to callers who do not hold the password. Only
        // ACTIVE logins authenticate (INVITED/DISABLED fail closed).
        if (!"ACTIVE".equals(user.getStatus())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "This account has been deactivated. Contact your workspace admin.");
        }

        // Wave AE MFA: enrolled users must present a valid TOTP code; wrong codes count toward lockout.
        // RFC 6238 §5.2 replay guard: a code is single-use. The accepted time
        // step is persisted, so replaying the same code inside its ±1 step
        // window (or an older one) is rejected instead of minting a session.
        if (Boolean.TRUE.equals(user.getTotpEnabled())) {
            String totpSecret = totpSecretCipher.decrypt(user.getTotpSecret());
            if (totpSecret == null || totpSecret.isBlank()) {
                // Fail closed: an enrolled account whose secret is missing or
                // cannot be decrypted must never skip MFA and log in.
                throw new BusinessException("MFA_UNAVAILABLE", 503,
                        "Two-factor authentication is unavailable for this account. "
                                + "Contact your workspace administrator.");
            }
            long step = totpService.verifyStep(
                    totpSecret, request == null ? null : request.totpCode(), Instant.now());
            if (step < 0) {
                accountLockoutService.registerTenantLoginFailure(user);
                throw invalidCredentials("Incorrect workspace, email or password.");
            }
            if (TotpService.isReplay(step, user.getTotpLastStep())) {
                // Do not increment the lockout counter: a legitimate retry must
                // not be able to lock the account whose code it just used.
                throw invalidCredentials("Incorrect workspace, email or password.");
            }
            user.setTotpLastStep(step);
        } else if (loginEmailOtpService != null && loginEmailOtpService.required(user)) {
            // Optional email OTP second factor (admin-enabled, default off).
            // First call without a code issues and mails one; the second call
            // carries the code. Wrong codes count toward lockout.
            String emailOtpCode = request == null ? null : request.emailOtpCode();
            if (emailOtpCode == null || emailOtpCode.isBlank()) {
                loginEmailOtpService.issue(user);
                throw new BusinessException("EMAIL_OTP_REQUIRED", 401,
                        "We emailed you a one-time sign-in code. Enter it to continue.");
            }
            try {
                loginEmailOtpService.verify(user, emailOtpCode);
            } catch (BusinessException ex) {
                accountLockoutService.registerTenantLoginFailure(user);
                throw ex;
            }
        }

        LocalDateTime now = LocalDateTime.now();
        accountLockoutService.recordTenantLoginSuccess(user, now);
        authSessionIssuer.createSession(SessionScope.TENANT, user.getId(), user.getTenantId(), user.getRole(), context, now);

        List<String> permissions = tenantLoginResolver.resolveTenantPermissions(user);
        TenantSessionUser sessionUser = new TenantSessionUser(
                user.getId(), SessionPayloads.displayName(user.getEmail()), user.getEmail(),
                user.getRole(), user.getStatus(), user.getEmployeeId(),
                Boolean.TRUE.equals(user.getMustChangePassword()),
                user.getEmailVerified() == null || Boolean.TRUE.equals(user.getEmailVerified()));
        TenantSessionInfo sessionInfo = tenantSessionInfoService == null
                ? new TenantSessionInfo(SessionPayloads.tenantInfo(user.getTenantId()), List.of())
                : tenantSessionInfoService.forTenant(user.getTenantId());
        return new TenantSessionResponse(
                "tenant", sessionUser, sessionInfo.info(), permissions, sessionInfo.planModules());
    }

    @Override
    public PlatformSessionResponse loginPlatform(PlatformLoginRequest request, AuthAttemptContext context) {
        String email = request == null ? null : trim(request.email());
        String password = request == null ? null : request.password();
        if (email == null || email.isBlank() || password == null) {
            throw invalidCredentials("Incorrect email or password.");
        }

        Optional<PlatformUser> found = platformUserRepository.findByEmailAndDeletedAtIsNull(email);
        if (found.isEmpty()) {
            passwordHasher.verifyAgainstDummy(password);
            throw invalidCredentials("Incorrect email or password.");
        }
        PlatformUser user = found.get();
        accountLockoutService.assertNotLocked(user.getLockedUntil());
        if (!passwordHasher.matches(password, user.getPasswordHash())) {
            accountLockoutService.registerPlatformLoginFailure(user);
            throw invalidCredentials("Incorrect email or password.");
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "This account has been deactivated.");
        }

        // Operator MFA (V40): enrolled platform accounts must present a valid
        // TOTP code. Wrong/replayed codes count toward the shared lockout; a
        // missing code returns a distinct MFA_REQUIRED code so the console can
        // reveal the code field without failing the whole attempt.
        if (Boolean.TRUE.equals(user.getTotpEnabled())) {
            String code = request.totpCode();
            if (code == null || code.isBlank()) {
                throw new BusinessException("MFA_REQUIRED", 401,
                        "Enter the 6-digit code from your authenticator app.");
            }
            String totpSecret = totpSecretCipher.decrypt(user.getTotpSecret());
            if (totpSecret == null || totpSecret.isBlank()) {
                // Fail closed: never skip MFA because the stored secret is unreadable.
                throw new BusinessException("MFA_UNAVAILABLE", 503,
                        "Two-factor authentication is unavailable for this account. "
                                + "Contact your platform administrator.");
            }
            long step = totpService.verifyStep(totpSecret, code, Instant.now());
            if (step < 0) {
                accountLockoutService.registerPlatformLoginFailure(user);
                throw invalidCredentials("Incorrect email or password.");
            }
            if (TotpService.isReplay(step, user.getTotpLastStep())) {
                // Same rule as tenant login: a legitimate retry must not lock
                // the account whose code it just used.
                throw invalidCredentials("Incorrect email or password.");
            }
            user.setTotpLastStep(step);
        }

        LocalDateTime now = LocalDateTime.now();
        accountLockoutService.recordPlatformLoginSuccess(user, now);
        authSessionIssuer.createSession(SessionScope.PLATFORM, user.getId(), null, user.getRole(), context, now);

        PlatformSessionUser sessionUser = new PlatformSessionUser(
                user.getId(), user.getName(), user.getEmail(), user.getRole(),
                Boolean.TRUE.equals(user.getMustChangePassword()));
        return new PlatformSessionResponse("platform", sessionUser);
    }

    @Override
    public TenantSessionResponse signup(SignupRequest request, AuthAttemptContext context) {
        if (tenantProvisioningPort == null) {
            // Minimal context (unit tests / provisioning not wired): fail
            // honestly rather than half-creating a workspace.
            throw unavailable("Self-serve signup provisioning is not available in this deployment.");
        }
        if (request == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Signup details are required.");
        }
        String email = request.email() == null ? null : request.email().trim().toLowerCase(java.util.Locale.ROOT);
        String slug = request.slug() == null ? "" : request.slug().trim().toLowerCase(java.util.Locale.ROOT);
        String orgName = trim(request.orgName());
        String ownerName = trim(request.name());
        String planKey = request.planKey() == null ? "" : request.planKey().trim();

        // Slug rules are the same ones the public probe and the operator
        // console use (format, reserved names, live tenant lookup).
        if (tenantSessionInfoService != null) {
            java.util.Optional<String> slugError = tenantSessionInfoService.slugAvailabilityError(slug);
            if (slugError.isPresent()) {
                throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, slugError.get());
            }
        }
        if (orgName == null || ownerName == null || email == null || planKey.isEmpty()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Organization, owner and plan details are required.");
        }
        PasswordChangeService.assertPasswordStrength(request.password());

        TenantProvisioningPort.ProvisionedOwner owner = tenantProvisioningPort.provisionWorkspace(
                new TenantProvisioningPort.ProvisionRequest(
                        orgName, slug, trim(request.industry()), trim(request.companySize()),
                        ownerName, email, passwordHasher.hash(request.password()), planKey));

        // Send the first verification email as part of owner onboarding. The
        // raw token is never returned to the browser when delivery is unavailable.
        tenantUserRepository.findByIdAndTenantIdAndDeletedAtIsNull(owner.userId(), owner.tenantId())
                .ifPresent(emailVerificationService::resendVerification);

        LocalDateTime now = LocalDateTime.now();
        authSessionIssuer.createSession(SessionScope.TENANT, owner.userId(), owner.tenantId(),
                owner.ownerRole(), context, now);

        TenantSessionUser sessionUser = new TenantSessionUser(
                owner.userId(), ownerName, owner.ownerEmail(), owner.ownerRole(),
                owner.ownerStatus(), owner.ownerEmployeeId(), false, false);
        TenantSessionInfo sessionInfo = tenantSessionInfoService == null
                ? new TenantSessionInfo(SessionPayloads.tenantInfo(owner.tenantId()), List.of())
                : tenantSessionInfoService.forTenant(owner.tenantId());
        return new TenantSessionResponse(
                "tenant", sessionUser, sessionInfo.info(),
                TenantPermissions.resolve(owner.ownerRole()), sessionInfo.planModules());
    }

    @Override
    public ChangePasswordResponse changePassword(ChangePasswordRequest request) {
        // Plain current* forms (not require*): password change is the one
        // operation allowed while mustChangePassword is set.
        Optional<CurrentUser> tenantCurrent = currentUserProvider.currentTenantUser();
        if (tenantCurrent.isPresent()) {
            CurrentUser current = tenantCurrent.get();
            TenantUser user = tenantUserRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(current.userId(), current.tenantId())
                    .orElseThrow(() -> new BusinessException(
                            ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue."));
            passwordChangeService.rotatePassword(request, user.getPasswordHash());
            user.setPasswordHash(passwordHasher.hash(request.newPassword()));
            user.setMustChangePassword(false);
            tenantUserRepository.save(user);
            authSessionIssuer.revokeOtherSessions(SessionScope.TENANT, user.getId());
            return new ChangePasswordResponse(true, "tenant");
        }

        Optional<CurrentUser> platformCurrent = currentUserProvider.currentPlatformUser();
        if (platformCurrent.isPresent()) {
            CurrentUser current = platformCurrent.get();
            PlatformUser user = platformUserRepository
                    .findFirstByIdAndDeletedAtIsNull(current.userId())
                    .orElseThrow(() -> new BusinessException(
                            ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue."));
            passwordChangeService.rotatePassword(request, user.getPasswordHash());
            user.setPasswordHash(passwordHasher.hash(request.newPassword()));
            user.setMustChangePassword(false);
            platformUserRepository.save(user);
            authSessionIssuer.revokeOtherSessions(SessionScope.PLATFORM, user.getId());
            return new ChangePasswordResponse(true, "platform");
        }

        throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue.");
    }

    @Override
    public ForgotPasswordResponse forgotPassword(ForgotPasswordRequest request, AuthAttemptContext context) {
        return passwordResetService.requestReset(request, context);
    }

    @Override
    public ResetPasswordResponse resetPassword(ResetPasswordRequest request, AuthAttemptContext context) {
        return passwordResetService.confirmReset(request, context);
    }

    @Override
    public UserPreferencesResponse getPreferences() {
        return userPreferencesService.get();
    }

    @Override
    public UserPreferencesResponse updatePreferences(UpdateUserPreferencesRequest request) {
        return userPreferencesService.update(request);
    }

    @Override
    public SlugCheckResponse checkSlugAvailability(SlugCheckRequest request) {
        if (tenantSessionInfoService == null) {
            // No tenant directory wired (unit-test / minimal context): never
            // claim availability on a guess.
            return new SlugCheckResponse(false, "Slug availability check is temporarily unavailable.");
        }
        return tenantSessionInfoService.slugAvailabilityError(request.slug())
                .map(error -> new SlugCheckResponse(false, error))
                .orElseGet(() -> new SlugCheckResponse(true, null));
    }

    @Override
    public WorkspaceResponse resolveWorkspace(String slug) {
        return (tenantSessionInfoService == null
                ? java.util.Optional.<WorkspaceResponse>empty()
                : tenantSessionInfoService.resolveWorkspace(slug))
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404, "Workspace not found."));
    }

    @Override
    public RazorpayOrderResponse createRazorpayOrder(RazorpayOrderRequest request) {
        if (signupPaymentPort == null) {
            throw unavailable("Razorpay order creation is not yet available in the Java backend.");
        }
        if (request == null || request.planKey() == null || request.planKey().isBlank()
                || request.seats() == null || request.seats() < 1) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "A plan key and at least one seat are required.");
        }
        SignupPaymentPort.SignupOrder order =
                signupPaymentPort.createSignupOrder(request.planKey(), request.seats());
        return new RazorpayOrderResponse(
                order.orderId(),
                order.amountPaise(),
                order.currency(),
                order.keyId(),
                new RazorpayPlanInfo(order.planKey(), order.planName()),
                order.seats());
    }

    @Override
    public EmailVerificationResponse verifyEmail(VerifyEmailRequest request) {
        return emailVerificationService.verifyEmail(request);
    }

    @Override
    public EmailVerificationResponse resendVerification() {
        CurrentUser current = currentUserProvider.currentTenantUser()
                .orElseThrow(() -> new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue."));
        TenantUser user = tenantUserRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(current.userId(), current.tenantId())
                .orElseThrow(() -> new BusinessException(ErrorCodes.UNAUTHORIZED, 401, "Please sign in to continue."));
        return emailVerificationService.resendVerification(user);
    }

    @Override
    public MfaSetupResponse mfaSetup(MfaSetupRequest request) {
        return mfaEnrollmentService.mfaSetup(request == null ? null : request.currentPassword());
    }

    @Override
    public MfaStatusResponse mfaConfirm(MfaConfirmRequest request) {
        return mfaEnrollmentService.mfaConfirm(request);
    }

    @Override
    public MfaStatusResponse mfaDisable(MfaDisableRequest request) {
        return mfaEnrollmentService.mfaDisable(request);
    }

    @Override
    public MfaStatusResponse mfaStatus() {
        return mfaEnrollmentService.mfaStatus();
    }

    /**
     * First host label as slug ({@code acme.example.com} -&gt; {@code acme}),
     * or {@code null} for apex/localhost/IP-style hosts. Used only to narrow
     * multi-tenant email candidates; never trusted as tenant identity.
     */
    static String parseHostSlug(String host) {
        return TenantLoginResolver.parseHostSlug(host);
    }

    /**
     * Narrows email candidates to the tenant resolved from the request host
     * (bound by {@code TenantResolutionFilter} before auth runs). When the
     * host resolves no tenant (apex/localhost/platform host), the legacy
     * unresolved candidate list is returned unchanged so password-based
     * disambiguation still works.
     *
     * <p>A bound tenant that does not own the email yields an empty list:
     * the caller answers the generic credential error and, critically, never
     * touches another tenant's lockout counter.
     */
    private static List<TenantUser> scopeToRequestTenant(List<TenantUser> candidates) {
        Optional<TenantContext> hostTenant = TenantContextHolder.get();
        if (hostTenant.isEmpty()) {
            return candidates;
        }
        String tenantId = hostTenant.get().tenantId();
        return candidates.stream()
                .filter(candidate -> tenantId.equals(candidate.getTenantId()))
                .toList();
    }

    private static BusinessException invalidCredentials(String message) {
        return new BusinessException(ErrorCodes.UNAUTHORIZED, 401, message);
    }

    private static BusinessException unavailable(String message) {
        return new BusinessException(ErrorCodes.INTERNAL_ERROR, 503, message);
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
