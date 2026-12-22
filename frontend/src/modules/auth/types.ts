// Auth module DTOs (split from `@/lib/types` per plan §6 — the `Session`
// section moves here verbatim; `@/lib/types` is not edited in this wave and
// its copies are deleted when the types split lands in W23).

export interface TenantSessionPayload {
  userType: "tenant";
  user: {
    id: string;
    name: string;
    email: string;
    role: string;
    status: string;
    employeeId: string | null;
    mustChangePassword: boolean;
    emailVerified?: boolean;
    /**
     * True once the mail transport accepted a verification email for this
     * user. It records transport acceptance only, not proof of inbox delivery.
     */
    emailVerificationDelivered?: boolean;
  };
  tenant: TenantInfo;
  permissions: string[];
  /** Module keys included in the tenant's plan (absent = hidden in the UI). */
  planModules: string[];
}

export interface PlatformSessionPayload {
  userType: "platform";
  user: { id: string; name: string; email: string; role: string; mustChangePassword: boolean };
}

/** /auth/me carries both authorization domains (tenant + platform cookies). */
export type MePayload =
  | { userType: "none"; tenant: null; platform: null }
  | { userType: "tenant"; tenant: TenantSessionPayload; platform: PlatformSessionPayload | null }
  | { userType: "platform"; tenant: null; platform: PlatformSessionPayload };

export interface TenantInfo {
  id: string;
  name: string;
  slug: string;
  logoText: string | null;
  brandColor: string;
  status: string;
  planName: string;
  planKey: string;
  trialEndsAt: string | null;
  features: Record<string, boolean>;
  maintenance: { enabled: boolean; message: string } | null;
}
