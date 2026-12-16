"use client";

// Public contractor portal (/contractor) — the destination for the portal
// token / portal password HR mints from Payroll → Contractors.
//
// The backend has shipped these routes since Waves S2/U3/W3 (public, no
// login): POST /api/v1/public/contractors/session (token → 12h session),
// POST /api/v1/public/contractors/session/password (contractor code +
// password → 12h session), GET /api/v1/public/contractors/payslips/session
// (X-Contractor-Session) and POST .../session/logout. This page is their only
// UI: possession of the credential is the authentication, so it talks to the
// public API directly with a plain fetch and never touches the tenant
// session store.

import { useCallback, useEffect, useState, type FormEvent } from "react";

interface ContractorPayslip {
  id: string;
  periodYear: number | null;
  periodMonth: number | null;
  gross: number | null;
  tds: number | null;
  totalDeductions: number | null;
  net: number | null;
  paymentStatus: string | null;
  paidDate: string | null;
  createdAt: string | null;
}

interface SessionView {
  sessionToken: string;
  contractorName: string | null;
  expiresAt: string | null;
}

interface ApiEnvelope<T> {
  success?: boolean;
  data?: T;
  error?: string | null;
}

const SESSION_KEY = "wzh-contractor-session";

const money = new Intl.NumberFormat("en-IN", {
  style: "currency",
  currency: "INR",
  maximumFractionDigits: 0,
});

const MONTHS = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
];

function periodLabel(year: number | null, month: number | null): string {
  if (!year || !month) return "—";
  return `${MONTHS[month - 1] ?? month} ${year}`;
}

function fmtDate(value: string | null): string {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "—" : date.toLocaleDateString("en-IN");
}

async function publicFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(path, init);
  const json = (await res.json().catch(() => null)) as ApiEnvelope<T> | null;
  if (!res.ok || !json || json.success === false) {
    throw new Error(json?.error ?? `Request failed (${res.status}). Please try again in a moment.`);
  }
  return json.data as T;
}

function readStoredSession(): SessionView | null {
  try {
    const raw = window.sessionStorage.getItem(SESSION_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as SessionView;
    if (!parsed.sessionToken) return null;
    if (parsed.expiresAt && new Date(parsed.expiresAt).getTime() <= Date.now()) return null;
    return parsed;
  } catch {
    return null;
  }
}

function storeSession(view: SessionView) {
  try {
    window.sessionStorage.setItem(SESSION_KEY, JSON.stringify(view));
  } catch {
    /* private mode — the session still works for this page load */
  }
}

function clearStoredSession() {
  try {
    window.sessionStorage.removeItem(SESSION_KEY);
  } catch {
    /* ignore */
  }
}

function tokenFromUrl(): string {
  const params = new URLSearchParams(window.location.search);
  return params.get("t") ?? params.get("token") ?? "";
}

export function ContractorPortalClient() {
  const [session, setSession] = useState<SessionView | null>(null);
  const [payslips, setPayslips] = useState<ContractorPayslip[] | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [mode, setMode] = useState<"token" | "password">("token");
  const [token, setToken] = useState("");
  const [contractorCode, setContractorCode] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [ready, setReady] = useState(false);

  const loadPayslips = useCallback(async (sessionToken: string) => {
    const rows = await publicFetch<ContractorPayslip[]>("/api/v1/public/contractors/payslips/session", {
      headers: { "X-Contractor-Session": sessionToken },
    });
    setPayslips(rows);
  }, []);

  const startSession = useCallback(
    async (view: SessionView) => {
      storeSession(view);
      setSession(view);
      setError(null);
      await loadPayslips(view.sessionToken);
    },
    [loadPayslips],
  );

  // Restore an existing 12h session, or consume a ?t= link from HR. The boot
  // body is async so nothing is set synchronously during the effect.
  useEffect(() => {
    let cancelled = false;
    async function boot() {
      await Promise.resolve();
      if (cancelled) return;
      const stored = readStoredSession();
      if (stored) {
        setSession(stored);
        try {
          await loadPayslips(stored.sessionToken);
        } catch (err) {
          setError(err instanceof Error ? err.message : "Could not load your payslips.");
        } finally {
          if (!cancelled) setReady(true);
        }
        return;
      }
      const fromUrl = tokenFromUrl();
      if (fromUrl) {
        setToken(fromUrl);
        // Scrub the one-time token from the address bar/history.
        const url = new URL(window.location.href);
        url.searchParams.delete("t");
        url.searchParams.delete("token");
        window.history.replaceState({}, "", `${url.pathname}${url.search}${url.hash}`);
        setLoading(true);
        try {
          const view = await publicFetch<SessionView>("/api/v1/public/contractors/session", {
            method: "POST",
            headers: { "X-Contractor-Token": fromUrl },
          });
          await startSession(view);
        } catch (err) {
          setError(err instanceof Error ? err.message : "Could not open the portal from this link.");
        } finally {
          setLoading(false);
          setReady(true);
        }
        return;
      }
      setReady(true);
    }
    void boot();
    return () => {
      cancelled = true;
    };
  }, [loadPayslips, startSession]);

  async function loginWithToken(e: FormEvent) {
    e.preventDefault();
    if (!token.trim()) return;
    setLoading(true);
    setError(null);
    try {
      const view = await publicFetch<SessionView>("/api/v1/public/contractors/session", {
        method: "POST",
        headers: { "X-Contractor-Token": token.trim() },
      });
      await startSession(view);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not open the portal.");
    } finally {
      setLoading(false);
    }
  }

  async function loginWithPassword(e: FormEvent) {
    e.preventDefault();
    if (!contractorCode.trim() || !password) return;
    setLoading(true);
    setError(null);
    try {
      // The company is resolved from the host by the server — always use the
      // workspace link HR shared, not a bare localhost URL.
      const view = await publicFetch<SessionView>("/api/v1/public/contractors/session/password", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ contractorCode: contractorCode.trim(), password }),
      });
      await startSession(view);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not sign in. Check the code and password.");
    } finally {
      setLoading(false);
    }
  }

  async function logout() {
    const sessionToken = session?.sessionToken;
    setSession(null);
    setPayslips(null);
    setPassword("");
    clearStoredSession();
    if (!sessionToken) return;
    try {
      await publicFetch<unknown>("/api/v1/public/contractors/session/logout", {
        method: "POST",
        headers: { "X-Contractor-Session": sessionToken },
      });
    } catch {
      /* local sign-out already happened */
    }
  }

  const totals = (payslips ?? []).reduce(
    (acc, p) => ({
      gross: acc.gross + Number(p.gross ?? 0),
      deductions: acc.deductions + Number(p.totalDeductions ?? 0),
      net: acc.net + Number(p.net ?? 0),
    }),
    { gross: 0, deductions: 0, net: 0 },
  );

  return (
    <div className="flex min-h-screen flex-col bg-muted/30">
      <main className="mx-auto w-full max-w-3xl flex-1 px-4 py-10 sm:px-6">
        <header className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <p className="text-2xs font-semibold uppercase tracking-[0.08em] text-muted-foreground">Contractor portal</p>
            <h1 className="mt-1 text-2xl font-semibold">Your payslips</h1>
            <p className="mt-1 text-sm text-muted-foreground">
              {session
                ? `Signed in as ${session.contractorName ?? "contractor"}.`
                : "Open the link from your HR team, or sign in with the portal code and password they shared."}
            </p>
          </div>
          {session && (
            <button
              type="button"
              onClick={() => void logout()}
              className="rounded-md border bg-background px-3 py-1.5 text-sm font-medium outline-none transition-colors hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring"
            >
              Sign out
            </button>
          )}
        </header>

        {error && (
          <p
            role="alert"
            aria-live="polite"
            className="mt-6 rounded-md border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
          >
            {error}
          </p>
        )}

        {!ready && <p className="mt-8 text-sm text-muted-foreground">Loading…</p>}

        {ready && !session && (
          <section className="mt-8 space-y-4 rounded-lg border bg-background p-5 sm:p-6">
            <div className="flex flex-wrap gap-1.5">
              <button
                type="button"
                onClick={() => setMode("token")}
                aria-pressed={mode === "token"}
                className={
                  mode === "token"
                    ? "rounded-md bg-primary px-3 py-1.5 text-sm font-medium text-primary-foreground outline-none transition-colors hover:bg-primary/90 focus-visible:ring-2 focus-visible:ring-ring"
                    : "rounded-md border px-3 py-1.5 text-sm font-medium outline-none transition-colors hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring"
                }
              >
                Portal link / token
              </button>
              <button
                type="button"
                onClick={() => setMode("password")}
                aria-pressed={mode === "password"}
                className={
                  mode === "password"
                    ? "rounded-md bg-primary px-3 py-1.5 text-sm font-medium text-primary-foreground outline-none transition-colors hover:bg-primary/90 focus-visible:ring-2 focus-visible:ring-ring"
                    : "rounded-md border px-3 py-1.5 text-sm font-medium outline-none transition-colors hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring"
                }
              >
                Contractor code + password
              </button>
            </div>

            {mode === "token" ? (
              <form onSubmit={(e) => void loginWithToken(e)} className="space-y-3">
                <label htmlFor="contractor-token" className="block text-sm font-medium">
                  Portal token
                </label>
                <p className="text-xs text-muted-foreground">
                  The link HR sent already carries the token. Paste it here only if the link did not open.
                </p>
                <input
                  id="contractor-token"
                  type="text"
                  value={token}
                  onChange={(e) => setToken(e.target.value)}
                  autoComplete="off"
                  autoCapitalize="none"
                  autoCorrect="off"
                  spellCheck={false}
                  placeholder="Paste your portal token…"
                  className="w-full rounded-md border bg-transparent px-3 py-2 font-mono text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring"
                />
                <button
                  type="submit"
                  disabled={loading || !token.trim()}
                  className="rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground outline-none transition-colors hover:bg-primary/90 focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60"
                >
                  {loading ? "Opening…" : "Open portal"}
                </button>
              </form>
            ) : (
              <form onSubmit={(e) => void loginWithPassword(e)} className="space-y-3">
                <div className="space-y-1.5">
                  <label htmlFor="contractor-code" className="block text-sm font-medium">
                    Contractor code
                  </label>
                  <input
                    id="contractor-code"
                    type="text"
                    value={contractorCode}
                    onChange={(e) => setContractorCode(e.target.value)}
                    autoComplete="username"
                    autoCapitalize="none"
                    autoCorrect="off"
                    spellCheck={false}
                    className="w-full rounded-md border bg-transparent px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring"
                  />
                </div>
                <div className="space-y-1.5">
                  <label htmlFor="contractor-password" className="block text-sm font-medium">
                    Portal password
                  </label>
                  <div className="relative">
                    <input
                      id="contractor-password"
                      type={showPassword ? "text" : "password"}
                      value={password}
                      onChange={(e) => setPassword(e.target.value)}
                      autoComplete="current-password"
                      className="w-full rounded-md border bg-transparent px-3 py-2 pr-14 text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring"
                    />
                    <button
                      type="button"
                      onClick={() => setShowPassword((v) => !v)}
                      aria-pressed={showPassword}
                      className="absolute inset-y-0 right-0 rounded-r-md px-3 text-xs font-medium text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
                    >
                      {showPassword ? "Hide" : "Show"}
                    </button>
                  </div>
                </div>
                <p className="text-xs text-muted-foreground">
                  Your company is detected from this link — always sign in from the workspace URL HR shared.
                </p>
                <button
                  type="submit"
                  disabled={loading || !contractorCode.trim() || !password}
                  className="rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground outline-none transition-colors hover:bg-primary/90 focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60"
                >
                  {loading ? "Signing in…" : "Sign in"}
                </button>
              </form>
            )}
          </section>
        )}

        {session && (
          <section className="mt-8 space-y-4">
            {loading && <p className="text-sm text-muted-foreground">Loading your payslips…</p>}
            {!loading && payslips && payslips.length === 0 && (
              <p className="rounded-lg border bg-background px-4 py-5 text-sm text-muted-foreground">
                No payslips have been generated for you yet. They appear here as soon as your next payroll run is
                processed.
              </p>
            )}
            {!loading && payslips && payslips.length > 0 && (
              <>
                <div className="grid gap-3 sm:grid-cols-3">
                  {[
                    { label: "Gross (all periods)", value: totals.gross },
                    { label: "Deductions", value: totals.deductions },
                    { label: "Net paid", value: totals.net },
                  ].map((item) => (
                    <div key={item.label} className="rounded-lg border bg-background p-4">
                      <p className="text-2xs font-semibold uppercase tracking-[0.08em] text-muted-foreground">
                        {item.label}
                      </p>
                      <p className="mt-1 text-lg font-semibold tabular-nums">{money.format(item.value)}</p>
                    </div>
                  ))}
                </div>
                <div className="overflow-x-auto rounded-lg border bg-background">
                  <table aria-label="Contractor payslips" className="w-full text-sm">
                    <thead className="border-b text-left text-xs uppercase tracking-wide text-muted-foreground">
                      <tr>
                        <th scope="col" className="px-4 py-2.5 font-medium">Period</th>
                        <th scope="col" className="px-4 py-2.5 text-right font-medium">Gross</th>
                        <th scope="col" className="px-4 py-2.5 text-right font-medium">TDS</th>
                        <th scope="col" className="px-4 py-2.5 text-right font-medium">Deductions</th>
                        <th scope="col" className="px-4 py-2.5 text-right font-medium">Net</th>
                        <th scope="col" className="px-4 py-2.5 font-medium">Status</th>
                        <th scope="col" className="px-4 py-2.5 font-medium">Paid</th>
                      </tr>
                    </thead>
                    <tbody>
                      {payslips.map((p) => (
                        <tr key={p.id} className="border-b last:border-0">
                          <td className="whitespace-nowrap px-4 py-2.5">{periodLabel(p.periodYear, p.periodMonth)}</td>
                          <td className="px-4 py-2.5 text-right tabular-nums">{money.format(Number(p.gross ?? 0))}</td>
                          <td className="px-4 py-2.5 text-right tabular-nums">{money.format(Number(p.tds ?? 0))}</td>
                          <td className="px-4 py-2.5 text-right tabular-nums">
                            {money.format(Number(p.totalDeductions ?? 0))}
                          </td>
                          <td className="px-4 py-2.5 text-right font-medium tabular-nums">
                            {money.format(Number(p.net ?? 0))}
                          </td>
                          <td className="whitespace-nowrap px-4 py-2.5">{p.paymentStatus ?? "—"}</td>
                          <td className="whitespace-nowrap px-4 py-2.5">{fmtDate(p.paidDate)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </>
            )}
          </section>
        )}
      </main>
      <footer className="py-6 text-center">
        <p className="text-xs text-muted-foreground">© {new Date().getFullYear()} WorkZen HR</p>
      </footer>
    </div>
  );
}
