"use client";

// Platform console user dialogs — invite with temp-password handoff,
// per-user role change and the temporary-password reveal.
import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { Check, Copy } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { PlatformUserDTO } from "@/modules/platform-admin/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";

const ROLE_OPTIONS = [
  { value: "SUPPORT", label: "Support" },
  { value: "OPERATIONS", label: "Operations" },
  { value: "SUPER_ADMIN", label: "Super Admin" },
];

const CREATE_ROLES = ROLE_OPTIONS.filter((r) => r.value !== "SUPER_ADMIN");

/** SUPER_ADMIN is only offered when the actor themselves holds it (P3). */
export function roleOptionsForActor(actorRole?: string | null) {
  return actorRole === "SUPER_ADMIN" ? ROLE_OPTIONS : ROLE_OPTIONS.filter((r) => r.value !== "SUPER_ADMIN");
}

// ---------- Create platform user ----------

export function CreateUserDialog({
  open,
  onOpenChange,
  onCreated,
  onSaved,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onCreated: (name: string, tempPassword: string) => void;
  onSaved: () => void;
}) {
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [role, setRole] = useState("SUPPORT");

  const createMutation = useMutation({
    mutationFn: () =>
      api.post<{ user: PlatformUserDTO; tempPassword: string }>("/api/v1/platform/users", {
        name: name.trim(),
        email: email.trim().toLowerCase(),
        role,
      }),
    onSuccess: (res) => {
      toast.success(`${res.user.name} invited to the console.`);
      onCreated(res.user.name, res.tempPassword);
      onSaved();
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid = name.trim().length >= 2 && /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email.trim()) && CREATE_ROLES.some((r) => r.value === role);

  return (
    <Dialog open={open} onOpenChange={(o) => !createMutation.isPending && onOpenChange(o)}>
      <DialogContent className="max-w-lg rounded-lg">
        <DialogHeader>
          <DialogTitle>New platform user</DialogTitle>
          <DialogDescription>Creates a console login and a one-time password to share securely.</DialogDescription>
        </DialogHeader>
        <div className="grid gap-4">
          <div className="grid gap-1.5">
            <Label htmlFor="pu-name">Full name</Label>
            <Input id="pu-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="Diya Sharma" />
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="pu-email">Email</Label>
            <Input id="pu-email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="ops@workzenhr.in" />
          </div>
          <div className="grid gap-1.5">
            <Label id="pu-role-label">Role</Label>
            <Select value={role} onValueChange={setRole}>
              <SelectTrigger id="pu-role" aria-labelledby="pu-role-label" className="w-full">
                <SelectValue placeholder="Choose a role" />
              </SelectTrigger>
              <SelectContent>
                {CREATE_ROLES.map((r) => (
                  <SelectItem key={r.value} value={r.value}>
                    {r.label}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            <p className="text-xs text-muted-foreground">Support can view; Operations can also provision and bill. Super Admin is assigned separately.</p>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={createMutation.isPending}>
            Cancel
          </Button>
          <MutButton loading={createMutation.isPending} disabled={!valid} onClick={() => createMutation.mutate()}>
            Create user
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

// ---------- Change role ----------

export function ChangeRoleDialog({ user, actorRole, onClose, onSaved }: { user: PlatformUserDTO | null; actorRole?: string | null; onClose: () => void; onSaved: () => void }) {
  const [role, setRole] = useState(user?.role ?? "SUPPORT");
  const [confirmOpen, setConfirmOpen] = useState(false);
  const roleOptions = roleOptionsForActor(actorRole);
  const targetLabel = roleOptions.find((r) => r.value === role)?.label ?? role.replace("_", " ");

  const saveMutation = useMutation({
    mutationFn: () => api.patch<{ user: PlatformUserDTO }>(`/api/v1/platform/users/${user!.id}`, { role }),
    onSuccess: (res) => {
      toast.success(`${res.user.name} is now ${res.user.role.replace("_", " ").toLowerCase()}.`);
      onSaved();
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <>
    <Dialog open={!!user} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-w-md rounded-lg">
        <DialogHeader>
          <DialogTitle>Change role</DialogTitle>
          <DialogDescription>{user ? `${user.name} · ${user.email}` : ""}</DialogDescription>
        </DialogHeader>
        <div className="grid gap-1.5">
          <Label id="pu-edit-role-label">Role</Label>
          <Select value={role} onValueChange={setRole}>
            <SelectTrigger id="pu-edit-role" aria-labelledby="pu-edit-role-label" className="w-full">
              <SelectValue placeholder="Choose a role" />
            </SelectTrigger>
            <SelectContent>
              {roleOptions.map((r) => (
                <SelectItem key={r.value} value={r.value}>
                  {r.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose} disabled={saveMutation.isPending}>
            Cancel
          </Button>
          <MutButton loading={saveMutation.isPending} disabled={!user || role === user.role} onClick={() => setConfirmOpen(true)}>
            Save role
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
    <ConfirmDialog
      open={confirmOpen && !!user}
      onOpenChange={(o) => !o && setConfirmOpen(false)}
      title="Change role?"
      description={`${user?.name ?? ""} will become ${targetLabel} (${role}). Their console access changes immediately.`}
      confirmLabel="Change role"
      onConfirm={async () => {
        await saveMutation.mutateAsync();
      }}
    />
    </>
  );
}

// ---------- Temp password reveal ----------

export function TempPasswordDialog({ info, onClose }: { info: { name: string; tempPassword: string } | null; onClose: () => void }) {
  const [copied, setCopied] = useState(false);

  const copy = async () => {
    if (!info) return;
    try {
      await navigator.clipboard.writeText(info.tempPassword);
      setCopied(true);
      toast.success("Password copied to clipboard.");
      setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error("Could not copy — select the password and copy manually.");
    }
  };

  return (
    <Dialog open={!!info} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-w-md rounded-lg">
        <DialogHeader>
          <DialogTitle>Temporary password</DialogTitle>
          <DialogDescription>
            {info ? `Share this one-time password with ${info.name} — it will not be shown again.` : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="rounded-lg border bg-muted/40 p-4">
          <div className="flex items-center gap-2">
            <code className="flex-1 truncate rounded-md border bg-card px-3 py-2 font-mono text-sm">{info?.tempPassword}</code>
            <Button variant="outline" size="icon" onClick={copy} aria-label="Copy password">
              {copied ? <Check className="h-4 w-4 text-primary-strong" /> : <Copy className="h-4 w-4" />}
            </Button>
          </div>
        </div>
        <DialogFooter>
          <Button onClick={onClose}>Done</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
