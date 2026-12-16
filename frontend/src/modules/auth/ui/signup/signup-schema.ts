// Signup wizard shared schema, constants, and types — moved verbatim from
// `SignupPage.tsx` so the entry page and step components share one definition.
import { z } from "zod";
import { SLUG_REGEX } from "@/shared/constants/app-constants";
import type { PlanDTO } from "@/modules/billing/types";

export const STEP_LABELS = ["Plan", "Workspace", "Your account", "Done"];

export const INDUSTRIES = [
  "Technology",
  "Manufacturing",
  "Retail",
  "E-commerce",
  "Financial Services",
  "Healthcare",
  "Education",
  "Other",
];

export const COMPANY_SIZES = [
  { value: "1-10", label: "1 – 10 employees" },
  { value: "11-50", label: "11 – 50 employees" },
  { value: "51-200", label: "51 – 200 employees" },
  { value: "201-1000", label: "201 – 1,000 employees" },
  { value: "1000+", label: "1,000+ employees" },
];

export type SignupPlan = Pick<PlanDTO, "key" | "name" | "priceMonthly" | "isPopular" | "features">;

// Used while the live plan list loads (or if it is unreachable).
export const FALLBACK_PLANS: SignupPlan[] = [
  {
    key: "starter",
    name: "Starter",
    priceMonthly: 0,
    isPopular: false,
    features: ["Up to 10 employees", "Employee management", "Attendance & leave", "Announcements", "Employee self-service"],
  },
  {
    key: "professional",
    name: "Professional",
    priceMonthly: 149,
    isPopular: true,
    features: ["Everything in Starter", "Payroll & payslips", "Recruitment pipeline", "Performance reviews", "Documents & reports"],
  },
  {
    key: "business",
    name: "Business",
    priceMonthly: 249,
    isPopular: false,
    features: ["Everything in Professional", "Custom roles", "Advanced analytics", "Up to 500 employees", "Priority support"],
  },
  {
    key: "enterprise",
    name: "Enterprise",
    priceMonthly: 499,
    isPopular: false,
    features: ["Everything in Business", "Role-based access & audit exports", "Custom domain", "Dedicated success manager", "Unlimited employees"],
  },
];

export const signupSchema = z
  .object({
    orgName: z.string().trim().min(2, "Enter your organization name.").max(80, "Organization name is too long."),
    slug: z
      .string()
      .trim()
      .min(3, "Use at least 3 characters.")
      .max(30, "Keep it under 30 characters.")
      .regex(SLUG_REGEX, "Lowercase letters, numbers and hyphens — start and end with a letter or number."),
    industry: z.string().optional(),
    companySize: z.string().optional(),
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
