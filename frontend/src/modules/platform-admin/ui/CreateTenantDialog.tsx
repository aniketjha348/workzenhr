"use client";

// Create organization dialog — provisioning form with live slug availability
// check and temp-password handoff.
import { useDeferredValue, useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Check, Copy, X } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { TenantDTO } from "@/modules/platform-admin/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { FALLBACK_BASE_DOMAIN, tenantAddress, useTenantBaseDomain } from "./tenant-address";

function slugify(value: string): string {
  return value
    .toLowerCase()
    .trim()
    .replace(/[^a-z0-9\s-]/g, "")
    .replace(/[\s_]+/g, "-")
    .replace(/-+/g, "-")
    .replace(/^-|-$/g, "");
}

// ---------- Create organization dialog ----------

interface CreateResult {
  tenantName: string;
  ownerEmail: string;
  tempPassword: string;
}

export function CreateTenantDialog({
  open,
  onOpenChange,
  planOptions,
  defaultPlanKey,
  onCreated,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  planOptions: { value: string; label: string }[];
  defaultPlanKey?: string;
  onCreated: () => void;
}) {
  const [name, setName] = useState("");
  // null = auto-derive from the org name; a string once the slug is edited directly.
  const [slugOverride, setSlugOverride] = useState<string | null>(null);
  const [ownerName, setOwnerName] = useState("");
  const [ownerEmail, setOwnerEmail] = useState("");
  const [industry, setIndustry] = useState("");
  const [planKey, setPlanKey] = useState(defaultPlanKey ?? planOptions[0]?.value ?? "");
  const [result, setResult] = useState<CreateResult | null>(null);
  const [copied, setCopied] = useState(false);

  const slug = (slugOverride ?? slugify(name)).trim();
  const deferredSlug = useDeferredValue(slug);
  const baseDomain = useTenantBaseDomain();

  // Live slug availability check (deferred, cached per candidate).
  const slugCheck = useQuery({
    queryKey: ["slug-check", deferredSlug],
    queryFn: ({ signal }) => api.post<{ available: boolean; error?: string }>("/api/v1/auth/slug-check", { slug: deferredSlug }, signal),
    enabled: open && !result && deferredSlug.length >= 3,
    staleTime: 60_000,
    retry: false,
  });

  const slugAvailable = slugCheck.data?.available === true;
  const slugError = slugCheck.data && !slugCheck.data.available ? slugCheck.data.error ?? `"${deferredSlug}" is already in use.` : null;
  const checking = slug !== deferredSlug || slugCheck.fetchStatus === "fetching";

  const createMutation = useMutation({
    mutationFn: () =>
      api.post<{ tenant: TenantDTO; tempPassword: string }>("/api/v1/platform/tenants", {
        name: name.trim(),
        slug,
        ownerName: ownerName.trim(),
        ownerEmail: ownerEmail.trim(),
        planKey,
        industry: industry.trim() || undefined,
      }),
    onSuccess: (res) => {
      setResult({
        tenantName: res.tenant.name,
        ownerEmail: res.tenant.ownerEmail,
        tempPassword: res.tempPassword,
      });
      onCreated();
      toast.success(`Workspace "${res.tenant.name}" provisioned.`);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const canSubmit =
    name.trim().length >= 2 &&
    /^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$/.test(slug) &&
    slugAvailable &&
    ownerName.trim().length >= 2 &&
    /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(ownerEmail.trim()) &&
    !!planKey;

  const copyPassword = async () => {
    if (!result) return;
    try {
      await navigator.clipboard.writeText(result.tempPassword);
      setCopied(true);
      toast.success("Password copied to clipboard.");
      setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error("Could not copy — select the password and copy manually.");
    }
  };

  return (
    <Dialog open={open} onOpenChange={(o) => !createMutation.isPending && onOpenChange(o)}>
      <DialogContent className="max-w-lg rounded-lg">
        {result ? (
          <>
            <DialogHeader>
              <DialogTitle>Workspace ready</DialogTitle>
              <DialogDescription>
                {result.tenantName} is provisioned. Share this one-time password with {result.ownerEmail} — it will not be shown again.
              </DialogDescription>
            </DialogHeader>
            <div className="rounded-lg border bg-muted/40 p-4">
              <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Temporary password</p>
              <div className="mt-2 flex items-center gap-2">
                <code className="flex-1 truncate rounded-md border bg-card px-3 py-2 font-mono text-sm">{result.tempPassword}</code>
                <Button variant="outline" size="icon" onClick={copyPassword} aria-label="Copy password">
                  {copied ? <Check className="h-4 w-4 text-primary-strong" /> : <Copy className="h-4 w-4" />}
                </Button>
              </div>
            </div>
            <DialogFooter>
              <Button onClick={() => onOpenChange(false)}>Done</Button>
            </DialogFooter>
          </>
        ) : (
          <>
            <DialogHeader>
              <DialogTitle>New organization</DialogTitle>
              <DialogDescription>
                Provisions the workspace, owner login and a trial subscription. The owner signs in from{" "}
                <span className="font-medium">{tenantAddress(slug || "slug", baseDomain)}</span>.
              </DialogDescription>
            </DialogHeader>
            <div className="grid gap-4">
              <div className="grid gap-1.5">
                <Label htmlFor="org-name">Organization name</Label>
                <Input id="org-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="Acme Industries Pvt. Ltd." />
              </div>
              <div className="grid gap-1.5">
                <Label htmlFor="org-slug">Workspace slug</Label>
                <div className="flex items-center gap-2">
                  <Input
                    id="org-slug"
                    value={slug}
                    onChange={(e) => setSlugOverride(e.target.value.toLowerCase())}
                    placeholder="acme"
                    className="font-mono"
                  />
                  <span className="shrink-0 text-xs text-muted-foreground">.{baseDomain?.trim() || FALLBACK_BASE_DOMAIN}</span>
                </div>
                {slug.length >= 3 && (
                  <p className="flex items-center gap-1.5 text-xs">
                    {checking ? (
                      <span className="text-muted-foreground">Checking availability…</span>
                    ) : slugAvailable ? (
                      <span className="flex items-center gap-1 text-success dark:text-success">
                        <Check className="h-3.5 w-3.5" /> {tenantAddress(slug, baseDomain)} is available
                      </span>
                    ) : slugError ? (
                      <span className="flex items-center gap-1 text-danger dark:text-danger">
                        <X className="h-3.5 w-3.5" /> {slugError}
                      </span>
                    ) : (
                      <span className="text-muted-foreground">Lowercase letters, numbers and hyphens.</span>
                    )}
                  </p>
                )}
              </div>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="grid gap-1.5">
                  <Label htmlFor="owner-name">Owner name</Label>
                  <Input id="owner-name" value={ownerName} onChange={(e) => setOwnerName(e.target.value)} placeholder="Ananya Rao" />
                </div>
                <div className="grid gap-1.5">
                  <Label htmlFor="owner-email">Owner email</Label>
                  <Input id="owner-email" type="email" value={ownerEmail} onChange={(e) => setOwnerEmail(e.target.value)} placeholder="owner@acme.example" />
                </div>
              </div>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="grid gap-1.5">
                  <Label id="org-plan-label">Plan</Label>
                  <Select value={planKey} onValueChange={setPlanKey}>
                    <SelectTrigger id="org-plan" aria-labelledby="org-plan-label" className="w-full">
                      <SelectValue placeholder="Choose a plan" />
                    </SelectTrigger>
                    <SelectContent>
                      {planOptions.map((p) => (
                        <SelectItem key={p.value} value={p.value}>
                          {p.label}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
                <div className="grid gap-1.5">
                  <Label htmlFor="org-industry">Industry (optional)</Label>
                  <Input id="org-industry" value={industry} onChange={(e) => setIndustry(e.target.value)} placeholder="Manufacturing" />
                </div>
              </div>
            </div>
            <DialogFooter>
              <Button variant="outline" onClick={() => onOpenChange(false)} disabled={createMutation.isPending}>
                Cancel
              </Button>
              <MutButton loading={createMutation.isPending} disabled={!canSubmit} onClick={() => createMutation.mutate()}>
                Create workspace
              </MutButton>
            </DialogFooter>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}
