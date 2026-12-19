import { describe, expect, test } from "bun:test";

import {
  groupMissingBySection,
  profileFieldLabel,
  type ProfileCompletenessItemDTO,
} from "@/modules/employees/ui/employee-profile-types";
import { lifecycleStageIndex } from "@/modules/employees/ui/EmployeeLifecycleStrip";

describe("profileFieldLabel", () => {
  test("uses the ESS field catalogue for known keys", () => {
    expect(profileFieldLabel("phone")).toBe("Phone");
    expect(profileFieldLabel("dateOfBirth")).toBe("Date of birth");
    expect(profileFieldLabel("emergencyContactPhone")).toBe("Emergency contact phone");
  });

  test("humanises an unknown camelCase key instead of dropping it", () => {
    expect(profileFieldLabel("departmentId")).toBe("Department Id");
    expect(profileFieldLabel("pan")).toBe("Pan");
  });
});

describe("groupMissingBySection", () => {
  const items: ProfileCompletenessItemDTO[] = [
    { key: "skills", label: "Skills", section: "skills" },
    { key: "phone", label: "Phone", section: "personal" },
    { key: "city", label: "City", section: "personal" },
    { key: "departmentId", label: "Department", section: "employment" },
  ];

  test("groups by section in display order and keeps item order inside a group", () => {
    const groups = groupMissingBySection(items);
    expect(groups.map((group) => group.section)).toEqual(["personal", "employment", "skills"]);
    expect(groups[0].items.map((item) => item.key)).toEqual(["phone", "city"]);
  });

  test("returns no groups for an empty list", () => {
    expect(groupMissingBySection([])).toEqual([]);
  });
});

describe("lifecycleStageIndex", () => {
  test("maps the stored employment states onto the strip", () => {
    expect(lifecycleStageIndex({ employmentStatus: "PROBATION", confirmedAt: null })).toBe(1);
    expect(lifecycleStageIndex({ employmentStatus: "ACTIVE", confirmedAt: null })).toBe(2);
    expect(
      lifecycleStageIndex({ employmentStatus: "ACTIVE", confirmedAt: "2026-01-01T00:00:00Z" }),
    ).toBe(3);
    expect(lifecycleStageIndex({ employmentStatus: "NOTICE_PERIOD", confirmedAt: null })).toBe(4);
    expect(lifecycleStageIndex({ employmentStatus: "EXITED", confirmedAt: null })).toBe(5);
  });
});
