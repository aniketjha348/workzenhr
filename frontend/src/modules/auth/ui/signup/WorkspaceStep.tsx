"use client";

// Signup step 1 — Workspace: extracted verbatim from `SignupPage.tsx`.
import { normalizeBaseDomain } from "@/config/base-domain";
import type { UseFormReturn } from "react-hook-form";
import { ArrowRight, CircleAlert, CircleCheck, Loader2 } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { FormControl, FormField, FormItem, FormLabel, FormMessage } from "@/components/ui/form";
import { Input } from "@/components/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { COMPANY_SIZES, INDUSTRIES, type SignupValues, type SlugCheck } from "./signup-schema";

// Same inlined deployment domain the router uses; the example fallback only
// shows in dev when the variable is unset.
const BASE_DOMAIN = normalizeBaseDomain(process.env.NEXT_PUBLIC_BASE_DOMAIN);

export function WorkspaceStep({
  form,
  slug,
  slugCheck,
  stepError,
  submitting,
  onSlugEdited,
  onBack,
  onContinue,
}: {
  form: UseFormReturn<SignupValues>;
  slug: string;
  slugCheck: SlugCheck;
  stepError: string | null;
  submitting: boolean;
  onSlugEdited: () => void;
  onBack: () => void;
  onContinue: () => Promise<void>;
}) {
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        void onContinue();
      }}
      className="space-y-6"
      noValidate
    >
      <div className="space-y-1">
        <h2 className="text-lg font-semibold tracking-tight">Name your workspace</h2>
        <p className="text-sm text-muted-foreground">
          Your team will sign in at <span className="font-medium text-foreground">{slug || "your-workspace"}.{BASE_DOMAIN}</span>.
        </p>
      </div>

      {stepError && (
        <Alert variant="destructive" role="alert" aria-live="polite">
          <CircleAlert aria-hidden="true" />
          <AlertTitle>Workspace address unavailable</AlertTitle>
          <AlertDescription>{stepError}</AlertDescription>
        </Alert>
      )}

      <div className="space-y-5">
        <FormField
          control={form.control}
          name="orgName"
          render={({ field }) => (
            <FormItem>
              <FormLabel>Organization name</FormLabel>
              <FormControl>
                <Input placeholder="Acme Industries Pvt. Ltd." autoComplete="organization" className="h-10" {...field} />
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />

        <FormField
          control={form.control}
          name="slug"
          render={({ field }) => (
            <FormItem>
              <FormLabel>Workspace address</FormLabel>
              <FormControl>
                <Input
                  placeholder="acme-industries"
                  autoCapitalize="none"
                  autoCorrect="off"
                  spellCheck={false}
                  autoComplete="off"
                  aria-describedby="slug-availability-status"
                  className="h-10"
                  {...field}
                  onChange={(e) => {
                    onSlugEdited();
                    field.onChange(e.target.value.toLowerCase());
                  }}
                />
              </FormControl>
              <div id="slug-availability-status" aria-live="polite">
                {slugCheck.state === "checking" && (
                  <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
                    <Loader2 className="h-3 w-3 animate-spin" aria-hidden="true" /> Checking availability…
                  </p>
                )}
                {slugCheck.state === "available" && (
                  <p className="flex items-center gap-1.5 text-xs font-medium text-primary">
                    <CircleCheck className="h-3.5 w-3.5" aria-hidden="true" /> Available at {field.value}.{BASE_DOMAIN}
                  </p>
                )}
                {slugCheck.state === "unavailable" && (
                  <p className="flex items-center gap-1.5 text-xs font-medium text-destructive">
                    <CircleAlert className="h-3.5 w-3.5" aria-hidden="true" /> {slugCheck.message}
                  </p>
                )}
                {slugCheck.state === "failed" && (
                  <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
                    <CircleAlert className="h-3.5 w-3.5" aria-hidden="true" /> Couldn&apos;t check availability right now.
                    You can continue — we&apos;ll verify when you submit.
                  </p>
                )}
              </div>
              <FormMessage />
            </FormItem>
          )}
        />

        <div className="grid gap-5 sm:grid-cols-2">
          <FormField
            control={form.control}
            name="industry"
            render={({ field }) => (
              <FormItem>
                <FormLabel>
                  Industry <span className="font-normal text-muted-foreground">(Optional)</span>
                </FormLabel>
                <Select value={field.value} onValueChange={field.onChange}>
                  <FormControl>
                    <SelectTrigger className="h-10 w-full">
                      <SelectValue placeholder="Select industry" />
                    </SelectTrigger>
                  </FormControl>
                  <SelectContent>
                    {INDUSTRIES.map((industry) => (
                      <SelectItem key={industry} value={industry}>
                        {industry}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                <FormMessage />
              </FormItem>
            )}
          />
          <FormField
            control={form.control}
            name="companySize"
            render={({ field }) => (
              <FormItem>
                <FormLabel>
                  Company size <span className="font-normal text-muted-foreground">(Optional)</span>
                </FormLabel>
                <Select value={field.value} onValueChange={field.onChange}>
                  <FormControl>
                    <SelectTrigger className="h-10 w-full">
                      <SelectValue placeholder="Select headcount" />
                    </SelectTrigger>
                  </FormControl>
                  <SelectContent>
                    {COMPANY_SIZES.map((size) => (
                      <SelectItem key={size.value} value={size.value}>
                        {size.label}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                <FormMessage />
              </FormItem>
            )}
          />
        </div>
      </div>

      <div className="flex items-center justify-between gap-3 border-t pt-5">
        <Button type="button" variant="outline" onClick={onBack} disabled={submitting}>
          Back
        </Button>
        <Button type="submit" disabled={submitting}>
          Continue <ArrowRight className="h-4 w-4" aria-hidden="true" />
        </Button>
      </div>
    </form>
  );
}
