"use client";

// Tenant operator dialogs — profile patch, custom domain + DNS verify, and
// one-time admin password reset. Every call mirrors PlatformTenantController
// (PATCH /tenants/{id}, POST /verify-domain, POST /reset-admin) and only
// renders for OPERATIONS+; OWNER resets additionally require SUPER_ADMIN.
import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { Check, Copy } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { TenantDTO, TenantUserDTO } from "@/modules/platform-admin/types";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";

// ---------- Edit profile ----------

export function TenantProfileDialog({
  open,
  onOpenChange,
  tenant,
  onSaved,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  tenant: TenantDTO | null;
  onSaved: () => void;
}) {
  if (!open || !tenant) return null;
  return (
    <TenantProfileDialogBody
      key={tenant.id}
      open={open}
      onOpenChange={onOpenChange}
      tenant={tenant}
      onSaved={onSaved}
    />
  );
}

function TenantProfileDialogBody({
  open,
  onOpenChange,
  tenant,
  onSaved,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  tenant: TenantDTO;
  onSaved: () => void;
}) {
  const [name, setName] = useState(tenant.name ?? "");
  const [ownerName, setOwnerName] = useState(tenant.ownerName ?? "");
  const [ownerEmail, setOwnerEmail] = useState(tenant.ownerEmail ?? "");
  const [industry, setIndustry] = useState(tenant.industry ?? "");
  const [companySize, setCompanySize] = useState(tenant.companySize ?? "");
  const [about, setAbout] = useState(tenant.about ?? "");

  const saveMutation = useMutation({
    mutationFn: () =>
      api.patch<{ tenant: TenantDTO }>(`/api/v1/platform/tenants/${tenant.id}`, {
        name: name.trim(),
        ownerName: ownerName.trim(),
        ownerEmail: ownerEmail.trim(),
        // Blank strings clear nullable fields server-side (TenantUpdateSupport);
        // explicit null would mean "leave unchanged".
        industry: industry.trim(),
        companySize: companySize.trim(),
        about: about.trim(),
      }),
    onSuccess: () => {
      toast.success("Workspace profile updated.");
      onSaved();
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid =
    name.trim().length >= 2 &&
    ownerName.trim().length >= 2 &&
    /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(ownerEmail.trim());

  return (
    <Dialog open={open} onOpenChange={(o) => !saveMutation.isPending && onOpenChange(o)}>
      <DialogContent className="max-w-lg rounded-lg">
        <DialogHeader>
          <DialogTitle>Edit workspace profile</DialogTitle>
          <DialogDescription>
            Updates the organization&apos;s display and billing-contact details. Custom domain is managed separately.
          </DialogDescription>
        </DialogHeader>
        <div className="grid gap-4">
          <div className="grid gap-1.5">
            <Label htmlFor="tp-name">Organization name</Label>
            <Input id="tp-name" value={name} onChange={(e) => setName(e.target.value)} />
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="grid gap-1.5">
              <Label htmlFor="tp-owner-name">Owner name</Label>
              <Input id="tp-owner-name" value={ownerName} onChange={(e) => setOwnerName(e.target.value)} />
            </div>
            <div className="grid gap-1.5">
              <Label htmlFor="tp-owner-email">Owner email</Label>
              <Input id="tp-owner-email" type="email" value={ownerEmail} onChange={(e) => setOwnerEmail(e.target.value)} />
            </div>
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="grid gap-1.5">
              <Label htmlFor="tp-industry">Industry</Label>
              <Input
                id="tp-industry"
                value={industry}
                onChange={(e) => setIndustry(e.target.value)}
                placeholder="Software"
                maxLength={60}
              />
            </div>
            <div className="grid gap-1.5">
              <Label htmlFor="tp-size">Company size</Label>
              <Input
                id="tp-size"
                value={companySize}
                onChange={(e) => setCompanySize(e.target.value)}
                placeholder="51-200"
                maxLength={30}
              />
            </div>
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="tp-about">About</Label>
            <Textarea
              id="tp-about"
              value={about}
              onChange={(e) => setAbout(e.target.value)}
              placeholder="What the organization does (shown in workspace onboarding/letters)."
              maxLength={600}
              rows={3}
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={saveMutation.isPending}>
            Cancel
          </Button>
          <MutButton loading={saveMutation.isPending} disabled={!valid} onClick={() => saveMutation.mutate()}>
            Save changes
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

// ---------- Custom domain + DNS verification ----------

export function TenantDomainDialog({
  open,
  onOpenChange,
  tenant,
  onSaved,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  tenant: TenantDTO | null;
  onSaved: () => void;
}) {
  if (!open || !tenant) return null;
  return (
    <TenantDomainDialogBody
      key={tenant.id}
      open={open}
      onOpenChange={onOpenChange}
      tenant={tenant}
      onSaved={onSaved}
    />
  );
}

function TenantDomainDialogBody({
  open,
  onOpenChange,
  tenant,
  onSaved,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  tenant: TenantDTO;
  onSaved: () => void;
}) {
  const [domain, setDomain] = useState(tenant.customDomain ?? "");

  const saveMutation = useMutation({
    mutationFn: () =>
      api.patch<{ tenant: TenantDTO }>(`/api/v1/platform/tenants/${tenant.id}`, {
        customDomain: domain.trim(),
      }),
    onSuccess: () => {
      toast.success("Custom domain updated. Verify the DNS TXT record before it is served.");
      onSaved();
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const verifyMutation = useMutation({
    mutationFn: () => api.post<{ tenant: TenantDTO }>(`/api/v1/platform/tenants/${tenant.id}/verify-domain`),
    onSuccess: (res) => {
      if (res.tenant.domainVerified) {
        toast.success("Domain verified.");
      } else {
        toast.error("DNS TXT record not found yet. Add the record and try again.");
      }
      onSaved();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const savedDomain = tenant.customDomain ?? null;
  const verified = tenant.domainVerified === true;
  const pending = saveMutation.isPending || verifyMutation.isPending;

  return (
    <Dialog open={open} onOpenChange={(o) => !pending && onOpenChange(o)}>
      <DialogContent className="max-w-lg rounded-lg">
        <DialogHeader>
          <DialogTitle>Custom domain</DialogTitle>
          <DialogDescription>
            Point the tenant workspace at a hostname you control. Verification checks that a DNS TXT record on the
            domain contains the tenant id <span className="font-mono">{tenant.id}</span>.
          </DialogDescription>
        </DialogHeader>
        <div className="grid gap-4">
          <div className="flex items-center justify-between rounded-lg border bg-muted/40 px-3 py-2 text-sm">
            <span className="text-muted-foreground">Current status</span>
            {savedDomain ? (
              <span className="flex items-center gap-2">
                <span className="font-mono text-xs">{savedDomain}</span>
                <StatusBadge value={verified ? "VERIFIED" : "PENDING"} />
              </span>
            ) : (
              <span className="text-muted-foreground">No custom domain</span>
            )}
          </div>
          <div className="grid gap-1.5">
            <Label htmlFor="td-domain">Custom domain</Label>
            <Input
              id="td-domain"
              value={domain}
              onChange={(e) => setDomain(e.target.value)}
              placeholder="hr.acme.com"
              className="font-mono"
              autoComplete="off"
            />
            <p className="text-xs text-muted-foreground">
              Enter a bare hostname (no protocol or path). Saving a new domain clears any previous verification. Leave
              blank and save to remove the custom domain.
            </p>
          </div>
          <div className="flex justify-end border-t pt-3">
            <MutButton
              variant="outline"
              loading={verifyMutation.isPending}
              disabled={!savedDomain || verified || saveMutation.isPending}
              onClick={() => verifyMutation.mutate()}
            >
              Verify domain
            </MutButton>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={pending}>
            Cancel
          </Button>
          <MutButton loading={saveMutation.isPending} disabled={pending} onClick={() => saveMutation.mutate()}>
            Save domain
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

// ---------- Reset tenant admin password ----------

export function TenantResetAdminDialog({
  open,
  onOpenChange,
  tenant,
  users,
  canSuperAdmin,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  tenant: TenantDTO | null;
  users: TenantUserDTO[];
  canSuperAdmin: boolean;
}) {
  if (!open || !tenant) return null;
  return (
    <TenantResetAdminDialogBody
      key={tenant.id}
      open={open}
      onOpenChange={onOpenChange}
      tenant={tenant}
      users={users}
      canSuperAdmin={canSuperAdmin}
    />
  );
}

function TenantResetAdminDialogBody({
  open,
  onOpenChange,
  tenant,
  users,
  canSuperAdmin,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  tenant: TenantDTO;
  users: TenantUserDTO[];
  canSuperAdmin: boolean;
}) {
  const [userId, setUserId] = useState("");
  const [tempPassword, setTempPassword] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const selectedUser = users.find((u) => u.id === userId) ?? null;
  const ownerBlocked = selectedUser?.role === "OWNER" && !canSuperAdmin;

  const resetMutation = useMutation({
    mutationFn: () =>
      api.post<{ tempPassword: string }>(`/api/v1/platform/tenants/${tenant.id}/reset-admin`, { userId }),
    onSuccess: (res) => {
      setTempPassword(res.tempPassword);
      setCopied(false);
      toast.success("Admin password reset. Share the temporary password securely.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const copyPassword = async () => {
    if (!tempPassword) return;
    try {
      await navigator.clipboard.writeText(tempPassword);
      setCopied(true);
      toast.success("Password copied to clipboard.");
      setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error("Could not copy — select the password and copy manually.");
    }
  };

  const handleOpenChange = (next: boolean) => {
    if (resetMutation.isPending) return;
    onOpenChange(next);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-w-lg rounded-lg">
        {tempPassword ? (
          <>
            <DialogHeader>
              <DialogTitle>Temporary password ready</DialogTitle>
              <DialogDescription>
                Share this one-time password with the selected user for {tenant.name}. It will not
                be shown again; the user is prompted to change it at next sign-in.
              </DialogDescription>
            </DialogHeader>
            <div className="rounded-lg border bg-muted/40 p-4">
              <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Temporary password</p>
              <div className="mt-2 flex items-center gap-2">
                <code className="flex-1 truncate rounded-md border bg-card px-3 py-2 font-mono text-sm">{tempPassword}</code>
                <Button variant="outline" size="icon" onClick={copyPassword} aria-label="Copy password">
                  {copied ? <Check className="h-4 w-4 text-primary-strong" /> : <Copy className="h-4 w-4" />}
                </Button>
              </div>
            </div>
            <DialogFooter>
              <Button onClick={() => handleOpenChange(false)}>Done</Button>
            </DialogFooter>
          </>
        ) : (
          <>
            <DialogHeader>
              <DialogTitle>Reset workspace admin password</DialogTitle>
              <DialogDescription>
                Issues a new temporary password for one user of {tenant.name}. Existing sessions
                for that user are revoked.
              </DialogDescription>
            </DialogHeader>
            <div className="grid gap-3">
              <div className="grid gap-1.5">
                <Label id="tra-user-label">Workspace user</Label>
                <Select value={userId} onValueChange={setUserId}>
                  <SelectTrigger id="tra-user" aria-labelledby="tra-user-label" className="w-full">
                    <SelectValue placeholder={users.length === 0 ? "No workspace users" : "Select a user"} />
                  </SelectTrigger>
                  <SelectContent>
                    {users.map((u) => {
                      const disableOwner = u.role === "OWNER" && !canSuperAdmin;
                      return (
                        <SelectItem key={u.id} value={u.id} disabled={disableOwner}>
                          {u.employeeName ? `${u.employeeName} — ` : ""}{u.email} — {u.role}
                          {disableOwner ? " (Super Admin only)" : ""}
                        </SelectItem>
                      );
                    })}
                  </SelectContent>
                </Select>
                <p className="text-xs text-muted-foreground">
                  Owner reset requires Super Admin; all other workspace user resets are available to Operations. Every
                  reset is audited and revokes existing sessions for that user.
                </p>
              </div>
              {ownerBlocked && (
                <p className="text-xs text-danger">Owner reset requires Super Admin.</p>
              )}
            </div>
            <DialogFooter>
              <Button variant="outline" onClick={() => handleOpenChange(false)} disabled={resetMutation.isPending}>
                Cancel
              </Button>
              <MutButton
                loading={resetMutation.isPending}
                disabled={!userId || ownerBlocked}
                onClick={() => resetMutation.mutate()}
              >
                Reset password
              </MutButton>
            </DialogFooter>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}
