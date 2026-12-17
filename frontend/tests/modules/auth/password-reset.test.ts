import { describe, expect, test } from "bun:test";

import { evaluatePasswordStrength } from "@/modules/auth/services/password-strength";

// Issue #32: the reset form's meter must mirror the backend rule
// (>= 8 chars, at least one letter and one digit) without ever pretending a
// password the API will reject is acceptable.
describe("evaluatePasswordStrength", () => {
  test("empty and short passwords are not acceptable", () => {
    expect(evaluatePasswordStrength("").acceptable).toBe(false);
    expect(evaluatePasswordStrength("").label).toBe("Too short");
    // Classes still count toward the meter even while the length blocks it.
    expect(evaluatePasswordStrength("Ab1!").score).toBe(3);
    expect(evaluatePasswordStrength("Ab1!").label).toBe("Too short");
  });

  test("seven characters stay 'Too short' even with every character class", () => {
    const strength = evaluatePasswordStrength("abc123!");
    expect(strength.checks.minLength).toBe(false);
    expect(strength.acceptable).toBe(false);
    expect(strength.label).toBe("Too short");
  });

  test("eight characters with a letter and a digit pass the backend rule", () => {
    const strength = evaluatePasswordStrength("abcd1234");
    expect(strength.checks).toEqual({
      minLength: true,
      hasLetter: true,
      hasDigit: true,
      longOrSymbol: false,
    });
    expect(strength.score).toBe(3);
    expect(strength.label).toBe("Good");
    expect(strength.acceptable).toBe(true);
  });

  test("letters-only and digits-only passwords are rejected", () => {
    expect(evaluatePasswordStrength("abcdefgh").acceptable).toBe(false);
    expect(evaluatePasswordStrength("12345678").acceptable).toBe(false);
  });

  test("a symbol or 12+ characters adds the fourth point", () => {
    expect(evaluatePasswordStrength("abcdefgh1!").score).toBe(4);
    expect(evaluatePasswordStrength("abcdefgh1!").label).toBe("Strong");
    expect(evaluatePasswordStrength("abcdefghijk1").score).toBe(4);
    expect(evaluatePasswordStrength("abcdefghijk1").label).toBe("Strong");
  });
});
