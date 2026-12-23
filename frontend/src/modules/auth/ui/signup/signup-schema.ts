// Signup wizard shared schema, constants, and types.
//
// Deferred-decision pattern (issue #107): signup asks only for what it needs
// to provision a workspace (name, slug, owner account). Plan, industry and
// company size are answered later, inside the product (Billing / Settings),
// so nobody makes a buying decision before seeing the product work.
import { z } from "zod";
import { SLUG_REGEX } from "@/shared/constants/app-constants";

export const STEP_LABELS = ["Workspace", "Team size", "Your account", "Done"];

/**
 * Every self-serve signup starts on the free plan. Paid plans need a verified
 * payment / sales walkthrough and cannot be provisioned from this form; the
 * owner upgrades later under Billing. The backend still requires a plan key.
 */
export const SELF_SERVE_PLAN_KEY = "starter";

export const signupSchema = z
  .object({
    orgName: z.string().trim().min(2, "Enter your organization name.").max(80, "Organization name is too long."),
    slug: z
      .string()
      .trim()
      .min(3, "Use at least 3 characters.")
      .max(30, "Keep it under 30 characters.")
      .regex(SLUG_REGEX, "Lowercase letters, numbers and hyphens — start and end with a letter or number."),
    name: z.string().trim().min(2, "Enter your full name.").max(80, "Name is too long."),
    email: z.email("Enter a valid work email address."),
    password: z
      .string()
      .min(8, "Use at least 8 characters.")
      .regex(/[A-Za-z]/, "Include at least one letter.")
      .regex(/\d/, "Include at least one number."),
    confirm: z.string().min(1, "Confirm your password."),
  })
  .refine((data) => data.password === data.confirm, { path: ["confirm"], message: "Passwords do not match." });
export type SignupValues = z.infer<typeof signupSchema>;

export type SlugCheck =
  | { state: "idle" }
  | { state: "checking" }
  | { state: "available" }
  | { state: "unavailable"; message: string }
  // The availability probe itself failed (network/5xx). Distinct from "idle"
  // so the step can say so instead of silently blocking Continue.
  | { state: "failed" };

export interface ValidationIssue {
  path: string;
  message: string;
}
