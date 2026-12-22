"use client";

// My account > Sign-in & security (issue #49): reuses the real MFA card and
// the real change-password API - no placeholder controls. Device/session
// management is not supported by the backend yet, and the copy says so
// instead of pretending.

import { useState } from "react";
import { Eye, EyeOff, KeyRound, Loader2, MonitorSmartphone } from "lucide-react";
import { toast } from "sonner";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { api } from "@/shared/middleware/client-api.client";
import { MfaCard } from "@/modules/auth/ui/MfaCard";

function ChangePasswordCard() {
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [show, setShow] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setError(null);
    if (newPassword !== confirmPassword) {
      setError("The new password and confirmation do not match.");
      return;
    }
    if (newPassword.length < 8) {
      setError("Use at least 8 characters, with letters and numbers.");
      return;
    }
    setBusy(true);
    try {
      await api.post("/api/v1/auth/change-password", { currentPassword, newPassword });
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
      toast.success("Password changed. You were signed out on your other devices.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not change the password.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle as="h3" className="flex items-center gap-2 text-sm">
          <KeyRound className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
          Change password
        </CardTitle>
      </CardHeader>
      <CardContent>
        <form onSubmit={submit} className="max-w-md space-y-4">
          <div className="space-y-1.5">
            <div className="flex items-center justify-between gap-2">
              <Label htmlFor="acct-current">Current password</Label>
              <button
                type="button"
                data-compact=""
                onClick={() => setShow((value) => !value)}
                aria-pressed={show}
                className="inline-flex items-center gap-1 rounded-sm text-xs text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              >
                {show ? (
                  <>
                    <EyeOff className="h-3.5 w-3.5" aria-hidden="true" /> Hide
                  </>
                ) : (
                  <>
                    <Eye className="h-3.5 w-3.5" aria-hidden="true" /> Show
                  </>
                )}
              </button>
            </div>
            <Input
              id="acct-current"
              type={show ? "text" : "password"}
              autoComplete="current-password"
              value={currentPassword}
              onChange={(event) => setCurrentPassword(event.target.value)}
              required
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="acct-new">New password</Label>
            <Input
              id="acct-new"
              type={show ? "text" : "password"}
              autoComplete="new-password"
              value={newPassword}
              onChange={(event) => setNewPassword(event.target.value)}
              aria-describedby="acct-new-help"
              required
            />
            <p id="acct-new-help" className="text-xs text-muted-foreground">
              At least 8 characters, with letters and numbers.
            </p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="acct-confirm">Confirm new password</Label>
            <Input
              id="acct-confirm"
              type={show ? "text" : "password"}
              autoComplete="new-password"
              value={confirmPassword}
              onChange={(event) => setConfirmPassword(event.target.value)}
              required
            />
          </div>
          {error && (
            <p role="alert" className="text-sm text-destructive">
              {error}
            </p>
          )}
          <button
            type="submit"
            disabled={busy}
            className="inline-flex h-9 items-center justify-center gap-1.5 rounded-md bg-primary px-4 text-sm font-medium text-primary-foreground transition-colors hover:bg-primary/90 focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-50"
          >
            {busy ? (
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            ) : (
              <KeyRound className="h-4 w-4" aria-hidden="true" />
            )}
            {busy ? "Updating…" : "Update password"}
          </button>
        </form>
      </CardContent>
    </Card>
  );
}

export function AccountSecuritySection() {
  return (
    <div className="grid gap-4 lg:max-w-4xl">
      <MfaCard />
      <ChangePasswordCard />
      <Card>
        <CardHeader>
          <CardTitle as="h3" className="flex items-center gap-2 text-sm">
            <MonitorSmartphone className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            Sessions & devices
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-2 text-sm text-muted-foreground">
          <p>You are signed in on this device.</p>
          <p>
            Managing other devices is not available yet. Changing your password signs you out on
            every other device.
          </p>
        </CardContent>
      </Card>
    </div>
  );
}
