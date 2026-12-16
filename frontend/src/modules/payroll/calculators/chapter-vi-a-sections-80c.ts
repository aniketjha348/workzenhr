// Chapter VI-A sections 80CCD(2) employer NPS, 80C aggregate and 80CCD(1B) (split from chapter-vi-a.ts).

import { declaredAmount, round2, type ChapterVIASectionContext } from "./chapter-vi-a-caps";

export function applySection80C(ctx: ChapterVIASectionContext): void {
  const { declarations, caps, options, push, allowedByRegime } = ctx;
  // 80CCD(2) employer NPS is allowed in BOTH regimes, capped at a percentage
  // of basic+DA by employer category.
  {
    const claimed = declaredAmount(declarations["80CCD2"]);
    const rate = options.isGovernmentEmployee
      ? caps.section80CCD2EmployerRateGovt
      : caps.section80CCD2EmployerRate;
    const cap = round2(Math.max(0, options.basicPlusDAAnnual ?? 0) * rate);
    const allowed = Math.min(claimed, cap);
    push("80CCD2", claimed, cap, allowed, claimed > cap ? "capped" : "ok");
  }

  // 80C + 80CCC + 80CCD(1) share one aggregate ceiling; headroom is consumed
  // in declaration order so the breakdown never exceeds the cap in total.
  {
    let remaining = caps.section80CAggregate;
    for (const section of ["80C", "80CCC", "80CCD1"] as const) {
      const claimed = declaredAmount(declarations[section]);
      if (claimed <= 0) continue;
      const allowed = allowedByRegime(section) ? Math.min(claimed, remaining) : 0;
      remaining = Math.max(0, remaining - allowed);
      push(section, claimed, caps.section80CAggregate, allowed, !allowedByRegime(section) ? "regime" : allowed < claimed ? "capped" : "ok");
    }
  }

  // 80CCD(1B) is over and above the 80C aggregate. Non-duplication: the same
  // contribution declared under both 80CCD1 and 80CCD1B cannot be detected
  // from totals alone — the declaration form is the control.
  {
    const claimed = declaredAmount(declarations["80CCD1B"]);
    const cap = caps.section80CCD1B;
    const allowed = allowedByRegime("80CCD1B") ? Math.min(claimed, cap) : 0;
    push("80CCD1B", claimed, cap, allowed, !allowedByRegime("80CCD1B") ? "regime" : allowed < claimed ? "capped" : "ok");
  }
}
