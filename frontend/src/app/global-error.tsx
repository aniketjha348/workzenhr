"use client";

// Root error boundary (Next `global-error`): catches errors thrown in the
// root layout itself, where `error.tsx` and the app providers are unavailable.
// Self-contained on purpose (inline styles, no app imports) because global
// CSS and providers may not have loaded when this renders.
import { useEffect } from "react";

export default function GlobalError({
  error,
  reset,
}: {
  error: Error & { digest?: string };
  reset: () => void;
}) {
  useEffect(() => {
    console.error("[app] global error", error);
  }, [error]);

  const button: React.CSSProperties = {
    borderRadius: 8,
    border: "1px solid #d4d4d8",
    background: "#fff",
    color: "#18181b",
    padding: "8px 14px",
    fontSize: 14,
    cursor: "pointer",
  };

  return (
    <html lang="en">
      <body style={{ margin: 0, background: "#fafafa", color: "#18181b", fontFamily: "system-ui, -apple-system, 'Segoe UI', sans-serif" }}>
        <div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center", padding: 24 }}>
          <div style={{ maxWidth: 440 }}>
            <p style={{ margin: 0, fontSize: 12, letterSpacing: 2, textTransform: "uppercase", color: "#71717a" }}>500</p>
            <h1 style={{ margin: "8px 0", fontSize: 24 }}>Something went wrong</h1>
            <p style={{ margin: 0, fontSize: 14, lineHeight: 1.6, color: "#52525b" }}>
              An unexpected error occurred while loading the application. Your data is safe.
            </p>
            {error.digest && (
              <p style={{ marginTop: 8, fontSize: 12, color: "#a1a1aa" }}>Reference: {error.digest}</p>
            )}
            <div style={{ display: "flex", gap: 8, marginTop: 18 }}>
              <button type="button" onClick={() => reset()} style={button}>
                Try again
              </button>
              <button type="button" onClick={() => window.location.reload()} style={{ ...button, background: "#18181b", color: "#fff", borderColor: "#18181b" }}>
                Reload
              </button>
            </div>
          </div>
        </div>
      </body>
    </html>
  );
}
