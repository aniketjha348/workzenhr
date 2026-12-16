// Chapter VI-A deductions (entry point preserved; split into caps/age/section files).

export type { ChapterVIACaps, ChapterVIADeclarationOptions, ChapterVIALine, ChapterVIALineReason, ChapterVIAResult, TaxRegime } from "./chapter-vi-a-caps";
export { CHAPTER_VIA_CAPS, CHAPTER_VIA_CAPS_META } from "./chapter-vi-a-caps";
export type { AgeBand } from "./chapter-vi-a-age";
export { ageBandFor, ageInYears, isSeniorCitizen, isVerySeniorCitizen, slabsForAgeBand } from "./chapter-vi-a-age";
export { computeChapterVIADeductions } from "./chapter-vi-a-deductions";
