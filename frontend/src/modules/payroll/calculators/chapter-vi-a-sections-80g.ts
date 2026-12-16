// Chapter VI-A remaining simple sections (80E, home-loan interest) and 80G donations (split from chapter-vi-a.ts).

import { declaredAmount, type ChapterVIASectionContext } from "./chapter-vi-a-caps";

export function applySection80EAnd80G(ctx: ChapterVIASectionContext): void {
  const { declarations, caps, options, push, allowedByRegime, lines } = ctx;
  // Remaining sections with a simple per-section ceiling.
  for (const [section, cap] of [
    ["80E", caps.section80E],
    ["HOME_LOAN_INTEREST", caps.section24B],
  ] as const) {
    const claimed = declaredAmount(declarations[section]);
    const allowed = allowedByRegime(section) ? Math.min(claimed, cap) : 0;
    push(section, claimed, cap, allowed, !allowedByRegime(section) ? "regime" : allowed < claimed ? "capped" : "ok");
  }

  // 80G donations: four statutory buckets by percentage × qualifying-limit
  // applicability. Bare "80G" (the only key older profiles carry) is the
  // 50%-with-limit bucket. AGTI = GTI − other Chapter VI-A allowed (80G
  // itself excluded); with-limit buckets count only up to
  // rate × AGTI × bucket percentage. One aggregated "80G" line is emitted.
  {
    const buckets = [
      { key: "80G_100_NOLIMIT", pct: 1, withLimit: false },
      { key: "80G_50_NOLIMIT", pct: 0.5, withLimit: false },
      { key: "80G_100_LIMIT", pct: 1, withLimit: true },
      { key: "80G_50_LIMIT", pct: 0.5, withLimit: true },
      { key: "80G", pct: 0.5, withLimit: true },
    ] as const;
    const claimedTotal = buckets.reduce((sum, b) => sum + declaredAmount(declarations[b.key]), 0);
    if (claimedTotal > 0) {
      const rateRaw = caps.section80GQualifyingLimitRate;
      const qualifyingRate =
        typeof rateRaw === "number" && Number.isFinite(rateRaw) && rateRaw >= 0 && rateRaw <= 1 ? rateRaw : 0.1;
      const non80GAllowed = lines.reduce((sum, l) => sum + l.allowed, 0);
      const gti = options.grossTotalIncomeAnnual;
      const qualifyingLimit =
        typeof gti === "number" && Number.isFinite(gti)
          ? Math.max(0, gti - non80GAllowed) * qualifyingRate
          : Number.POSITIVE_INFINITY;
      let allowed = 0;
      let capTotal = 0;
      for (const b of buckets) {
        const claimed = declaredAmount(declarations[b.key]);
        if (claimed <= 0) continue;
        const ceiling = b.withLimit ? qualifyingLimit * b.pct : claimed * b.pct;
        capTotal += ceiling;
        allowed += Math.min(claimed * b.pct, ceiling);
      }
      if (!allowedByRegime("80G")) allowed = 0;
      push(
        "80G",
        claimedTotal,
        capTotal,
        allowed,
        !allowedByRegime("80G") ? "regime" : allowed < claimedTotal ? "capped" : "ok"
      );
    }
  }
}
