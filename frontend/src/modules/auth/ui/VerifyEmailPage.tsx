"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { CircleAlert, CircleCheck, Loader2, MailCheck } from "lucide-react";
import { Logo } from "@/components/shared/Logo";
import { Card, CardContent } from "@/components/ui/card";
import { Link } from "@/components/layout/router.client";
import { ApiClientError, api } from "@/shared/middleware/client-api.client";

type VerificationState = "verifying" | "verified" | "invalid" | "error";

interface EmailVerificationResult {
  verified: boolean;
  email: string | null;
}

export default function VerifyEmailPage({ token }: { token: string }) {
  const [state, setState] = useState<VerificationState>(token ? "verifying" : "invalid");
  const [email, setEmail] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const started = useRef(false);

  const verify = useCallback(async (rawToken: string) => {
    setState("verifying");
    setErrorMessage(null);
    try {
      const result = await api.post<EmailVerificationResult>(
        "/api/v1/auth/verify-email",
        { token: rawToken },
      );
      if (result.verified) {
        setEmail(result.email ?? null);
        setState("verified");
      } else {
        setState("invalid");
      }
    } catch (error) {
      if (error instanceof ApiClientError && (error.status === 400 || error.status === 422)) {
        setState("invalid");
      } else {
        setErrorMessage(
          error instanceof ApiClientError
            ? error.message
            : "We could not contact the verification service. Please try again.",
        );
        setState("error");
      }
    }
  }, []);

  useEffect(() => {
    if (!token || started.current) return;
    started.current = true;

    // Keep the token in component memory only after the request starts. Remove
    // it from the address bar/history so it is less likely to be copied or
    // included in a later referrer.
    window.history.replaceState(null, "", window.location.pathname);
    void verify(token);
  }, [token, verify]);

  const title = state === "verified"
    ? "Email verified"
    : state === "verifying"
      ? "Verifying your email"
      : state === "error"
        ? "Verification temporarily unavailable"
        : "Verification link invalid or expired";

  const description = state === "verified"
    ? "Your email address is now verified."
    : state === "verifying"
      ? "Please keep this page open while we verify your one-time link."
      : state === "error"
        ? errorMessage ?? "Please try again in a moment."
        : "This link may have expired, already been used, or be incomplete.";

  return (
    <main className="flex min-h-screen items-center justify-center bg-muted/30 px-4 py-10">
      <div className="w-full max-w-md space-y-6">
        <div className="flex justify-center">
          <Logo />
        </div>
        <Card className="shadow-xs">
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
            <div className="space-y-1">
              <h1 className="text-xl font-semibold tracking-tight">{title}</h1>
              <p className="text-sm text-muted-foreground">{description}</p>
            </div>

            {state === "verified" && email && (
              <p className="rounded-md border bg-muted/30 px-3 py-2 text-sm">
                Verified address: <span className="font-medium">{email}</span>
              </p>
            )}

            {state === "verified" ? (
              <div className="space-y-3">
                <p className="text-sm text-muted-foreground">
                  You can now sign in from your organization&apos;s WorkZen HR workspace.
                </p>
                <Link
                  to="/"
                  className="inline-flex h-10 w-full items-center justify-center rounded-md bg-primary px-4 text-sm font-medium text-primary-foreground transition-colors hover:bg-primary/90"
                >
                  Back to WorkZen HR
                </Link>
              </div>
            ) : state === "error" && token ? (
              <button
                type="button"
                onClick={() => void verify(token)}
                className="inline-flex h-10 w-full items-center justify-center rounded-md bg-primary px-4 text-sm font-medium text-primary-foreground transition-colors hover:bg-primary/90"
              >
                Try again
              </button>
            ) : null}
          </CardContent>
        </Card>
      </div>
    </main>
  );
}
