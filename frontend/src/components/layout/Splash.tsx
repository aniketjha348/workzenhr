// Branded full-page loading state aligned to the ERP PageLoader pattern.
// Shared by the router (AppRoot), redirects and App Router loading.tsx.
import { LogoMark } from "@/components/shared/Logo";
import { APP_NAME } from "@/config/app";

export function Splash() {
  return (
    <div role="status" aria-label="Loading" aria-busy="true" className="flex min-h-screen items-center justify-center bg-background px-6">
      <div className="flex flex-col items-center gap-4">
        <div className="relative flex h-16 w-16 items-center justify-center rounded-lg border border-border/60 bg-card shadow-xs">
          <LogoMark className="h-9 w-9" />
          <svg
            className="absolute -inset-1.5 h-[76px] w-[76px] animate-spin text-primary/35 motion-reduce:animate-none"
            xmlns="http://www.w3.org/2000/svg"
            fill="none"
            viewBox="0 0 24 24"
            aria-hidden="true"
          >
            <circle className="opacity-20" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="1.5" />
            <path className="opacity-80" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z" />
          </svg>
        </div>
        <div className="text-center">
          <p className="text-sm font-semibold tracking-tight text-foreground">{APP_NAME}</p>
          <p className="mt-0.5 text-xs text-muted-foreground">Loading workspace…</p>
        </div>
      </div>
    </div>
  );
}
