// Branded full-page loading state, shared by the router (AppRoot), redirects
// and the App Router loading.tsx fallback. No client-only APIs, so it renders
// in both the client and server graphs.
import { LogoMark } from "@/components/shared/Logo";
import { APP_NAME } from "@/config/app";

export function Splash() {
  return (
    <div role="status" aria-label="Loading" className="flex min-h-screen items-center justify-center bg-background">
      <div className="flex flex-col items-center gap-3">
        <LogoMark className="h-10 w-10" />
        <p className="text-sm font-medium text-muted-foreground">{APP_NAME}</p>
      </div>
    </div>
  );
}
