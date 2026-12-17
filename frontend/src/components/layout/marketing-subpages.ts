// WorkZen HR — marketing sub-page loaders (leaf module).
//
// Demo/careers are real <Link> targets, so their loaders are shared between
// lazy-pages.ts (which registers them for intent preload) and MarketingApp.tsx
// (which suspends on them). They live in this leaf rather than lazy-pages so
// MarketingApp does not import the module that dynamically imports it back —
// that edge was the last circular dependency madge reported.
//
// One memoized loader per page: the preload and the React.lazy boundary share
// the exact same promise, so the chunk cannot load twice.

function memoized<T>(factory: () => Promise<T>): () => Promise<T> {
  let pending: Promise<T> | null = null;
  return () => {
    if (!pending) {
      pending = factory().catch((error: unknown) => {
        pending = null;
        throw error;
      });
    }
    return pending;
  };
}

export const loadMarketingDemo = memoized(() =>
  import("@/modules/marketing/ui/DemoRequestPage").then((m) => ({ default: m.DemoRequestPage })),
);
export const loadMarketingCareers = memoized(() =>
  import("@/modules/marketing/ui/CareersPage").then((m) => ({ default: m.CareersPage })),
);
