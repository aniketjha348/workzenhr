// Pure helpers for the shared audience control (#117): one target list is
// reused by announcements, polls and surveys. Kept free of React so the
// dedupe/merge rules are unit-testable.

import type { AudienceTargetDTO } from "@/modules/communications/types";

export type AudienceTargetType = AudienceTargetDTO["targetType"];

export const AUDIENCE_TARGET_TYPES: { value: AudienceTargetType; label: string }[] = [
  { value: "DEPARTMENT", label: "Department" },
  { value: "LOCATION", label: "Location" },
  { value: "DESIGNATION", label: "Designation" },
];

export function audienceTargetKey(target: AudienceTargetDTO): string {
  return `${target.targetType}:${target.targetId}`;
}

/** Add the target unless already present; returns the same array when it is. */
export function addAudienceTarget(
  current: AudienceTargetDTO[],
  target: AudienceTargetDTO,
): AudienceTargetDTO[] {
  if (!target.targetId) return current;
  if (current.some((item) => audienceTargetKey(item) === audienceTargetKey(target))) return current;
  if (current.length >= 20) return current;
  return [...current, target];
}

export function removeAudienceTarget(
  current: AudienceTargetDTO[],
  target: AudienceTargetDTO,
): AudienceTargetDTO[] {
  return current.filter((item) => audienceTargetKey(item) !== audienceTargetKey(target));
}

/** Human label for one target; falls back to the raw id when the org row is unknown. */
export function describeAudienceTarget(
  target: AudienceTargetDTO,
  names: Partial<Record<AudienceTargetType, Record<string, string>>>,
): string {
  const typeLabel =
    AUDIENCE_TARGET_TYPES.find((type) => type.value === target.targetType)?.label ?? target.targetType;
  const name = names[target.targetType]?.[target.targetId] ?? target.targetId;
  return `${typeLabel}: ${name}`;
}
