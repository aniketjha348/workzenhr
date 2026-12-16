// Public contractor portal route (/contractor). Server shell only: the
// surface is entirely client-driven (the credential lives in the URL or
// sessionStorage and every load happens after mount), so it opts out of the
// cache-components shell exactly like the SPA root and renders the client
// portal inside Suspense.
import { Suspense } from "react";
import { ContractorPortalClient } from "./ContractorPortalClient";

export const instant = false;

export default function ContractorPortalPage() {
  return (
    <Suspense fallback={<div className="min-h-screen bg-muted/30" />}>
      <ContractorPortalClient />
    </Suspense>
  );
}
