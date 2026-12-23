"use client";

// WorkZen HR — production error surfaces: 404 page, workspace-not-found and
// a render-error boundary (500) with a reload path.
import { Component, useEffect, type ErrorInfo, type ReactNode } from "react";
import { Logo } from "@/components/shared/Logo";
import { Button } from "@/components/ui/button";
import { SITE_URL } from "@/config/app";
// router-core, not the router.client barrel: the barrel pulls in <Link> ->
// preload registry, and every lazy surface imports this module (ErrorBoundary
// wraps them), which closed error-surface cycles.
import { navigate } from "@/components/layout/router-core.client";

interface NotFoundPageProps {
  title?: string;
  description?: string;
  homeTo?: string;
  homeLabel?: string;
  fullScreen?: boolean;
}

export function NotFoundPage({
  title = "Page not found",
  description = "The page you are looking for does not exist or has been moved.",
  homeTo = "/",
  homeLabel = "Go to homepage",
  fullScreen = true,
}: NotFoundPageProps) {
  const goHome = () => {
    // Absolute targets (e.g. the marketing apex from an unknown tenant host)
    // must leave the SPA — navigate() only handles in-app hash routes.
    if (/^https?:\/\//.test(homeTo)) window.location.assign(homeTo);
    else navigate(homeTo);
    window.scrollTo({ top: 0 });
  };
  return (
    <div
      className={`flex items-center justify-center bg-background px-6 ${
        fullScreen ? "min-h-screen" : "min-h-[60vh]"
      }`}
    >
      <div className="flex max-w-md flex-col items-start gap-4">
        <Logo />
        <p className="font-mono text-xs font-medium text-muted-foreground">404</p>
        <h1 className="text-title font-semibold">{title}</h1>
        <p className="text-sm leading-relaxed text-muted-foreground">{description}</p>
        <div className="mt-2 flex flex-wrap gap-2">
          <Button type="button" onClick={goHome}>
            {homeLabel}
          </Button>
          <Button
            type="button"
            variant="outline"
            onClick={() => {
              // A 404 can be the first history entry (direct link or refresh):
              // history.back() would leave the app or do nothing, so fall back
              // to the home route instead.
              if (window.history.length > 1) window.history.back();
              else goHome();
            }}
          >
            Go back
          </Button>
        </div>
      </div>
    </div>
  );
}

/** Unknown workspace subdomain (e.g. made-up.localhost) */
export function WorkspaceNotFoundPage({ slug }: { slug: string }) {
  // "/" on a tenant host redirects back to /login and loops on this
  // surface; send the visitor to the marketing apex instead.
  return (
    <NotFoundPage
      title="Workspace not found"
      description={`There is no workspace at "${slug}". Check the address, or ask your HR team for the right link.`}
      homeTo={SITE_URL}
      homeLabel="Go to WorkZen HR"
    />
  );
}

export function ErrorFallback({
  message,
  reference,
  onRetry,
}: {
  message?: string;
  /** Support reference (Next.js error digest) shown when the server provides one. */
  reference?: string;
  onRetry?: () => void;
}) {
  useEffect(() => {
    if (message) console.error(message);
  }, [message]);

  return (
    <div role="alert" className="flex min-h-screen items-center justify-center bg-background px-6">
      <div className="flex max-w-md flex-col items-start gap-4">
        <Logo />
        <p className="font-mono text-xs font-medium text-muted-foreground">Error code: 500</p>
        <h1 className="text-title font-semibold">Something went wrong</h1>
        <p className="text-sm leading-relaxed text-muted-foreground">
          We could not load this page. Please try again, or contact support if the issue persists.
        </p>
        {reference && (
          <p className="font-mono text-xs text-muted-foreground">Reference: {reference}</p>
        )}
        <div className="mt-2 flex flex-wrap gap-2">
          {onRetry && (
            <Button type="button" onClick={onRetry}>
              Try again
            </Button>
          )}
          <Button type="button" variant="outline" onClick={() => navigate("/contact")}>
            Contact support
          </Button>
          <Button type="button" variant="outline" onClick={() => navigate("/")}>
            Go to homepage
          </Button>
        </div>
      </div>
    </div>
  );
}

interface BoundaryState {
  error: Error | null;
}

export interface AppErrorBoundaryProps {
  children: ReactNode;
  /** Node, or a render function receiving the caught error and a reset callback. Defaults to ErrorFallback (500 surface). */
  fallback?: ReactNode | ((error: Error, reset: () => void) => ReactNode);
  /** When any key changes (shallow compare) a caught error auto-resets — e.g. on tenant/route change. */
  resetKeys?: unknown[];
  /** Error logging hook, called in addition to the default console.error in componentDidCatch. */
  onError?: (error: Error, info: ErrorInfo) => void;
}

function resetKeysChanged(a?: unknown[], b?: unknown[]): boolean {
  if (a === b) return false;
  if (!a || !b || a.length !== b.length) return true;
  return a.some((key, i) => !Object.is(key, b[i]));
}

/** Catches render errors anywhere below and shows the 500 surface. */
export class AppErrorBoundary extends Component<AppErrorBoundaryProps, BoundaryState> {
  state: BoundaryState = { error: null };

  static getDerivedStateFromError(error: Error): BoundaryState {
    return { error };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error("[app] render error", error, info.componentStack);
    this.props.onError?.(error, info);
  }

  componentDidUpdate(prevProps: AppErrorBoundaryProps) {
    if (this.state.error && resetKeysChanged(prevProps.resetKeys, this.props.resetKeys)) {
      this.setState({ error: null });
    }
  }

  reset = () => this.setState({ error: null });

  render() {
    const { error } = this.state;
    if (error) {
      const { fallback } = this.props;
      if (typeof fallback === "function") {
        return (fallback as (error: Error, reset: () => void) => ReactNode)(error, this.reset);
      }
      if (fallback !== undefined) return fallback;
      return <ErrorFallback message={error.message} onRetry={this.reset} />;
    }
    return this.props.children;
  }
}
