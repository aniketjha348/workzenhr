// Password-strength rules shared by the self-service reset page (issue #32).
// Mirrors the backend `PasswordChangeService.assertPasswordStrength` contract:
// at least 8 characters and containing both a letter and a digit. The fourth
// check only feeds the visual meter; it never blocks submission on its own.

export interface PasswordStrengthChecks {
  minLength: boolean;
  hasLetter: boolean;
  hasDigit: boolean;
  longOrSymbol: boolean;
}

export type PasswordStrengthLabel = "Too short" | "Weak" | "Good" | "Strong";

export interface PasswordStrength {
  /** 0-4, one point per satisfied check (drives the meter). */
  score: 0 | 1 | 2 | 3 | 4;
  label: PasswordStrengthLabel;
  checks: PasswordStrengthChecks;
  /** True when the backend strength rule would accept the password. */
  acceptable: boolean;
}

export function evaluatePasswordStrength(password: string): PasswordStrength {
  const value = password ?? "";
  const checks: PasswordStrengthChecks = {
    minLength: value.length >= 8,
    hasLetter: /[A-Za-z]/.test(value),
    hasDigit: /\d/.test(value),
    longOrSymbol: value.length >= 12 || /[^A-Za-z0-9]/.test(value),
  };
  const satisfied = [checks.minLength, checks.hasLetter, checks.hasDigit, checks.longOrSymbol]
    .filter(Boolean).length as PasswordStrength["score"];
  const acceptable = checks.minLength && checks.hasLetter && checks.hasDigit;
  const label: PasswordStrengthLabel = !checks.minLength
    ? "Too short"
    : satisfied <= 2
      ? "Weak"
      : satisfied === 3
        ? "Good"
        : "Strong";
  return { score: satisfied, label, checks, acceptable };
}
