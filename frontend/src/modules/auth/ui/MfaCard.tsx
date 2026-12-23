"use client";

// MFA (TOTP) self-service card — Wave BI.
// Backend: POST /api/v1/auth/mfa/setup|confirm|disable, GET /api/v1/auth/mfa/status.
// The enrolment secret + otpauth URI are shown exactly once after setup;
// status/settings never expose the secret again.

import { useEffect, useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, Copy, ShieldCheck, ShieldOff } from "lucide-react";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiClientError, api } from "@/shared/middleware/client-api.client";

interface MfaStatus {
  enabled: boolean;
  pending: boolean;
}

interface MfaSetup {
  secret: string;
  otpauthUri: string;
  enabled: boolean;
}

export function MfaCard() {
  const qc = useQueryClient();
  const [setup, setSetup] = useState<MfaSetup | null>(null);
  const [code, setCode] = useState("");
  const [password, setPassword] = useState("");
  const [setupPassword, setSetupPassword] = useState("");
  const [copiedSecret, setCopiedSecret] = useState(false);
  const codeInputRef = useRef<HTMLInputElement>(null);

  // After setup mints a secret, put the caret in the confirm-code field so
  // keyboard users can complete enrolment without tabbing past the secret.
  useEffect(() => {
    if (!setup) return;
    const frame = requestAnimationFrame(() => codeInputRef.current?.focus());
    return () => cancelAnimationFrame(frame);
  }, [setup]);

  const invalidate = () => {
    void qc.invalidateQueries({ queryKey: ["auth", "mfa-status"] });
  };

  const statusQ = useQuery({
    queryKey: ["auth", "mfa-status"],
    queryFn: ({ signal }) => api.get<MfaStatus>("/api/v1/auth/mfa/status", signal),
  });

  const setupMutation = useMutation({
    mutationFn: () => api.post<MfaSetup>("/api/v1/auth/mfa/setup", { currentPassword: setupPassword }),
    onSuccess: (data) => {
      setSetup(data);
      setSetupPassword("");
      setCode("");
      invalidate();
      toast.success("Authenticator setup started — confirm with a code to enable two-factor sign-in.");
    },
    onError: (e: Error) => toast.error(e.message),
  });

  const confirmMutation = useMutation({
    mutationFn: () =>
      api.post<MfaStatus>("/api/v1/auth/mfa/confirm", { code: code.trim() }),
    onSuccess: () => {
      setSetup(null);
      setCode("");
      invalidate();
      toast.success("Two-factor authentication enabled.");
    },
    onError: (e: Error) => toast.error(e.message),
  });

  const disableMutation = useMutation({
    mutationFn: () => api.post<MfaStatus>("/api/v1/auth/mfa/disable", { password }),
    onSuccess: () => {
      setPassword("");
      setSetup(null);
      invalidate();
      toast.success("Two-factor authentication disabled.");
    },
    onError: (e: Error) => toast.error(e.message),
  });

  const status = statusQ.data;
  const enabled = Boolean(status?.enabled);
  const pending = Boolean(status?.pending) || setup != null;

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-3">
        <CardTitle as="h3" className="text-sm font-medium">Two-factor authentication</CardTitle>
        <p className="mt-1 text-xs text-muted-foreground">
          Require a 6-digit authenticator code (Google Authenticator, Microsoft Authenticator,
          Authy…) in addition to your password at sign-in.
        </p>
      </CardHeader>
      <CardContent className="space-y-4">
        {statusQ.isLoading ? (
          <Skeleton className="h-10 w-full" />
        ) : statusQ.isError ? (
          <InlineErrorMessage
            message={statusQ.error instanceof ApiClientError ? statusQ.error.message : "Could not load two-factor status."}
            error={statusQ.error} onRetry={() => void statusQ.refetch()}
          />
        ) : (
          <>
            <div className="flex flex-wrap items-center gap-3">
              <StatusBadge value={enabled ? "ENABLED" : pending ? "PENDING" : "OFF"} />
              {enabled && (
                <span className="flex items-center gap-1.5 text-xs text-muted-foreground">
                  <ShieldCheck className="h-3.5 w-3.5 text-success" aria-hidden="true" />
                  A code from your authenticator is required at every sign-in.
                </span>
              )}
              {!enabled && !pending && (
                <span className="flex items-center gap-1.5 text-xs text-muted-foreground">
                  <ShieldOff className="h-3.5 w-3.5" aria-hidden="true" />
                  Sign-in uses only your password.
                </span>
              )}
              {pending && !enabled && (
                <span className="text-xs text-muted-foreground">
                  Setup started — confirm below to finish enabling.
                </span>
              )}
            </div>

            {setup && (
              <div className="space-y-3 rounded-lg border bg-muted/30 p-3">
                <div className="space-y-1">
                  <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
                    1 · Add this secret to your authenticator app
                  </p>
                  <div className="flex items-center justify-between gap-2 rounded-md border bg-background px-2.5 py-1.5">
                    <p className="break-all font-mono text-sm">{setup.secret}</p>
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      className="h-7 shrink-0 px-2 text-xs"
                      aria-label={copiedSecret ? "Secret copied" : "Copy authenticator secret"}
                      onClick={() => {
                        void navigator.clipboard?.writeText(setup.secret);
                        setCopiedSecret(true);
                        toast.success("Secret copied to clipboard");
                        setTimeout(() => setCopiedSecret(false), 2000);
                      }}
                    >
                      {copiedSecret ? (
                        <Check className="h-3.5 w-3.5 text-success" aria-hidden="true" />
                      ) : (
                        <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                      )}
                      <span className="ml-1">{copiedSecret ? "Copied" : "Copy"}</span>
                    </Button>
                  </div>
                  {setup.otpauthUri && (
                    <p className="break-all font-mono text-2xs text-muted-foreground">
                      {setup.otpauthUri}
                    </p>
                  )}
                  <p className="text-xs text-muted-foreground">
                    Shown only once — save it now (or re-run setup while disabled to mint a new one).
                  </p>
                </div>
                {/* A real form so Enter in the code field submits, not just Tab+click. */}
                <form
                  onSubmit={(event) => {
                    event.preventDefault();
                    if (code.trim().length === 6 && !confirmMutation.isPending) confirmMutation.mutate();
                  }}
                  className="flex flex-wrap items-end gap-2"
                >
                  <div className="space-y-1.5">
                    <Label htmlFor="mfa-code" className="text-xs text-muted-foreground">
                      2 · Enter the 6-digit code
                    </Label>
                    <Input
                      id="mfa-code"
                      ref={codeInputRef}
                      inputMode="numeric"
                      autoComplete="one-time-code"
                      maxLength={6}
                      value={code}
                      onChange={(e) => setCode(e.target.value.replace(/\D/g, ""))}
                      placeholder="123456"
                      className="w-36 font-mono tracking-[0.2em] tabular-nums"
                    />
                  </div>
                  <Button
                    type="submit"
                    size="sm"
                    disabled={code.trim().length !== 6 || confirmMutation.isPending}
                  >
                    {confirmMutation.isPending ? "Confirming…" : "Confirm & enable"}
                  </Button>
                </form>
              </div>
            )}

            <div className="flex flex-wrap items-end gap-2 border-t pt-3">
              {!enabled && (
                <>
                  <div className="space-y-1.5">
                    <Label htmlFor="mfa-setup-password" className="text-xs text-muted-foreground">
                      Confirm your password to set up
                    </Label>
                    <Input
                      id="mfa-setup-password"
                      type="password"
                      autoComplete="current-password"
                      placeholder="Enter your current password"
                      value={setupPassword}
                      onChange={(e) => setSetupPassword(e.target.value)}
                      className="w-56"
                    />
                  </div>
                  <Button
                    variant={pending ? "outline" : "default"}
                    disabled={!setupPassword.trim() || setupMutation.isPending}
                    onClick={() => setupMutation.mutate()}
                  >
                    {setupMutation.isPending
                      ? "Starting setup…"
                      : pending
                        ? "Restart setup (new secret)"
                        : "Set up authenticator app"}
                  </Button>
                </>
              )}
              {enabled && (
                <>
                  <div className="space-y-1.5">
                    <Label htmlFor="mfa-disable-password" className="text-xs text-muted-foreground">
                      Password to disable
                    </Label>
                    <Input
                      id="mfa-disable-password"
                      type="password"
                      autoComplete="current-password"
                      placeholder="Enter your password"
                      value={password}
                      onChange={(e) => setPassword(e.target.value)}
                      className="w-56"
                    />
                  </div>
                  <Button
                    variant="destructive"
                    disabled={!password || disableMutation.isPending}
                    onClick={() => disableMutation.mutate()}
                  >
                    {disableMutation.isPending ? "Disabling…" : "Disable two-factor"}
                  </Button>
                </>
              )}
            </div>
          </>
        )}
      </CardContent>
    </Card>
  );
}
