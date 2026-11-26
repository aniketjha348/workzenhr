import { z } from "zod"

/**
 * One password policy for every place a password is set (signup, reset,
 * invite acceptance, change-password). Prevents weaker rules on one path.
 */
export const passwordSchema = z
  .string()
  .min(8, "Password must be at least 8 characters")
  .max(128, "Password is too long")
  .refine((value) => /[A-Za-z]/.test(value) && /[0-9]/.test(value), "Use at least one letter and one number")
