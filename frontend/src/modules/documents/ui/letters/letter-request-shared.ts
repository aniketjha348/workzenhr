import type { LetterRequestDTO } from "@/modules/documents/types";

export const EMPTY_LETTER_ROWS: LetterRequestDTO[] = [];
export const letterRequestRowKey = (r: LetterRequestDTO) => r.id;

export type LetterAction = "approve" | "reject" | "issue";
