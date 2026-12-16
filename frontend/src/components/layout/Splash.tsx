// Branded full-page loading state, shared by the router (AppRoot), redirects
// and the App Router loading.tsx fallback. No client-only APIs, so it renders
// in both the client and server graphs.
import { APP_NAME } from "@/config/app";

export function Splash() {
  return (
    <div role="status" aria-label="Loading" className="flex min-h-screen items-center justify-center bg-background">
      <div className="flex flex-col items-center gap-3">
        <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-primary text-primary-foreground">
          <span className="text-lg font-bold">W</span>
        </div>
        <p className="text-sm text-muted-foreground">{APP_NAME}</p>
      </div>
    </div>
  );
}
