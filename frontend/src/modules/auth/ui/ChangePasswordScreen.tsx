"use client";

// WorkZen HR — blocking password-change screen shown when an admin-set
// temporary password is still in use (`mustChangePassword`). The API rejects
// every other request until the password is changed, so this replaces the
// whole workspace shell for that user.
import { useState } from "react";
import { Eye, EyeOff, KeyRound, Loader2, LogOut } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

export function ChangePasswordScreen({ userType, email }: { userType: "tenant" | "platform"; email: string }) {
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [showPasswords, setShowPasswords] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const logout = useSessionStore((s) => s.logout);
  const refresh = useSessionStore((s) => s.refresh);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    if (newPassword !== confirmPassword) {
      setError("The new password and confirmation do not match.");
      return;
    }
    if (newPassword.length < 8) {
      setError("Use at least 8 characters.");
      return;
    }
    setBusy(true);
    try {
      await api.post("/api/v1/auth/change-password", { currentPassword, newPassword });
      await refresh(); // clears mustChangePassword in the session payload
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not change the password.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-muted/30 p-4">
      <div className="w-full max-w-md rounded-lg border bg-card p-6 shadow-xs">
        <div className="mb-5 flex items-start gap-3">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary-strong">
            <KeyRound className="h-5 w-5" aria-hidden="true" />
          </div>
          <div>
            <h1 className="text-lg font-semibold">Set a new password</h1>
            <p className="mt-1 text-sm text-muted-foreground">
              Your temporary password for <span className="font-medium text-foreground">{email}</span> must be
              changed before you can continue.
            </p>
          </div>
        </div>

        <form onSubmit={submit} className="space-y-4">
          <div className="space-y-1.5">
            <div className="flex items-center justify-between gap-2">
              <Label htmlFor="cp-current">Temporary password</Label>
              <button
                type="button"
                data-compact=""
                onClick={() => setShowPasswords((v) => !v)}
                className="inline-flex items-center gap-1 rounded-sm text-xs text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              >
                {showPasswords ? (
                  <>
                    <EyeOff className="h-3.5 w-3.5" aria-hidden="true" /> Hide passwords
                  </>
                ) : (
                  <>
                    <Eye className="h-3.5 w-3.5" aria-hidden="true" /> Show passwords
                  </>
                )}
              </button>
            </div>
            <Input
              id="cp-current"
              type={showPasswords ? "text" : "password"}
              value={currentPassword}
              autoComplete="current-password"
              onChange={(e) => setCurrentPassword(e.target.value)}
              required
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="cp-new">New password</Label>
            <Input
              id="cp-new"
              type={showPasswords ? "text" : "password"}
              value={newPassword}
              autoComplete="new-password"
              onChange={(e) => setNewPassword(e.target.value)}
              required
              aria-invalid={error ? true : undefined}
              aria-describedby={error ? "cp-new-help cp-error" : "cp-new-help"}
            />
            <p id="cp-new-help" className="text-xs text-muted-foreground">
              At least 8 characters, with letters and numbers.
            </p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="cp-confirm">Confirm new password</Label>
            <Input
              id="cp-confirm"
              type={showPasswords ? "text" : "password"}
              value={confirmPassword}
              autoComplete="new-password"
              onChange={(e) => setConfirmPassword(e.target.value)}
              required
              aria-invalid={error ? true : undefined}
              aria-describedby={error ? "cp-error" : undefined}
            />
          </div>
          {error && <p id="cp-error" role="alert" className="text-sm text-destructive">{error}</p>}
          <div className="flex items-center justify-between gap-2 pt-1">
            <Button type="button" variant="ghost" onClick={() => logout(userType)}>
              <LogOut className="mr-1.5 h-4 w-4" aria-hidden="true" /> Sign out
            </Button>
            <Button type="submit" disabled={busy}>
              {busy && <Loader2 className="mr-1.5 h-4 w-4 animate-spin" aria-hidden="true" />}
              {busy ? "Updating password…" : "Update password"}
            </Button>
          </div>
        </form>
      </div>
    </div>
  );
}
