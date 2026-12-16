// Chapter VI-A deduction orchestrator: regime rule, caps merge, section order (split from chapter-vi-a.ts).

import { CHAPTER_VIA_CAPS, type ChapterVIACaps, type ChapterVIADeclarationOptions, type ChapterVIALine, type ChapterVIALineReason, type ChapterVIAResult, type ChapterVIASectionContext, round2 } from "./chapter-vi-a-caps";
import { applySection80C } from "./chapter-vi-a-sections-80c";
import { applySection80D } from "./chapter-vi-a-sections-80d";
import { applySection80EAnd80G } from "./chapter-vi-a-sections-80g";
import { applySection80TT } from "./chapter-vi-a-sections-80tt";

/**
 * Caps every declared Chapter VI-A section, applies the regime prohibition
 * (NEW regime: 80CCD2 only) and returns the allowed total with a per-section
 * audit line. Unknown declaration keys are ignored (never silently deducted).
 */
export function computeChapterVIADeductions(
  declarations: Record<string, unknown>,
  options: ChapterVIADeclarationOptions
): ChapterVIAResult {
  // Stored caps are JSON from a versioned rule config: a tenant override may
  // carry only some sections. Merge per field so a missing section keeps its
  // shipped limit instead of becoming `undefined` (Math.min → NaN pay).
  const caps: ChapterVIACaps = { ...CHAPTER_VIA_CAPS, ...(options.caps ?? {}) };
  const isOldRegime = options.regime === "OLD";
  const isSeniorSelf = options.isSeniorSelf === true;
  const lines: ChapterVIALine[] = [];

  const push = (section: string, claimed: number, cap: number, allowed: number, reason: ChapterVIALineReason) => {
    if (claimed <= 0) return;
    lines.push({ section, claimed: round2(claimed), allowed: round2(Math.max(0, allowed)), cap, reason });
  };
  const allowedByRegime = (section: string) => isOldRegime || section === "80CCD2";

  const ctx: ChapterVIASectionContext = { declarations, caps, options, isSeniorSelf, lines, push, allowedByRegime };
  applySection80C(ctx);
  applySection80D(ctx);
  applySection80TT(ctx);
  applySection80EAnd80G(ctx);

  return { allowed: round2(lines.reduce((sum, line) => sum + line.allowed, 0)), lines };
}
