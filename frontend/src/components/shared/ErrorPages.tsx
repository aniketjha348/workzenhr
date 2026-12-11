"use client";

// WorkZen HR — production error surfaces: 404 page, workspace-not-found and
// a render-error boundary (500) with a reload path.
import { Component, useEffect, type ErrorInfo, type ReactNode } from "react";
import { Logo } from "@/components/shared/Logo";
import { Button } from "@/components/ui/button";
import { navigate } from "@/components/layout/router.client";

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
  return (
    <div
      className={`flex items-center justify-center bg-background px-6 ${
        fullScreen ? "min-h-screen" : "min-h-[60vh]"
      }`}
    >
      <div className="flex max-w-md flex-col items-start gap-4">
        <Logo />
        <p className="text-xs font-medium uppercase tracking-widest text-muted-foreground">404</p>
        <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
        <p className="text-sm leading-relaxed text-muted-foreground">{description}</p>
        <div className="mt-2 flex flex-wrap gap-2">
          <Button
            onClick={() => {
              navigate(homeTo);
              // If we are already on the home path, navigate is a no-op by
              // design; still give the click visible feedback.
              window.scrollTo({ top: 0, behavior: "smooth" });
            }}
          >
            {homeLabel}
          </Button>
          <Button
            variant="outline"
            onClick={() => {
              // A 404 can be the first history entry (direct link or refresh):
              // history.back() would leave the app or do nothing, so fall back
              // to the home route instead.
              if (window.history.length > 1) window.history.back();
              else navigate(homeTo);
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
  return (
    <NotFoundPage
      title="Workspace not found"
      description={`There is no workspace at "${slug}". Check the address, or ask your HR team for the right link.`}
      homeTo="/"
      homeLabel="Go to WorkZen HR"
    />
  );
}

export function ErrorFallback({ message, onRetry }: { message?: string; onRetry?: () => void }) {
  useEffect(() => {
    if (message) console.error(message);
  }, [message]);

  return (
    <div role="alert" className="flex min-h-screen items-center justify-center bg-background px-6">
      <div className="flex max-w-md flex-col items-start gap-4">
        <Logo />
        <p className="text-xs font-medium uppercase tracking-widest text-muted-foreground">500</p>
        <h1 className="text-2xl font-semibold tracking-tight">Something went wrong</h1>
        <p className="text-sm leading-relaxed text-muted-foreground">
          An unexpected error occurred while rendering this page. Your data is safe — try reloading.
        </p>
        <div className="mt-2 flex flex-wrap gap-2">
          {onRetry && <Button onClick={onRetry}>Try again</Button>}
          <Button onClick={() => window.location.reload()}>Reload</Button>
          <Button variant="outline" onClick={() => navigate("/")}>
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
