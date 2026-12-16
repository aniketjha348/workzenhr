// Chapter VI-A sections 80TTA / 80TTB interest (split from chapter-vi-a.ts).

import { declaredAmount, type ChapterVIASectionContext } from "./chapter-vi-a-caps";

export function applySection80TT(ctx: ChapterVIASectionContext): void {
  const { declarations, caps, push, allowedByRegime, isSeniorSelf } = ctx;
  // 80TTA (savings interest) and 80TTB (senior interest) are mutually
  // exclusive, and both are prohibited by the NEW regime like every other
  // Chapter VI-A item (only 80CCD2 survives there).
  {
    const ttaClaimed = declaredAmount(declarations["80TTA"]);
    const ttbClaimed = declaredAmount(declarations["80TTB"]);
    if (isSeniorSelf) {
      const allowed = allowedByRegime("80TTB") ? Math.min(ttbClaimed, caps.section80TTB) : 0;
      push("80TTB", ttbClaimed, caps.section80TTB, allowed, !allowedByRegime("80TTB") ? "regime" : allowed < ttbClaimed ? "capped" : "ok");
      push("80TTA", ttaClaimed, 0, 0, "ineligible");
    } else {
      const allowed = allowedByRegime("80TTA") ? Math.min(ttaClaimed, caps.section80TTA) : 0;
      push("80TTA", ttaClaimed, caps.section80TTA, allowed, !allowedByRegime("80TTA") ? "regime" : allowed < ttaClaimed ? "capped" : "ok");
      push("80TTB", ttbClaimed, 0, 0, "ineligible");
    }
  }
}
