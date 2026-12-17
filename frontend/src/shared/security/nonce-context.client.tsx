"use client";

// Carries the per-request CSP nonce (#23) from the root layout (which reads it
// from the request headers proxy.ts set) to client components that render
// inline <script> tags during SSR — currently next-themes, whose theme
// bootstrap script runs before hydration and must carry the nonce to execute.

import { createContext, useContext, type ReactNode } from "react";

const NonceContext = createContext<string | undefined>(undefined);

export function NonceProvider({ nonce, children }: { nonce?: string; children: ReactNode }) {
  return <NonceContext.Provider value={nonce}>{children}</NonceContext.Provider>;
}

export function useNonce(): string | undefined {
  return useContext(NonceContext);
}
