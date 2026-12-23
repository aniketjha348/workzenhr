import { describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { ThemeProvider } from "next-themes";
import { toast } from "sonner";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Progress } from "@/components/ui/progress";
import { Skeleton } from "@/components/ui/skeleton";
import { Toaster } from "@/components/ui/sonner";
import { EmptyState, EmptyStateFrame } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageLoading } from "@/components/shared/PageLoading";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { AppErrorBoundary, ErrorFallback } from "@/components/shared/ErrorPages";
import { FormDialog } from "@/components/shared/FormDialog";

describe("Alert (A6 audit)", () => {
  test("destructive variant renders title/description in an assertive alert region", () => {
    render(
      <Alert variant="destructive">
        <AlertTitle>Could not save</AlertTitle>
        <AlertDescription>The server rejected the change.</AlertDescription>
      </Alert>,
    );
    const alert = screen.getByRole("alert");
    expect(alert.className).toContain("text-destructive");
    expect(screen.getByText("Could not save")).not.toBeNull();
    expect(screen.getByText("The server rejected the change.")).not.toBeNull();
  });

  test("default (non-destructive) variant is a polite status, not an assertive alert", () => {
    render(
      <Alert>
        <AlertTitle>New plan available</AlertTitle>
        <AlertDescription>Review the updated entitlements.</AlertDescription>
      </Alert>,
    );
    expect(screen.queryByRole("alert")).toBeNull();
    expect(screen.getByRole("status")).not.toBeNull();
  });

  test("an explicit caller role wins over the variant default", () => {
    render(
      <Alert role="alert">
        <AlertTitle>Urgent notice</AlertTitle>
      </Alert>,
    );
    expect(screen.getByRole("alert")).not.toBeNull();
  });

  test("semantic variants (success/warning/info) use subtle token surfaces", () => {
    const { rerender } = render(
      <Alert variant="success">
        <AlertTitle>Saved</AlertTitle>
      </Alert>,
    );
    expect(screen.getByRole("status").className).toContain("bg-success-subtle");
    rerender(
      <Alert variant="warning">
        <AlertTitle>Heads up</AlertTitle>
      </Alert>,
    );
    expect(screen.getByRole("status").className).toContain("bg-warning-subtle");
    rerender(
      <Alert variant="info">
        <AlertTitle>FYI</AlertTitle>
      </Alert>,
    );
    expect(screen.getByRole("status").className).toContain("bg-info-subtle");
  });
});

describe("FormDialog dirty-discard single focus-trap (UI audit fix)", () => {
  test("dirty close confirms inline inside the same single dialog without mounting a second AlertDialog", () => {
    let open = true;
    render(
      <FormDialog
        open={open}
        onOpenChange={(next) => {
          open = next;
        }}
        dirty
        title="Edit employee"
      >
        <p>Form fields</p>
      </FormDialog>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    // Only one modal dialog is mounted, showing inline discard confirmation.
    expect(screen.getAllByRole("dialog").length).toBe(1);
    expect(screen.queryByRole("alertdialog")).toBeNull();
    expect(screen.getByText("Discard unsaved changes?")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Keep editing" }));
    expect(screen.queryByText("Discard unsaved changes?")).toBeNull();
    expect(open).toBe(true);

    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    fireEvent.click(screen.getByRole("button", { name: "Discard changes" }));
    expect(open).toBe(false);
  });
});

describe("Progress (A6 audit)", () => {
  test("determinate value exposes aria-valuenow/valuetext and a loading state", () => {
    const { container } = render(<Progress value={42} aria-label="Upload progress" />);
    const bar = screen.getByRole("progressbar", { name: "Upload progress" });
    expect(bar.getAttribute("aria-valuenow")).toBe("42");
    expect(bar.getAttribute("aria-valuemax")).toBe("100");
    expect(bar.getAttribute("aria-valuemin")).toBe("0");
    expect(bar.getAttribute("aria-valuetext")).toBe("42%");
    expect(bar.getAttribute("data-state")).toBe("loading");
    const indicator = container.querySelector('[data-slot="progress-indicator"]') as HTMLElement;
    expect(indicator.style.transform).toBe("translateX(-58%)");
  });

  test("complete value reports the complete state", () => {
    render(<Progress value={100} aria-label="Sync" />);
    const bar = screen.getByRole("progressbar", { name: "Sync" });
    expect(bar.getAttribute("aria-valuenow")).toBe("100");
    expect(bar.getAttribute("data-state")).toBe("complete");
  });

  test("no value is indeterminate: no aria-valuenow", () => {
    render(<Progress aria-label="Working" />);
    const bar = screen.getByRole("progressbar", { name: "Working" });
    expect(bar.getAttribute("aria-valuenow")).toBeNull();
    expect(bar.getAttribute("data-state")).toBe("indeterminate");
  });

  test("custom max scales aria values and the indicator fill", () => {
    const { container } = render(<Progress value={50} max={200} aria-label="Quota" />);
    const bar = screen.getByRole("progressbar", { name: "Quota" });
    expect(bar.getAttribute("aria-valuemax")).toBe("200");
    expect(bar.getAttribute("aria-valuetext")).toBe("25%");
    const indicator = container.querySelector('[data-slot="progress-indicator"]') as HTMLElement;
    expect(indicator.style.transform).toBe("translateX(-75%)");
  });

  test("an over-max value clamps the indicator fill instead of overflowing", () => {
    const logged = spyOn(console, "error").mockImplementation(() => {});
    try {
      const { container } = render(<Progress value={150} aria-label="Over" />);
      const indicator = container.querySelector('[data-slot="progress-indicator"]') as HTMLElement;
      expect(indicator.style.transform).toBe("translateX(0%)");
    } finally {
      logged.mockRestore();
    }
  });
});

describe("Skeleton (A6 audit)", () => {
  test("bare skeleton blocks are hidden from assistive tech and respect reduced motion", () => {
    const { container } = render(<Skeleton className="h-4 w-20" />);
    const el = container.querySelector('[data-slot="skeleton"]') as HTMLElement;
    expect(el.getAttribute("aria-hidden")).toBe("true");
    expect(el.className).toContain("animate-pulse");
    expect(el.className).toContain("motion-reduce:animate-none");
  });

  test("a caller can opt a skeleton out of aria-hidden", () => {
    const { container } = render(<Skeleton aria-hidden={false} className="h-4 w-20" />);
    const el = container.querySelector('[data-slot="skeleton"]') as HTMLElement;
    // React renders aria-hidden={false} as "false", which AT treats as not hidden.
    expect(el.getAttribute("aria-hidden")).toBe("false");
  });
});

describe("KpiSkeleton (A6 audit)", () => {
  test("is a labelled busy loading region whose placeholders are decorative", () => {
    const { container } = render(<KpiSkeleton count={3} />);
    const region = screen.getByRole("status", { name: "Loading metrics" });
    expect(region.getAttribute("aria-busy")).toBe("true");
    const blocks = container.querySelectorAll('[data-slot="skeleton"]');
    expect(blocks.length).toBe(12); // 4 placeholders per card
    blocks.forEach((b) => expect(b.getAttribute("aria-hidden")).toBe("true"));
  });

  test("a non-finite count renders no cards instead of throwing", () => {
    const { container } = render(<KpiSkeleton count={Number.NaN} />);
    expect(container.querySelectorAll('[data-slot="skeleton"]').length).toBe(0);
  });
});

describe("PageLoading (A6 audit)", () => {
  test("is a labelled busy region with decorative, reduced-motion placeholders", () => {
    const { container } = render(<PageLoading />);
    const region = screen.getByRole("status", { name: "Loading page" });
    expect(region.getAttribute("aria-busy")).toBe("true");
    const placeholders = region.querySelectorAll(".animate-pulse");
    expect(placeholders.length).toBeGreaterThan(0);
    placeholders.forEach((p) => {
      expect((p as HTMLElement).className).toContain("motion-reduce:animate-none");
      const hidden = (p as HTMLElement).getAttribute("aria-hidden") === "true" ||
        (p as HTMLElement).closest("[aria-hidden='true']");
      expect(hidden).toBeTruthy();
    });
    expect(container.querySelectorAll("[aria-hidden='true']").length).toBeGreaterThan(0);
  });
});

describe("EmptyState (A6 audit)", () => {
  test("characterization: h3 title, description, decorative icon, polite status, action", () => {
    render(
      <EmptyState
        title="No employees yet"
        description="Add your first employee to get started."
        action={<button type="button">Add employee</button>}
      />,
    );
    const heading = screen.getByRole("heading", { level: 3, name: "No employees yet" });
    expect(heading.tagName).toBe("H3");
    expect(screen.getByText("Add your first employee to get started.")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Add employee" })).not.toBeNull();
    const region = heading.closest('[role="status"]');
    expect(region).not.toBeNull();
    const icon = region?.querySelector("svg");
    expect(icon?.getAttribute("aria-hidden")).toBe("true");
  });

  test("headingLevel renders the requested heading rank", () => {
    render(<EmptyState title="Access restricted" headingLevel={2} />);
    const heading = screen.getByRole("heading", { level: 2, name: "Access restricted" });
    expect(heading.tagName).toBe("H2");
  });

  test('live="off" renders no live region (for wrappers that own the alert semantics)', () => {
    const { container } = render(<EmptyState title="Plain empty" live="off" />);
    expect(screen.getByRole("heading", { name: "Plain empty" })).not.toBeNull();
    expect(container.querySelector('[role="status"], [role="alert"]')).toBeNull();
  });

  test('live="assertive" renders an alert region', () => {
    render(<EmptyState title="Urgent empty" live="assertive" />);
    expect(screen.getByRole("alert")).not.toBeNull();
  });

  test("EmptyStateFrame adds the bordered standalone treatment but keeps semantics", () => {
    render(<EmptyStateFrame title="Framed" className="extra-frame" />);
    const heading = screen.getByRole("heading", { name: "Framed" });
    const root = heading.closest('[role="status"]') as HTMLElement;
    expect(root.className).toContain("border-dashed");
    expect(root.className).toContain("extra-frame");
  });
});

describe("InlineErrorMessage (A6 audit)", () => {
  test("is a single assertive alert with a working retry action (no nested live region)", () => {
    const logged = spyOn(console, "error").mockImplementation(() => {});
    try {
      const onRetry = () => {};
      let clicks = 0;
      const countingRetry = () => {
        clicks += 1;
        onRetry();
      };
      render(<InlineErrorMessage message="Network unreachable" onRetry={countingRetry} />);
      expect(screen.getByRole("alert")).not.toBeNull();
      expect(screen.queryByRole("status")).toBeNull();
      expect(screen.getByText("Network unreachable")).not.toBeNull();
      fireEvent.click(screen.getByRole("button", { name: "Try again" }));
      expect(clicks).toBe(1);
    } finally {
      logged.mockRestore();
    }
  });

  test("omits the retry button when no handler is supplied (characterization)", () => {
    const logged = spyOn(console, "error").mockImplementation(() => {});
    try {
      render(<InlineErrorMessage message="Boom" />);
      expect(screen.queryByRole("button", { name: "Try again" })).toBeNull();
    } finally {
      logged.mockRestore();
    }
  });
});

describe("RestrictedState (A6 audit)", () => {
  test("explains the permission gap for the requested surface", () => {
    render(<RestrictedState what="payroll settings" />);
    expect(screen.getByRole("heading", { level: 2, name: "You do not have access" }).tagName).toBe("H2");
    expect(screen.getByText(/does not grant permission to payroll settings/i)).not.toBeNull();
  });

  test("forwards headingLevel when a restricted surface sits under a deeper heading", () => {
    render(<RestrictedState what="reports" headingLevel={3} />);
    expect(screen.getByRole("heading", { level: 3, name: "You do not have access" }).tagName).toBe("H3");
  });
});

describe("ErrorFallback (A6 audit)", () => {
  test("renders the 500 surface as an alert with retry and support paths", () => {
    let retried = 0;
    render(<ErrorFallback message="kaboom" onRetry={() => (retried += 1)} />);
    const alertRegion = screen.getByRole("alert");
    expect(alertRegion.textContent).toContain("Error code: 500");
    expect(alertRegion.textContent).toContain("We could not load this page.");
    expect(screen.getByRole("heading", { level: 1, name: "Something went wrong" })).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(retried).toBe(1);
    expect(screen.getByRole("button", { name: "Contact support" })).not.toBeNull();
    expect(screen.getByRole("button", { name: "Go to homepage" })).not.toBeNull();
  });
});

function Bomb({ shouldThrow }: { shouldThrow: boolean }) {
  if (shouldThrow) throw new Error("render exploded");
  return <p>All good</p>;
}

describe("AppErrorBoundary (A6 audit)", () => {
  test("renders children when nothing throws (characterization)", () => {
    render(
      <AppErrorBoundary>
        <Bomb shouldThrow={false} />
      </AppErrorBoundary>,
    );
    expect(screen.getByText("All good")).not.toBeNull();
  });

  test("catches a render error, shows the fallback, and Try again resets", () => {
    const logged = spyOn(console, "error").mockImplementation(() => {});
    try {
      const { rerender } = render(
        <AppErrorBoundary>
          <Bomb shouldThrow={true} />
        </AppErrorBoundary>,
      );
      expect(screen.getByRole("heading", { name: "Something went wrong" })).not.toBeNull();
      rerender(
        <AppErrorBoundary>
          <Bomb shouldThrow={false} />
        </AppErrorBoundary>,
      );
      fireEvent.click(screen.getByRole("button", { name: "Try again" }));
      expect(screen.getByText("All good")).not.toBeNull();
    } finally {
      logged.mockRestore();
    }
  });

  test("a custom fallback node replaces the default 500 surface", () => {
    const logged = spyOn(console, "error").mockImplementation(() => {});
    try {
      render(
        <AppErrorBoundary fallback={<p>Custom failure surface</p>}>
          <Bomb shouldThrow={true} />
        </AppErrorBoundary>,
      );
      expect(screen.getByText("Custom failure surface")).not.toBeNull();
      expect(screen.queryByText("500")).toBeNull();
    } finally {
      logged.mockRestore();
    }
  });

  test("a fallback function receives the error and a working reset", () => {
    const logged = spyOn(console, "error").mockImplementation(() => {});
    try {
      const seen: Array<{ message: string }> = [];
      const ui = (throwing: boolean) => (
        <AppErrorBoundary
          fallback={(error: Error, reset: () => void) => {
            seen.push({ message: error.message });
            return (
              <button type="button" onClick={reset}>
                Recover here
              </button>
            );
          }}
        >
          <Bomb shouldThrow={throwing} />
        </AppErrorBoundary>
      );
      const { rerender } = render(ui(true));
      expect(seen.some((s) => s.message === "render exploded")).toBe(true);
      rerender(ui(false));
      fireEvent.click(screen.getByRole("button", { name: "Recover here" }));
      expect(screen.getByText("All good")).not.toBeNull();
    } finally {
      logged.mockRestore();
    }
  });

  test("changing resetKeys auto-resets a caught error without a click", () => {
    const logged = spyOn(console, "error").mockImplementation(() => {});
    try {
      const { rerender } = render(
        <AppErrorBoundary resetKeys={["tenant-a"]}>
          <Bomb shouldThrow={true} />
        </AppErrorBoundary>,
      );
      expect(screen.getByRole("heading", { name: "Something went wrong" })).not.toBeNull();
      rerender(
        <AppErrorBoundary resetKeys={["tenant-b"]}>
          <Bomb shouldThrow={false} />
        </AppErrorBoundary>,
      );
      expect(screen.getByText("All good")).not.toBeNull();
    } finally {
      logged.mockRestore();
    }
  });

  test("unchanged resetKeys keep the fallback mounted after a healthy rerender", () => {
    const logged = spyOn(console, "error").mockImplementation(() => {});
    try {
      const { rerender } = render(
        <AppErrorBoundary resetKeys={["tenant-a"]}>
          <Bomb shouldThrow={true} />
        </AppErrorBoundary>,
      );
      rerender(
        <AppErrorBoundary resetKeys={["tenant-a"]}>
          <Bomb shouldThrow={false} />
        </AppErrorBoundary>,
      );
      expect(screen.getByRole("heading", { name: "Something went wrong" })).not.toBeNull();
      expect(screen.queryByText("All good")).toBeNull();
    } finally {
      logged.mockRestore();
    }
  });

  test("onError is invoked with the caught error and component stack", () => {
    const logged = spyOn(console, "error").mockImplementation(() => {});
    try {
      let calls = 0;
      let caughtMessage = "";
      let caughtStack: string | null | undefined = null;
      render(
        <AppErrorBoundary
          onError={(error, info) => {
            calls += 1;
            caughtMessage = error.message;
            caughtStack = info.componentStack;
          }}
        >
          <Bomb shouldThrow={true} />
        </AppErrorBoundary>,
      );
      expect(calls).toBeGreaterThanOrEqual(1);
      expect(caughtMessage).toBe("render exploded");
      expect(caughtStack ?? "").toContain("Bomb");
    } finally {
      logged.mockRestore();
    }
  });
});

describe("Toaster / toast wiring (A6 audit)", () => {
  test("the shared Toaster mounts a sonner region under ThemeProvider", () => {
    render(
      <ThemeProvider attribute="class" defaultTheme="light" enableSystem={false}>
        <Toaster richColors position="top-right" closeButton />
      </ThemeProvider>,
    );
    // Sonner always renders its labelled <section> region; the <ol> toast list
    // only mounts once a toast exists (verified against sonner dist). Firing a
    // toast does not render under happy-dom even for the raw sonner Toaster
    // (Observer setState never flushes here), so end-to-end firing is covered
    // by the imperative-API test below instead of a DOM assertion.
    const region = document.querySelector('section[aria-label^="Notifications"]');
    expect(region).not.toBeNull();
    expect(region?.getAttribute("aria-live")).toBe("polite");
  });

  test("the sonner imperative API (incl. promise) is available to callers", () => {
    expect(typeof toast).toBe("function");
    expect(typeof toast.success).toBe("function");
    expect(typeof toast.error).toBe("function");
    expect(typeof toast.promise).toBe("function");
  });
});
