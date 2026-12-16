import {
  Award, FileSignature, FileText, IdCard, ScrollText,
} from "lucide-react";
import { DOCUMENT_CATEGORIES } from "@/shared/constants/app-constants";
import { statusLabel } from "@/shared/utils/format";

export const CATEGORY_ICONS: Record<string, typeof FileText> = {
  OFFER_LETTER: FileText,
  CONTRACT: FileSignature,
  CERTIFICATE: Award,
  POLICY: ScrollText,
  ID_PROOF: IdCard,
  OTHER: FileText,
};

export const VISIBILITY_OPTIONS = [
  { value: "ALL", label: "Everyone" },
  { value: "HR", label: "HR" },
  { value: "PAYROLL", label: "Payroll" },
  { value: "MANAGERS", label: "Managers" },
];

export const CATEGORY_OPTIONS = DOCUMENT_CATEGORIES.map((c) => ({ value: c, label: statusLabel(c) }));

export const PAGE_SIZE = 24;

export function fmtBytes(bytes: number): string {
  if (!bytes) return "0 B";
  const units = ["B", "KB", "MB", "GB"];
  const i = Math.min(units.length - 1, Math.floor(Math.log(bytes) / Math.log(1024)));
  return `${(bytes / 1024 ** i).toFixed(i === 0 ? 0 : 1)} ${units[i]}`;
}
