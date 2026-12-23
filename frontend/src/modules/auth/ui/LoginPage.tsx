"use client";

// WorkZen HR — tenant login (#/login).
// Split screen: a workspace sign-in form on the left, a dark brand panel on the
// right. The workspace field resolves live against GET /api/v1/auth/workspace.

import { BASE_DOMAIN } from "@/config/base-domain";
import { useEffect, useRef, useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { CircleAlert, Eye, EyeOff } from "lucide-react";
import { toast } from "sonner";
import { Logo } from "@/components/shared/Logo";
import { MutButton } from "@/components/shared/MutButton";
import { ThemeSwitcher } from "@/components/shared/ThemeSwitcher";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Form, FormControl, FormField, FormItem, FormLabel, FormMessage } from "@/components/ui/form";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { initials } from "@/shared/utils/format";
import { Link, navigate } from "@/components/layout/router.client";
import { parseHostTopology } from "@/shared/tenant/host-topology";
import { brandOnLight } from "@/shared/utils/brand-color";
import { WorkspaceNotFoundPage } from "@/components/shared/ErrorPages";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import { readLoginNext, readSessionExpired } from "@/modules/auth/services/login-redirect.client";
import { authErrorMessage, secondFactorErrorMessage } from "@/modules/auth/services/auth-error-copy";
import type { TenantSessionPayload } from "@/modules/auth/types";
import { LoginBrandPanel } from "./LoginBrandPanel";

// Deployment base domain for workspace hints (must match the platform setting).

/** Tenant slug when the page is served from a workspace subdomain. */
function hostWorkspaceSlug(): string | null {
  if (typeof window === "undefined") return null;
  const topology = parseHostTopology(window.location.hostname, BASE_DOMAIN);
  return topology.surface === "tenant" ? topology.slug : null;
}

const loginSchema = z.object({
  email: z.email("Enter a valid email address."),
  password: z.string().min(1, "Enter your password."),
});
type LoginValues = z.infer<typeof loginSchema>;

interface WorkspaceInfo {
  name: string;
  logoText: string | null;
  brandColor: string;
}

type Resolution =
  | { state: "idle" }
  | { state: "checking" }
  | { state: "found"; info: WorkspaceInfo }
  | { state: "missing" };

export default function LoginPage() {
  // The workspace is part of the address (acme.example.com) and is locked in
  // the form; there is no manual slug entry.
  const hostSlug = hostWorkspaceSlug() ?? "";
  const [serverError, setServerError] = useState<string | null>(null);
  // LoginPage only renders after AppRoot's mount gate, so reading the query
  // string in a lazy initializer cannot cause an SSR/hydration mismatch.
  const [expiredNotice] = useState(() => readSessionExpired());
  const [submitting, setSubmitting] = useState(false);
  // MFA: revealed after the backend answers MFA_REQUIRED (password already
  // verified). Without this field an enrolled member could never sign in.
  const [mfaRequired, setMfaRequired] = useState(false);
  const [totpCode, setTotpCode] = useState("");
  const [emailOtpCode, setEmailOtpCode] = useState("");
  const [emailOtpRequired, setEmailOtpRequired] = useState(false);
  const totpInputRef = useRef<HTMLInputElement>(null);
  const emailOtpInputRef = useRef<HTMLInputElement>(null);
  const [focusTick, setFocusTick] = useState(0);
  const [showPassword, setShowPassword] = useState(false);
  // Start in "checking" when a workspace host is present: the effect below must
  // not call setState synchronously (cascading render).
  const [resolution, setResolution] = useState<Resolution>(() =>
    hostSlug ? { state: "checking" } : { state: "idle" }
  );

  const form = useForm<LoginValues>({
    resolver: zodResolver(loginSchema),
    defaultValues: {
      email: "",
      password: "",
    },
  });

  // Move focus into the code field after the MFA / email-OTP step paints:
  // focus would otherwise remain on the submit button with no visible next
  // action for keyboard and screen-reader users.
  useEffect(() => {
    if (!mfaRequired && !emailOtpRequired) return;
    const target = mfaRequired ? totpInputRef.current : emailOtpInputRef.current;
    const frame = requestAnimationFrame(() => target?.focus());
    return () => cancelAnimationFrame(frame);
  }, [mfaRequired, emailOtpRequired, focusTick]);

  // Workspace branding for the locked host (name/logo/brand).
  useEffect(() => {
    if (!hostSlug) return;
    let cancelled = false;
    (async () => {
      try {
        const info = await api.get<WorkspaceInfo>(`/api/v1/auth/workspace?slug=${encodeURIComponent(hostSlug)}`);
        if (!cancelled) setResolution({ state: "found", info });
      } catch (err) {
        if (cancelled) return;
        // 404 => the subdomain has no workspace; anything else is transient.
        if (err instanceof ApiClientError && err.status === 404) setResolution({ state: "missing" });
        else setResolution({ state: "idle" });
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [hostSlug]);

  const onSubmit = async (values: LoginValues) => {
    setServerError(null);
    setSubmitting(true);
    try {
      await api.post<TenantSessionPayload>("/api/v1/auth/login", {
        email: values.email.trim(),
        password: values.password,
        ...(totpCode.trim() ? { totpCode: totpCode.trim() } : {}),
        ...(emailOtpCode.trim() ? { emailOtpCode: emailOtpCode.trim() } : {}),
      });
      // Re-fetch /auth/me so both authorization domains (tenant + platform)
      // are represented in the store before the route guard runs.
      await useSessionStore.getState().refresh();
      toast.success("Welcome back");
      navigate(readLoginNext() ?? "/app");
    } catch (err) {
      if (err instanceof ApiClientError && err.code === "MFA_REQUIRED") {
        setMfaRequired(true);
        // Fixed copy: a backend message naming the missing factor would leak
        // account state to whoever typed the address.
        setServerError("Enter the 6-digit code from your authenticator app.");
      } else if (err instanceof ApiClientError && err.code === "EMAIL_OTP_REQUIRED") {
        // Second step: the backend mailed a 6-digit code; ask for it instead
        // of showing a scary "couldn't sign in" alert.
        setEmailOtpRequired(true);
        setServerError(null);
      } else {
        setServerError(
          mfaRequired || emailOtpRequired
            ? secondFactorErrorMessage(err)
            : authErrorMessage(err, "login")
        );
        // A rejected code should leave the caret in the code field for an
        // immediate retry instead of on the submit button.
        if (mfaRequired || emailOtpRequired) setFocusTick((n) => n + 1);
      }
    } finally {
      setSubmitting(false);
    }
  };

  // Unknown workspace subdomain: render a real 404 instead of a login form.
  if (resolution.state === "missing") return <WorkspaceNotFoundPage slug={hostSlug} />;

  return (
    <div id="main-content" className="flex min-h-screen bg-background">
      {/* ---- Left: sign-in form ---- */}
      <div className="flex w-full flex-col lg:w-[480px] lg:shrink-0 lg:border-r">
        <div className="flex justify-end px-4 pt-4">
          <ThemeSwitcher />
        </div>
        <div className="mx-auto flex w-full max-w-sm flex-1 flex-col justify-center gap-7 px-6 pb-10 pt-4 sm:px-8">
          <div className="space-y-3">
            <Logo />
            <div>
              <h1 className="text-xl font-semibold tracking-tight">Sign in to your workspace</h1>
              <p className="mt-1 text-sm text-muted-foreground">
                Enter your credentials to continue.
              </p>
            </div>
          </div>

          {expiredNotice && !serverError && (
            <Alert variant="info" role="status" aria-live="polite">
              <CircleAlert aria-hidden="true" />
              <AlertTitle>Session expired</AlertTitle>
              <AlertDescription>Your session expired. Sign in again to continue.</AlertDescription>
            </Alert>
          )}

          {serverError && (
            <Alert variant="destructive" role="alert" aria-live="polite">
              <CircleAlert aria-hidden="true" />
              <AlertTitle>Couldn&apos;t sign in</AlertTitle>
              <AlertDescription>{serverError}</AlertDescription>
            </Alert>
          )}

          <Form {...form}>
            <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4" noValidate>
              {/* Workspace identity comes from the subdomain — read-only. */}
              {hostSlug && (
                <div className="flex items-center gap-2.5 rounded-md border bg-muted/30 px-3 py-2.5">
                  <span
                    className={
                      resolution.state === "found"
                        ? "flex h-8 w-8 shrink-0 items-center justify-center rounded-md text-xs font-semibold text-white"
                        : "flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-primary text-xs font-semibold text-primary-foreground"
                    }
                    style={
                      // brandOnLight darkens pale brand colours so the white
                      // chip text stays readable (FE-N06).
                      resolution.state === "found"
                        ? { backgroundColor: brandOnLight(resolution.info.brandColor) ?? resolution.info.brandColor }
                        : undefined
                    }
                  >
                    {resolution.state === "found"
                      ? resolution.info.logoText || initials(resolution.info.name)
                      : hostSlug.slice(0, 2).toUpperCase()}
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-sm font-medium">
                      {resolution.state === "found" ? resolution.info.name : hostSlug}
                    </span>
                    <span className="block truncate text-xs text-muted-foreground">
                      {hostSlug}.{BASE_DOMAIN}
                    </span>
                  </span>
                </div>
              )}

              <FormField
                control={form.control}
                name="email"
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>Work email</FormLabel>
                    <FormControl>
                      <Input
                        type="email"
                        placeholder="you@company.com"
                        autoComplete="email"
                        autoCapitalize="none"
                        autoCorrect="off"
                        spellCheck={false}
                        className="h-10"
                        {...field}
                      />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />

              <FormField
                control={form.control}
                name="password"
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>Password</FormLabel>
                    <div className="relative">
                      <FormControl>
                        <Input
                          type={showPassword ? "text" : "password"}
                          placeholder="••••••••"
                          autoComplete="current-password"
                          className="h-10 pr-10"
                          {...field}
                        />
                      </FormControl>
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
                    <FormMessage />
                  </FormItem>
                )}
              />

              <div className="flex justify-end">
                <Link
                  to="/forgot-password"
                  className="rounded-sm text-xs font-medium text-primary-strong transition-colors hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                >
                  Forgot password?
                </Link>
              </div>

              {mfaRequired && (
                <div className="space-y-2">
                  <Label htmlFor="login-totp">Authenticator code</Label>
                  <Input
                    id="login-totp"
                    ref={totpInputRef}
                    type="text"
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    maxLength={6}
                    placeholder="123456"
                    aria-describedby="login-totp-help"
                    className="h-10 font-mono tracking-[0.3em] tabular-nums"
                    value={totpCode}
                    onChange={(event) => setTotpCode(event.target.value.replace(/\D/g, "").slice(0, 6))}
                  />
                  <p id="login-totp-help" className="text-xs text-muted-foreground">
                    Open your authenticator app and enter the current code to finish signing in.
                  </p>
                </div>
              )}

              {/* Independent of mfaRequired: the backend can require both
                  factors in sequence, and hiding one trapped users in a loop. */}
              {emailOtpRequired && (
                <div className="space-y-2">
                  <Label htmlFor="login-email-otp">Email sign-in code</Label>
                  <Input
                    id="login-email-otp"
                    ref={emailOtpInputRef}
                    type="text"
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    maxLength={6}
                    placeholder="123456"
                    aria-describedby="login-email-otp-help"
                    className="h-10 font-mono tracking-[0.3em] tabular-nums"
                    value={emailOtpCode}
                    onChange={(event) => setEmailOtpCode(event.target.value.replace(/\D/g, "").slice(0, 6))}
                  />
                  <p id="login-email-otp-help" className="text-xs text-muted-foreground">
                    We emailed you a 6-digit code. It expires in 10 minutes - submit again to resend.
                  </p>
                </div>
              )}

              <MutButton type="submit" size="lg" className="w-full" loading={submitting}>
                {mfaRequired || emailOtpRequired ? "Verify & sign in" : "Sign in"}
              </MutButton>
            </form>
          </Form>
        </div>
      </div>

      {/* ---- Right: brand panel ---- */}
      <LoginBrandPanel />
    </div>
  );
}
