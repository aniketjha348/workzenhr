"use client";

// Public candidate offer page (/offers/{id}?t={token}) — B10.
// Real App Router segment (filesystem routes resolve before the SPA
// catch-all rewrite in next.config.ts): the candidate arrives from the
// HR-sent link, the token is read from ?t= into state (never sent anywhere
// except the X-Offer-Token header) and the minimal token-verified offer
// view is loaded with a direct fetch — no auth client/session involved.

import { use, useEffect, useState, type FormEvent } from "react";

interface PublicOfferView {
  candidateName: string | null;
  jobTitle: string | null;
  compSummary: string | null;
  compDetail: string | null;
  payScheduleType: string | null;
  payScheduleAmount: number | null;
  currency: string | null;
  joiningDate: string | null;
  expiresAt: string | null;
  status: string | null;
}

interface ApiEnvelope<T> {
  success?: boolean;
  data?: T;
  error?: string | null;
  errorCode?: string | null;
}

async function publicFetch<T>(path: string, init: RequestInit): Promise<T> {
  const res = await fetch(path, init);
  const json = (await res.json().catch(() => null)) as ApiEnvelope<T> | null;
  if (!res.ok || !json || json.success === false) {
    throw new Error(json?.error ?? `Request failed (${res.status}). Please try again in a moment.`);
  }
  return json.data as T;
}

function tokenFromUrl(): string {
  const params = new URLSearchParams(window.location.search);
  return params.get("t") ?? params.get("token") ?? "";
}

export default function PublicOfferPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const [token, setToken] = useState("");
  const [tokenReady, setTokenReady] = useState(false);
  const [offer, setOffer] = useState<PublicOfferView | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [note, setNote] = useState("");
  const [confirmingDecline, setConfirmingDecline] = useState(false);
  const [responding, setResponding] = useState<"ACCEPT" | "DECLINE" | null>(null);
  const [done, setDone] = useState<string | null>(null);

  useEffect(() => {
    // The token lives in the URL, which only exists in the browser. Reading it
    // in an effect (rather than a state initializer) keeps SSR/hydration safe.
    // Scrub it from the address bar/history once captured in memory.
    const fromUrl = tokenFromUrl();
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setToken(fromUrl);
    setTokenReady(true);
    if (fromUrl) {
      const url = new URL(window.location.href);
      url.searchParams.delete("t");
      url.searchParams.delete("token");
      window.history.replaceState({}, "", `${url.pathname}${url.search}${url.hash}`);
    }
  }, []);

  const load = async (rawToken: string) => {
    setLoading(true);
    setError(null);
    try {
      const view = await publicFetch<PublicOfferView>(`/api/v1/public/offers/${encodeURIComponent(id)}`, {
        headers: { "X-Offer-Token": rawToken },
      });
      setOffer(view);
      if (view.status && view.status !== "SENT") setDone(view.status);
    } catch (err) {
      setOffer(null);
      setError(err instanceof Error ? err.message : "Something went wrong. Please try again in a moment.");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect
    if (tokenReady && token) void load(token);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tokenReady]);

  const respond = async (action: "ACCEPT" | "DECLINE") => {
    setResponding(action);
    setError(null);
    try {
      const view = await publicFetch<PublicOfferView>(`/api/v1/public/offers/${encodeURIComponent(id)}/respond`, {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-Offer-Token": token },
        body: JSON.stringify({ action, note: note.trim() || undefined }),
      });
      setOffer(view);
      setDone(view.status ?? (action === "ACCEPT" ? "ACCEPTED" : "DECLINED"));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Something went wrong. Please try again in a moment.");
    } finally {
      setResponding(null);
    }
  };

  const onPasteToken = (e: FormEvent) => {
    e.preventDefault();
    if (token.trim()) void load(token.trim());
  };

  const payLine = offer
    ? [
        offer.payScheduleAmount != null
          ? `${offer.currency ?? ""} ${Number(offer.payScheduleAmount).toLocaleString()}`
          : null,
        offer.payScheduleType ? `per ${offer.payScheduleType.toLowerCase()}` : null,
      ]
        .filter(Boolean)
        .join(" ")
    : null;

  const terminalMessage =
    done === "ACCEPTED"
      ? "You have accepted this offer. The hiring team will be in touch about next steps."
      : done === "DECLINED"
        ? "You have declined this offer. Thank you for letting us know."
        : done === "EXPIRED"
          ? "This offer has expired. Please contact the hiring team if you were expecting an extension."
          : done === "WITHDRAWN"
            ? "This offer has been withdrawn by the hiring team."
            : null;

  return (
    <div className="flex min-h-screen flex-col bg-muted/30">
      <main className="mx-auto w-full max-w-2xl flex-1 px-4 py-10 sm:px-6">
        <h1 className="text-2xl font-semibold">Your offer</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Review the details below and let us know whether you would like to accept.
        </p>

        {error && (
          <p role="alert" className="mt-6 rounded-md border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive">
            {error}
          </p>
        )}

        {loading && <p className="mt-8 text-sm text-muted-foreground">Loading your offer…</p>}

        {tokenReady && !token && !offer && (
          <form onSubmit={onPasteToken} className="mt-8 space-y-3 rounded-lg border bg-background p-5">
            <label htmlFor="offer-token" className="block text-sm font-medium">
              Access token
            </label>
            <p className="text-xs text-muted-foreground">
              This link needs the token from your offer email. Paste it here if the link did not carry it.
            </p>
            <input
              id="offer-token"
              type="text"
              value={token}
              onChange={(e) => setToken(e.target.value)}
              autoCapitalize="none"
              autoCorrect="off"
              spellCheck={false}
              className="w-full rounded-md border bg-transparent px-3 py-2 font-mono text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring"
              autoComplete="off"
            />
            <button
              type="submit"
              disabled={!token.trim()}
              className="rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground outline-none transition-colors hover:bg-primary/90 focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60"
            >
              View offer
            </button>
          </form>
        )}

        {offer && (
          <section className="mt-8 space-y-5 rounded-lg border bg-background p-5 sm:p-6">
            <div>
              <h2 className="text-lg font-semibold">{offer.jobTitle ?? "Offer"}</h2>
              {offer.candidateName && <p className="text-sm text-muted-foreground">For {offer.candidateName}</p>}
            </div>

            <dl className="grid gap-3 text-sm sm:grid-cols-2">
              {offer.compSummary && (
                <div>
                  <dt className="text-muted-foreground">Compensation</dt>
                  <dd className="font-medium">{offer.compSummary}</dd>
                </div>
              )}
              {payLine && (
                <div>
                  <dt className="text-muted-foreground">Pay schedule</dt>
                  <dd className="font-medium">{payLine}</dd>
                </div>
              )}
              {offer.joiningDate && (
                <div>
                  <dt className="text-muted-foreground">Joining date</dt>
                  <dd className="font-medium">{offer.joiningDate}</dd>
                </div>
              )}
              {offer.expiresAt && (
                <div>
                  <dt className="text-muted-foreground">Respond by</dt>
                  <dd className="font-medium">{new Date(offer.expiresAt).toLocaleDateString()}</dd>
                </div>
              )}
              <div>
                <dt className="text-muted-foreground">Status</dt>
                <dd className="font-medium">{offer.status ?? "—"}</dd>
              </div>
            </dl>

            {offer.compDetail && (
              <div>
                <h3 className="text-sm font-medium">Breakdown</h3>
                <p className="mt-1 whitespace-pre-wrap rounded-md bg-muted/40 p-3 text-sm text-muted-foreground">
                  {offer.compDetail}
                </p>
              </div>
            )}

            {terminalMessage ? (
              <p role="status" aria-live="polite" className="rounded-md bg-muted/40 px-4 py-3 text-sm">{terminalMessage}</p>
            ) : (
              <div className="space-y-3">
                <label htmlFor="offer-note" className="block text-sm font-medium">
                  Note (optional)
                </label>
                <textarea
                  id="offer-note"
                  rows={3}
                  value={note}
                  onChange={(e) => setNote(e.target.value)}
                  placeholder="Anything you would like the hiring team to know…"
                  className="w-full rounded-md border bg-transparent px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring"
                />
                {confirmingDecline ? (
                  <div className="space-y-3 rounded-md border border-destructive/30 bg-destructive/5 p-3.5">
                    <p className="text-sm font-medium text-destructive">
                      Are you sure you want to decline this offer? This response cannot be undone.
                    </p>
                    <div className="flex flex-wrap gap-2">
                      <button
                        type="button"
                        disabled={responding !== null}
                        onClick={() => void respond("DECLINE")}
                        className="rounded-md bg-destructive px-4 py-2 text-sm font-medium text-destructive-foreground outline-none transition-colors hover:bg-destructive/90 focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60"
                      >
                        {responding === "DECLINE" ? "Declining…" : "Confirm decline"}
                      </button>
                      <button
                        type="button"
                        disabled={responding !== null}
                        onClick={() => setConfirmingDecline(false)}
                        className="rounded-md border px-4 py-2 text-sm font-medium outline-none transition-colors hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60"
                      >
                        Cancel
                      </button>
                    </div>
                  </div>
                ) : (
                  <div className="flex flex-wrap gap-3">
                    <button
                      type="button"
                      disabled={responding !== null}
                      onClick={() => void respond("ACCEPT")}
                      className="rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground outline-none transition-colors hover:bg-primary/90 focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60"
                    >
                      {responding === "ACCEPT" ? "Accepting…" : "Accept offer"}
                    </button>
                    <button
                      type="button"
                      disabled={responding !== null}
                      onClick={() => setConfirmingDecline(true)}
                      className="rounded-md border px-4 py-2 text-sm font-medium outline-none transition-colors hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60"
                    >
                      Decline offer
                    </button>
                  </div>
                )}
              </div>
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
