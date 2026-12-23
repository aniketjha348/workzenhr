"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { CircleAlert, CircleCheck, Loader2, MailCheck } from "lucide-react";
import { Logo } from "@/components/shared/Logo";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Link, navigate } from "@/components/layout/router.client";
import { ApiClientError, api } from "@/shared/middleware/client-api.client";
import { authErrorMessage } from "@/modules/auth/services/auth-error-copy";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import { BASE_DOMAIN } from "@/config/base-domain";
import { parseHostTopology } from "@/shared/tenant/host-topology";

type VerificationState = "required" | "verifying" | "verified" | "invalid" | "sent" | "error";

interface EmailVerificationResult {
  verified: boolean;
  email: string | null;
  /** Always null; raw verification tokens are never returned to the browser. */
  token?: null;
  emailSent?: boolean;
}

export default function VerifyEmailPage({
  token,
  email: initialEmail,
  verified = false,
}: {
  token: string;
  email?: string | null;
  verified?: boolean;
}) {
  const [state, setState] = useState<VerificationState>(
    token && !verified ? "verifying" : verified ? "verified" : initialEmail ? "required" : "invalid",
  );
  const [email, setEmail] = useState<string | null>(initialEmail ?? null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [manualToken, setManualToken] = useState("");
  const [resending, setResending] = useState(false);
  const started = useRef(false);

  const refreshAndContinue = useCallback(async () => {
    try {
      await useSessionStore.getState().refresh();
    } catch {
      // Verification is already complete; a session refresh can be retried on
      // the next navigation if the API is temporarily unavailable.
    }
    const topology = parseHostTopology(
      window.location.hostname,
      BASE_DOMAIN,
    );
    const currentMe = useSessionStore.getState().me;
    if (
      currentMe?.tenant &&
      currentMe.tenant.user.emailVerified !== false &&
      (topology.surface === "tenant" || topology.surface === "local")
    ) {
      navigate("/app", { replace: true });
    }
  }, []);

  const verify = useCallback(async (rawToken: string) => {
    setState("verifying");
    setErrorMessage(null);
    setNotice(null);
    try {
      const result = await api.post<EmailVerificationResult>(
        "/api/v1/auth/verify-email",
        { token: rawToken },
      );
      if (result.verified) {
        setEmail(result.email ?? email ?? null);
        setManualToken("");
        setState("verified");
        void refreshAndContinue();
      } else {
        setState("invalid");
      }
    } catch (error) {
      if (error instanceof ApiClientError && (error.status === 400 || error.status === 422)) {
        setState("invalid");
      } else {
        setErrorMessage(
          error instanceof ApiClientError
            ? authErrorMessage(error, "reset")
            : "We could not contact the verification service. Please try again.",
        );
        setState("error");
      }
    }
  }, [email, refreshAndContinue]);

  useEffect(() => {
    if (!token || verified || started.current) return;
    started.current = true;

    // Keep the token in component memory only after the request starts. Remove
    // it from the address bar/history so it is less likely to be copied or
    // included in a later referrer.
    window.history.replaceState(null, "", window.location.pathname);
    void verify(token);
  }, [token, verified, verify]);

  const resend = async () => {
    setResending(true);
    setErrorMessage(null);
    setNotice(null);
    try {
      const result = await api.post<EmailVerificationResult>(
        "/api/v1/auth/resend-verification",
        {},
      );
      setEmail(result.email ?? email);
      if (result.verified) {
        setState("verified");
        await refreshAndContinue();
      } else if (result.emailSent) {
        setState("sent");
        setNotice("A fresh verification email has been sent. Check your inbox and spam folder.");
        try {
          // The resend just armed the delivery gate server-side; refresh the
          // cached session so tenant calls are not rejected until a manual reload.
          await useSessionStore.getState().refresh();
        } catch {
          // The mail went out; a failed session refresh must not hide that.
        }
      } else {
        setState("error");
        setErrorMessage(
          "We couldn't send the verification email. Email delivery is not configured or is temporarily unavailable. Contact your workspace administrator.",
        );
      }
    } catch (error) {
      setState("error");
      setErrorMessage(
        error instanceof ApiClientError
          ? authErrorMessage(error, "reset")
          : "We could not contact the verification service. Please try again.",
      );
    } finally {
      setResending(false);
    }
  };

  // Same delivery-aware predicate as AppRoot's workspace gate: only an
  // unverified user whose verification mail was actually delivered is locked
  // out. Reached from the banner, the workspace stays usable.
  const sessionUser = useSessionStore.getState().me?.tenant?.user;
  const verificationBlocksWorkspace =
    sessionUser?.emailVerified === false && sessionUser.emailVerificationDelivered === true;

  const title = state === "verified"
    ? "Email verified"
    : state === "verifying"
      ? "Verifying your email"
      : state === "required"
        ? verificationBlocksWorkspace
          ? "Verify your email to unlock your workspace"
          : "Verify your email to keep full access"
        : state === "sent"
          ? "Verification email sent"
          : state === "error"
            ? "Verification temporarily unavailable"
            : "Verification link invalid or expired";

  const description = state === "verified"
    ? "Your email address is now verified."
    : state === "verifying"
      ? "Please keep this page open while we verify your one-time link."
      : state === "required"
        ? verificationBlocksWorkspace
          ? "Workspace access is locked until you verify your email address."
          : "Your workspace is usable, but some account actions need a verified email."
        : state === "sent"
          ? notice ?? "Check your inbox for a fresh verification link."
          : state === "error"
            ? errorMessage ?? "Please try again in a moment."
            : "This link may have expired, already been used, or be incomplete.";

  return (
    <main id="main-content" className="flex min-h-screen items-center justify-center bg-muted/30 px-4 py-10">
      <div className="w-full max-w-md space-y-6">
        <div className="flex justify-center">
          <Logo />
        </div>
        <Card className="p-0 shadow-xs">
          <CardContent className="space-y-4 p-6 sm:p-8">
            <div className="flex h-12 w-12 items-center justify-center rounded-full bg-muted">
              {state === "verified" ? (
                <CircleCheck className="h-6 w-6 text-success" aria-hidden="true" />
              ) : state === "verifying" ? (
                <Loader2 className="h-6 w-6 animate-spin text-muted-foreground" aria-hidden="true" />
              ) : state === "error" ? (
                <CircleAlert className="h-6 w-6 text-destructive" aria-hidden="true" />
              ) : (
                <MailCheck className="h-6 w-6 text-muted-foreground" aria-hidden="true" />
              )}
            </div>
            {/* Async verify/resend outcomes swap this text in place; announce
                them instead of leaving screen-reader users on the old state. */}
            <div className="space-y-1" role="status" aria-live="polite">
              <h1 className="text-xl font-semibold tracking-tight">{title}</h1>
              <p className="text-sm text-muted-foreground">{description}</p>
            </div>

            {email && (
              <p className="rounded-md border bg-muted/30 px-3 py-2 text-sm">
                Email address: <span className="font-medium">{email}</span>
              </p>
            )}

            {(state === "required" || state === "invalid") && (
              <div className="space-y-2">
                <label htmlFor="verification-token" className="text-sm font-medium">
                  Have a token from your email? Paste it here.
                </label>
                <Input
                  id="verification-token"
                  value={manualToken}
                  onChange={(event) => setManualToken(event.target.value)}
                  autoComplete="one-time-code"
                  placeholder="Paste verification token"
                />
                <Button
                  className="w-full"
                  disabled={!manualToken.trim()}
                  onClick={() => void verify(manualToken.trim())}
                >
                  Verify email
                </Button>
              </div>
            )}

            {state === "error" && token && (
              <Button className="w-full" onClick={() => void verify(token)}>
                Try again
              </Button>
            )}

            {email && state !== "verified" && state !== "verifying" && (
              <Button className="w-full" variant="outline" disabled={resending} onClick={() => void resend()}>
                {resending ? "Sending…" : "Resend verification email"}
              </Button>
            )}

            {state === "verified" ? (
              <div className="space-y-3">
                <p className="text-sm text-muted-foreground">
                  {useSessionStore.getState().me?.tenant &&
                  useSessionStore.getState().me?.tenant?.user.emailVerified !== false
                    ? "Your workspace is ready."
                    : "You can now sign in from your organization's WorkZen HR workspace."}
                </p>
                <Link
                  to="/"
                  className="inline-flex h-10 w-full items-center justify-center rounded-md bg-primary px-4 text-sm font-medium text-primary-foreground transition-colors hover:bg-primary/90"
                >
                  Continue
                </Link>
              </div>
            ) : null}
          </CardContent>
        </Card>
      </div>
    </main>
  );
}
