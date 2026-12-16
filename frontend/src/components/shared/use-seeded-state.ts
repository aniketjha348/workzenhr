"use client";

import { useState, type Dispatch, type SetStateAction } from "react";

// ---------- useSeededState (render-phase reseed) ----------

/**
 * `useState` that reseeds when `seedKey` changes — for always-mounted
 * components (notably dialogs that cannot conditional-mount their form
 * via `{open && <Form/>}`) whose local state must reset when the entity
 * being edited changes.
 *
 * Semantics, precisely:
 * - Mount: value is `create()` (lazy useState initializer, called once).
 * - `seedKey` unchanged between renders: value is preserved untouched,
 *   even if the `create` closure identity or the data it closes over
 *   changed. `seedKey` is the ONLY reseed trigger — encode everything
 *   that should reset state into it (e.g. `employee?.id ?? "new"`, or
 *   `${id}:${openNonce}` to also force a reset for the same entity).
 * - `seedKey` changed since the last render: value resets to `create()`
 *   DURING render, using React's documented "adjusting state when a prop
 *   changes" pattern. React re-renders the component before committing,
 *   so there is no effect pass, no flash of stale state and no extra
 *   commit. The returned setter is the plain useState setter (stable
 *   identity, functional updates supported) and works normally after a
 *   reseed.
 * - `create` runs during render, so it must be pure and cheap with no
 *   side effects (StrictMode double-renders in dev may call it more
 *   than once).
 */
export function useSeededState<T>(seedKey: string, create: () => T): [T, Dispatch<SetStateAction<T>>] {
  const [value, setValue] = useState<T>(() => create());
  const [prevSeedKey, setPrevSeedKey] = useState(seedKey);
  if (seedKey !== prevSeedKey) {
    setPrevSeedKey(seedKey);
    setValue(create());
  }
  return [value, setValue];
}
