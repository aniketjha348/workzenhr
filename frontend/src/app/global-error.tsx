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
    border: "1px solid #cbd5e1",
    background: "#fff",
    color: "#1e293b",
    padding: "8px 14px",
    fontSize: 14,
    cursor: "pointer",
  };

  return (
    <html lang="en">
      <body style={{ margin: 0, background: "#f8fafc", color: "#1e293b", fontFamily: "system-ui, -apple-system, 'Segoe UI', sans-serif" }}>
        <div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center", padding: 24 }}>
          <div style={{ maxWidth: 440 }}>
            <p style={{ margin: 0, fontSize: 12, letterSpacing: 2, textTransform: "uppercase", color: "#64748b" }}>500</p>
            <h1 style={{ margin: "8px 0", fontSize: 24 }}>Something went wrong</h1>
            <p style={{ margin: 0, fontSize: 14, lineHeight: 1.6, color: "#475569" }}>
              An unexpected error occurred while loading the application. Try again, or reload the
              page. If the problem continues, contact support with the reference below.
            </p>
            {error.digest && (
              <p style={{ marginTop: 8, fontSize: 12, color: "#94a3b8" }}>Reference: {error.digest}</p>
            )}
            <div style={{ display: "flex", gap: 8, marginTop: 18 }}>
              <button type="button" onClick={() => reset()} style={button}>
                Try again
              </button>
              <button type="button" onClick={() => window.location.reload()} style={{ ...button, background: "#2563eb", color: "#fff", borderColor: "#2563eb" }}>
                Reload
              </button>
            </div>
          </div>
        </div>
      </body>
    </html>
  );
}
