"use client";

// WorkZen HR — platform administration login (#/admin/login).
// Deliberately distinct from the tenant experience: a dark, internal console.
import { useEffect, useRef, useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, CircleAlert, Eye, EyeOff, ShieldCheck } from "lucide-react";
import { toast } from "sonner";
import { MutButton } from "@/components/shared/MutButton";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { Link, navigate } from "@/components/layout/router.client";
import { BASE_DOMAIN } from "@/config/base-domain";
import { resolveMarketingUrl } from "@/shared/tenant/host-topology";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import { readLoginNext, readSessionExpired } from "@/modules/auth/services/login-redirect.client";
import { authErrorMessage, secondFactorErrorMessage } from "@/modules/auth/services/auth-error-copy";
import { APP_NAME } from "@/config/app";
import type { PlatformSessionPayload } from "@/modules/auth/types";

const platformSchema = z.object({
  email: z.email("Enter a valid email address."),
  password: z.string().min(1, "Enter your password."),
});
type PlatformLoginValues = z.infer<typeof platformSchema>;

const inputClassName =
  "h-10 w-full rounded-lg border border-border bg-muted/40 px-3.5 text-sm text-foreground outline-none transition-colors placeholder:text-muted-foreground focus-visible:border-ring focus-visible:bg-background focus-visible:ring-[3px] focus-visible:ring-ring/50";

export default function PlatformLoginPage() {
  const [serverError, setServerError] = useState<string | null>(null);
  const [expiredNotice] = useState(() => readSessionExpired());
  const [submitting, setSubmitting] = useState(false);
  // MFA (V40): revealed after the backend answers MFA_REQUIRED, i.e. once the
  // password has been verified. The code is then required to finish sign-in.
  const [mfaRequired, setMfaRequired] = useState(false);
  const [totpCode, setTotpCode] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const totpInputRef = useRef<HTMLInputElement>(null);
  const [focusTick, setFocusTick] = useState(0);

  // Move focus into the revealed code field once it has painted.
  useEffect(() => {
    if (!mfaRequired) return;
    const frame = requestAnimationFrame(() => totpInputRef.current?.focus());
    return () => cancelAnimationFrame(frame);
  }, [mfaRequired, focusTick]);

  const form = useForm<PlatformLoginValues>({
    resolver: zodResolver(platformSchema),
    defaultValues: { email: "", password: "" },
  });
  const errors = form.formState.errors;

  const onSubmit = async (values: PlatformLoginValues) => {
    setServerError(null);
    setSubmitting(true);
    try {
      await api.post<PlatformSessionPayload>("/api/v1/auth/platform-login", {
        email: values.email.trim().toLowerCase(),
        password: values.password,
        ...(totpCode.trim() ? { totpCode: totpCode.trim() } : {}),
      });
      // Re-fetch /auth/me so both authorization domains are in the store.
      await useSessionStore.getState().refresh();
      toast.success("Signed in");
      // Navigate straight to the dashboard: on the platform host "/admin"
      // externalises to "/login" (the current URL), so the router would no-op
      // and the post-login redirect could stall on the login splash.
      navigate(readLoginNext() ?? "/admin/dashboard");
    } catch (err) {
      if (err instanceof ApiClientError && err.code === "MFA_REQUIRED") {
        setMfaRequired(true);
        // Fixed copy (see auth-error-copy): never echo backend text on an
        // identity boundary, where it can confirm account state.
        setServerError("Enter the 6-digit code from your authenticator app.");
      } else {
        setServerError(mfaRequired ? secondFactorErrorMessage(err) : authErrorMessage(err, "login"));
        if (mfaRequired) setFocusTick((n) => n + 1);
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-canvas px-4 py-10">
      <div className="w-full max-w-sm space-y-5">
        <div className="rounded-lg border border-border bg-card p-6 shadow-modal sm:p-8">
          <div className="flex items-center gap-3.5">
            <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-lg bg-primary text-primary-foreground shadow-card">
              <ShieldCheck className="h-5 w-5" aria-hidden="true" />
            </span>
            <div>
              <h1 className="text-lg font-semibold tracking-tight text-foreground">{APP_NAME} Platform</h1>
              <p className="text-xs text-muted-foreground">Internal administration console</p>
            </div>
          </div>

          {expiredNotice && !serverError && (
            <div
              role="status"
              aria-live="polite"
              className="mt-6 flex items-start gap-2.5 rounded-md border border-info/25 bg-info-subtle px-3 py-2.5 text-sm text-info"
            >
              <CircleAlert className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <p>Your session expired. Sign in again to continue.</p>
            </div>
          )}

          {serverError && (
            <div
              role="alert"
              aria-live="polite"
              className="mt-6 flex items-start gap-2.5 rounded-md border border-danger/25 bg-danger-subtle px-3 py-2.5 text-sm text-danger"
            >
              <CircleAlert className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <p>{serverError}</p>
            </div>
          )}

          <form onSubmit={form.handleSubmit(onSubmit)} className="mt-6 space-y-4" noValidate>
            <div className="space-y-2">
              <label htmlFor="platform-email" className="text-xs font-medium text-muted-foreground">
                Email
              </label>
              <input
                id="platform-email"
                type="email"
                placeholder="you@company.com"
                autoComplete="email"
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
                aria-invalid={!!errors.email}
                aria-describedby={errors.email ? "platform-email-error" : undefined}
                className={inputClassName}
                {...form.register("email")}
              />
              {errors.email && <p id="platform-email-error" className="text-xs text-danger">{errors.email.message}</p>}
            </div>

            <div className="space-y-2">
              <label htmlFor="platform-password" className="text-xs font-medium text-muted-foreground">
                Password
              </label>
              <div className="relative">
                <input
                  id="platform-password"
                  type={showPassword ? "text" : "password"}
                  placeholder="••••••••••"
                  autoComplete="current-password"
                  aria-invalid={!!errors.password}
                  aria-describedby={errors.password ? "platform-password-error" : undefined}
                  className={inputClassName + " pr-10"}
                  {...form.register("password")}
                />
                <button
                  type="button"
                  data-compact=""
                  onClick={() => setShowPassword((v) => !v)}
                  aria-label={showPassword ? "Hide password" : "Show password"}
                  aria-pressed={showPassword}
                  className="absolute inset-y-0 right-0 flex w-10 items-center justify-center rounded-r-md text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                >
                  {showPassword ? (
                    <EyeOff className="h-4 w-4" aria-hidden="true" />
                  ) : (
                    <Eye className="h-4 w-4" aria-hidden="true" />
                  )}
                </button>
              </div>
              {errors.password && <p id="platform-password-error" className="text-xs text-danger">{errors.password.message}</p>}
            </div>

            <div className="flex justify-end">
              <Link
                to="/admin/forgot-password"
                className="rounded-sm text-xs text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              >
                Forgot password?
              </Link>
            </div>

            {mfaRequired && (
              <div className="space-y-2">
                <label htmlFor="platform-totp" className="text-xs font-medium text-muted-foreground">
                  Authenticator code
                </label>
                <input
                  id="platform-totp"
                  ref={totpInputRef}
                  type="text"
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  maxLength={6}
                  placeholder="6-digit code"
                  className={inputClassName + " tracking-[0.3em]"}
                  value={totpCode}
                  onChange={(event) => setTotpCode(event.target.value.replace(/\D/g, "").slice(0, 6))}
                />
                <p className="text-xs text-muted-foreground">
                  Open your authenticator app and enter the current code to finish signing in.
                </p>
              </div>
            )}

            <MutButton
              type="submit"
              loading={submitting}
              className="h-10 w-full bg-primary text-primary-foreground hover:bg-primary/90"
            >
              {mfaRequired ? "Verify & sign in" : "Sign in"}
            </MutButton>
          </form>
        </div>

        <a
          href={resolveMarketingUrl(process.env.NEXT_PUBLIC_MARKETING_URL, BASE_DOMAIN)}
          className="mx-auto flex items-center gap-1 rounded-sm px-1 py-0.5 text-xs text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
        >
          <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" /> Back to website
        </a>
      </div>
    </div>
  );
}
