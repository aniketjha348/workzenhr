"use client";

// Sign-in entry for the marketing site. There is deliberately no generic
// /login on the apex host (AppRoot sends it home; tenants sign in from their
// workspace subdomain), so a returning customer needs a way to reach their
// workspace without remembering the exact subdomain.
import { useState } from "react";
import { ArrowRight } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { SLUG_REGEX } from "@/shared/constants/app-constants";
import { parseHostTopology } from "@/shared/tenant/host-topology";

const CONFIGURED_BASE = process.env.NEXT_PUBLIC_BASE_DOMAIN ?? "";

/** Builds `<slug>.<base>/login` from the current host (keeps port in dev). */
function workspaceLoginUrl(slug: string): string {
  const { hostname, port, protocol } = window.location;
  const topology = parseHostTopology(hostname, process.env.NEXT_PUBLIC_BASE_DOMAIN);
  const base = topology.base || hostname;
  return `${protocol}//${slug}.${base}${port ? `:${port}` : ""}/login`;
}

export function SignInMenu({
  variant = "ghost",
  size = "sm",
  className,
}: {
  variant?: "ghost" | "outline";
  size?: "sm" | "default";
  className?: string;
}) {
  const [open, setOpen] = useState(false);
  const [slug, setSlug] = useState("");
  const [error, setError] = useState<string | null>(null);
  // Build-time domain for the suffix hint; the real navigation URL is derived
  // from window.location inside the submit handler (keeps dev ports working).
  const base = CONFIGURED_BASE;

  const submit = () => {
    const value = slug.trim().toLowerCase();
    if (!SLUG_REGEX.test(value)) {
      setError("Enter your workspace address (lowercase letters, numbers or hyphens).");
      return;
    }
    // Full navigation: the tenant login lives on another origin.
    window.location.assign(workspaceLoginUrl(value));
  };

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button variant={variant} size={size} className={className}>
          Sign in
        </Button>
      </DialogTrigger>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Sign in to your workspace</DialogTitle>
          <DialogDescription>
            Your workspace is part of your sign-in address. Enter it to continue to your
            team&apos;s login page.
          </DialogDescription>
        </DialogHeader>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
          className="space-y-4"
        >
          <div className="space-y-2">
            <Label htmlFor="workspace-slug">Workspace address</Label>
            <div className="flex items-center gap-1.5">
              <Input
                id="workspace-slug"
                value={slug}
                onChange={(e) => {
                  setSlug(e.target.value.toLowerCase());
                  setError(null);
                }}
                placeholder="acme"
                autoComplete="off"
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
                aria-invalid={Boolean(error)}
                aria-describedby={error ? "workspace-slug-error" : undefined}
              />
              {base && <span className="shrink-0 text-sm text-muted-foreground">.{base}</span>}
            </div>
            {error && (
              <p id="workspace-slug-error" role="alert" className="text-xs text-destructive">
                {error}
              </p>
            )}
          </div>
          <Button type="submit" className="w-full">
            Continue <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </Button>
          <p className="text-xs text-muted-foreground">
            Don&apos;t know your workspace address? Email{" "}
            <a href="mailto:support@workzenhr.in" className="underline underline-offset-2">
              support@workzenhr.in
            </a>
            .
          </p>
        </form>
      </DialogContent>
    </Dialog>
  );
}
