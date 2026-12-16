// Chapter VI-A section 80D health insurance (self/family and parents) (split from chapter-vi-a.ts).

import { declaredAmount, type ChapterVIASectionContext } from "./chapter-vi-a-caps";

export function applySection80D(ctx: ChapterVIASectionContext): void {
  const { declarations, caps, options, push, allowedByRegime, isSeniorSelf } = ctx;
  // 80D health insurance: self/family and parents have separate age-based caps.
  {
    const claimed = declaredAmount(declarations["80D"]);
    const cap = isSeniorSelf ? caps.section80DSenior : caps.section80D;
    const allowed = allowedByRegime("80D") ? Math.min(claimed, cap) : 0;
    push("80D", claimed, cap, allowed, !allowedByRegime("80D") ? "regime" : allowed < claimed ? "capped" : "ok");
  }
  {
    const claimed = declaredAmount(declarations["80D_PARENTS"]);
    const cap = options.areParentsSenior ? caps.section80DParentsSenior : caps.section80DParents;
    const allowed = allowedByRegime("80D_PARENTS") ? Math.min(claimed, cap) : 0;
    push("80D_PARENTS", claimed, cap, allowed, !allowedByRegime("80D_PARENTS") ? "regime" : allowed < claimed ? "capped" : "ok");
  }
}
