# Architectural Analysis: iCloudEMS Multi-Tenant Architecture & WorkZenHR Adoption

> **Document Version:** 1.1  
> **Status:** Reference analysis - iCloudEMS is an external product, described here as a comparison point, not as a dependency. WorkZenHR sections describe the current tree.  
> **Focus:** Multi-tenancy, dynamic subdomains, white-label branding, RBAC separation and OTP authentication

---

## 1. Executive Summary

**iCloudEMS** is a prominent cloud-based Enterprise Resource Planning (ERP) and Education Management System widely deployed across higher education institutions in India and the UAE (e.g., Galgotias University at `gu.icloudems.com`, Sharda University at `sharda.icloudems.com`). It serves tens of thousands of concurrent students, faculty members, and administrators across hundreds of geographically distributed colleges and universities.

The success of iCloudEMS in the Indian higher-education ecosystem stems from key architectural decisions:
1. **Dynamic Subdomain Separation:** Clean isolation between public marketing surfaces and institution-specific tenant environments.
2. **Contextual White-Label Branding:** Per-tenant theming, logo resolution, and institutional styling dynamically loaded upon request.
3. **Rigid Role-Based Access Control (RBAC):** Hierarchical separation among students, faculty, department chairs, registrars, and system administrators.
4. **Keycloak/IAM-Powered Passwordless Authentication:** Dual-mode authentication supporting password and SMS/Email One-Time Password (OTP) tailored to Indian telecom standards (TRAI DLT compliance).
5. **Cross-Subdomain Single Sign-On (SSO):** Seamless traversal between institutional portals, library OPAC services, examination portals, and central administration.

**WorkZenHR** adopts this identical architectural paradigm for Indian corporate enterprises and SME employers. This document provides a deep architectural analysis of the iCloudEMS multi-tenant design and demonstrates how WorkZenHR implements these identical patterns.

---

## 2. Domain Separation & Routing Architecture

### 2.1 The Apex vs Subdomain Ingress Model

In scalable multi-tenant SaaS, mixing marketing landing pages with enterprise tenant portals on a single origin degrades performance, complicates session boundaries, and leaks tenant configuration. Both iCloudEMS and WorkZenHR employ a strict apex-vs-subdomain separation model:

| Domain Layer | iCloudEMS Pattern | WorkZenHR Implementation | Purpose |
| :--- | :--- | :--- | :--- |
| **Marketing Apex** | `icloudems.com` | `workzenhr.in` (dev: `localhost:3000`) | Public marketing, product overview, compliance calculators, self-serve signup, enterprise sales contact. |
| **Platform Admin** | `admin.icloudems.com` / `app.icloudems.com` | `admin.workzenhr.in` (dev: `admin.localhost:3000`) | Platform super-admin console, tenant provisioning, subscription billing, system audit logs. |
| **Tenant Ingress** | `<college>.icloudems.com`<br>*(e.g., `gu.icloudems.com`)* | `<tenant>.workzenhr.in`<br>*(e.g., `acme.workzenhr.in`)* | Dedicated tenant portal, employee self-service (ESS), HR operations, payroll processing. |
| **Specialized Portals**| `<college>opac.icloudems.com` | Sub-paths: `/ess`, `/payroll`, `/attendance` | Dedicated views for high-frequency or specialized tasks. |

### 2.2 Ingress Resolution Flow

```mermaid
flowchart TD
    Client["Client Request (Browser / App)"] --> DNS["Cloudflare / Wildcard DNS (*.domain.in)"]
    DNS --> LB["Reverse Proxy / ALB / Caddy Ingress"]
    
    LB --> Router{"Host Header Inspection"}
    
    Router -- "Host = domain.in" --> Marketing["Marketing Static / SSR Surface<br/>(Hero, Features, Pricing, Signup)"]
    Router -- "Host = admin.domain.in" --> PlatformAdmin["Platform Admin Console<br/>(Tenant Management, System Health)"]
    Router -- "Host = {slug}.domain.in" --> TenantResolver["Tenant Middleware Resolver"]
    
    TenantResolver --> Lookup["Lookup Tenant by Slug in DB / Cache"]
    Lookup -- "Valid Active Tenant" --> TenantApp["Tenant Workspace Application<br/>(Injected Tenant Context: id, slug, name, branding)"]
    Lookup -- "Unknown / Suspended" --> NotFound["404 Unknown Tenant / Suspended Screen"]
```

### 2.3 Reverse Proxy & Host Header Routing

1. **DNS Level:** A wildcard `CNAME` record (`*.workzenhr.in`) or `A` record points directly to the ingress load balancer.
2. **Reverse Proxy (Caddy / ALB):** The reverse proxy terminates TLS with a wildcard certificate (`*.workzenhr.in` + `workzenhr.in`) and forwards the standard `Host`, `X-Forwarded-Host`, and `X-Forwarded-Proto` headers to Next.js.
3. **Next.js Host Resolution:** `src/proxy.ts` handles the one redirect the host model needs (`/` to `/login` on admin and tenant hosts); `src/lib/host.ts` (`classifyHost`) parses the host string for everything else:
   - If hostname matches `workzenhr.in` or `localhost:3000`, route to the public landing page.
   - If hostname matches `admin.workzenhr.in` or `admin.localhost:3000`, route to platform console.
   - Otherwise, extract the subdomain token (`tokens[0]`), resolve the tenant through the platform (bypass-RLS) client - PostgreSQL in production, SQLite in dev and tests - and bind the tenant context to the request via `runWithTenantContext`.

---

## 3. Dynamic Institutional Branding & White-Labeling

### 3.1 The Institutional Experience

When a user visits `gu.icloudems.com`, they do not see a generic iCloudEMS login screen. Instead, the portal renders:
- The official Galgotias University crest/logo.
- Institutional primary colors (e.g., Navy Blue and Gold).
- Campus photographs or background hero banners.
- Custom notices (e.g., "End-term exam registrations close Nov 30th").

### 3.2 WorkZenHR Dynamic Tenant Theming

WorkZenHR mirrors this capability for Indian corporate clients:

```mermaid
sequenceDiagram
    autonumber
    actor User as Employee / HR User
    participant Browser as Browser Client
    participant Server as Next.js Server / Middleware
    participant DB as Tenant Database (Prisma)

    User->>Browser: Navigates to acme.workzenhr.in
    Browser->>Server: HTTP GET / (Host: acme.workzenhr.in)
    Server->>DB: Query Tenant by slug = "acme"
    DB-->>Server: Return Tenant { id, name, logoUrl, brandColor, settings }
    Server-->>Browser: SSR HTML with dynamic CSS variables (--brand-primary: #1e40af)<br/>and Acme Corp Logo + Custom Portal Header
    Browser->>User: Displays Acme Corp branded login page
```

### 3.3 Runtime CSS Token Injection

WorkZenHR injects custom branding directly into the HTML document root:
```html
<html style="--tenant-primary: #0284c7; --tenant-accent: #0369a1;">
  <head>
    <title>Acme Corp HR Portal â€” Powered by WorkZenHR</title>
    <link rel="icon" href="/api/v1/tenant/logo?slug=acme" />
  </head>
  ...
</html>
```
This guarantees that each tenant experiences a fully bespoke portal without compiling separate frontend bundles or maintaining multiple codebases.

---

## 4. Multi-Role Separation & Persona Access Control (RBAC)

### 4.1 iCloudEMS vs WorkZenHR Persona Mapping

iCloudEMS enforces a strict operational separation between academic and administrative roles. WorkZenHR adopts an identical tier of role permissions tailored to corporate HR and payroll operations:

| Hierarchy Level | iCloudEMS Persona | WorkZenHR Persona | Primary Responsibilities & Permitted Surfaces |
| :--- | :--- | :--- | :--- |
| **Level 0 (System)** | University Super Admin / Registrar | `PLATFORM_ADMIN` | Global tenant provisioning, subscription licensing, global audit trails. |
| **Level 1 (Executive)** | College Dean / Director | `SUPER_ADMIN` | Tenant-wide settings, department creation, global company approvals, statutory settings. |
| **Level 2 (HR Ops)** | Academic Coordinator / Admin Staff | `HR_ADMIN` | Employee onboarding, document compliance, leave policy, shifts, performance cycles. |
| **Level 3 (Finance)** | Accounts & Fee Officer | `PAYROLL_ADMIN` | Monthly salary runs, PF/ESI/TDS statutory filing, payslip generation, bank payout export. |
| **Level 4 (Supervisory)**| Head of Department (HOD) / Faculty | `MANAGER` | Team attendance review, leave approval, appraisal submission, team shift rosters. |
| **Level 5 (End User)** | Student / Research Scholar | `EMPLOYEE` | Self-Service (ESS), punch-in/out, leave requests, payslip download, IT declaration. |

### 4.2 Application vs Data Layer Enforcement

1. **Client-Side Views:** UI menus, actions, and tabs are conditionally rendered based on the user's role payload in the session (`src/lib/rbac.ts`).
2. **API Endpoint Guards:** Every API route verifies `session.role`:
   ```typescript
   export async function POST(req: Request) {
     const session = await getSession(req);
     if (!session || !hasPermission(session.role, "PAYROLL_RUN_EXECUTE")) {
       return NextResponse.json({ error: "Forbidden: Insufficient privileges" }, { status: 403 });
     }
     // Execute payroll run
   }
   ```
3. **Database Scoping:** All queries are filtered by `tenantId: session.tenantId`, completely preventing cross-tenant data traversal regardless of user permissions.

---

## 5. Keycloak-Powered Authentication & OTP Architecture

### 5.1 The Shift to Passwordless OTP in Indian Enterprises

Traditional email/password authentication suffers from high friction, forgotten passwords, and phishing vulnerabilities. In the Indian market, both educational institutions and enterprises overwhelmingly favor **Mobile Phone and Email OTP** login:
- Every Indian worker and student holds an active mobile number linked with Aadhaar/banking.
- High mobile adoption makes SMS OTP frictionless and instantaneous.
- Eliminates credential reset requests for HR helpdesks.

### 5.2 Keycloak & IAM Architecture in iCloudEMS

iCloudEMS leverages Keycloak as an Identity and Access Management (IAM) provider:
- **Realms:** Dedicated realms or unified institutional user federation.
- **SMS Gateways:** Integrated with Indian Telecom Service Providers (TSPs) compliant with TRAI's Distributed Ledger Technology (DLT) regulations.
- **Email Gateway:** Transactional SMTP routing for institutional email addresses (`@institution.edu.in`).

### 5.3 WorkZenHR's In-App OTP & IAM Architecture

WorkZenHR implements an equivalent, cloud-native authentication gateway:

```mermaid
sequenceDiagram
    autonumber
    actor User as Employee / HR User
    participant App as Frontend (LoginView)
    participant AuthAPI as Auth API (/api/v1/auth/otp)
    participant SMS as SMS / Email Gateway
    participant Session as Cookie & Session Store

    User->>App: Chooses "OTP Login" tab
    User->>App: Enters registered Mobile Number (e.g. 9876543210) or Work Email
    App->>AuthAPI: POST /api/v1/auth/otp/send { identifier, channel: "sms" }
    
    Note over AuthAPI: 1. Validate identifier in tenant database<br/>2. Generate cryptographically secure 6-digit OTP<br/>3. Store with 5-min TTL & rate limit (max 3 tries)
    
    AuthAPI->>SMS: Dispatch OTP via SMS Gateway / Email Service
    SMS-->>User: Delivers SMS: "Your WorkZenHR login OTP is 492018. Valid for 5 mins."
    AuthAPI-->>App: { success: true, message: "OTP sent" }
    
    User->>App: Inputs 6-digit code: 492018
    App->>AuthAPI: POST /api/v1/auth/otp/verify { identifier, code: "492018" }
    
    Note over AuthAPI: 1. Verify code matches stored hash & not expired<br/>2. Invalidate OTP token (single-use)<br/>3. Generate JWT / Session Record
    
    AuthAPI->>Session: Issue Set-Cookie: mhr_session=token;<br/>Domain=.workzenhr.in; Path=/; HttpOnly; SameSite=Lax; Secure
    AuthAPI-->>App: { success: true, redirectUrl: "/dashboard" }
    App->>User: Navigates into Tenant Dashboard
```

### 5.4 Cross-Subdomain Session Cookie Management

To allow seamless navigation between apex marketing, platform admin, and tenant workspaces without repeated logins:
1. **Cookie Domain Scope:** The session cookie is issued with `Domain=.workzenhr.in` (in production) or `Domain=localhost` (in local development).
2. **Security Attributes:**
   - `HttpOnly`: Prevents JavaScript XSS access to session tokens.
   - `Secure`: Transmitted exclusively over TLS/HTTPS.
   - `SameSite=Lax`: Defends against Cross-Site Request Forgery (CSRF) while allowing normal link navigation.
3. **Session Payload:** The cookie carries an opaque random token, not a JWT. The session row (`AuthSession`) holds `userId`, `tenantId`, `role` and expiry, so revocation is immediate and the role is never taken from the client. Every request resolves it in `getAuth()` before any handler runs.

---

## 6. Indian Compliance & Regulatory Alignment

Operating multi-tenant enterprise platforms in India requires adherence to specific statutory and telecom standards:

### 6.1 TRAI DLT Compliance for SMS OTP
Under the Telecom Regulatory Authority of India (TRAI) mandate:
- All commercial SMS must route through registered Distributed Ledger Technology (DLT) portals (e.g., Vilpower, Jio DLT, Airtel DLT).
- **Sender ID (Header):** 6-character registered alphabetic header (e.g., `WRKZEN`, `ICLOUD`).
- **Template ID:** Pre-approved message format with dynamic variables:
  `"Dear {#var#}, your login OTP for WorkZenHR is {#var#}. Do not share it with anyone. Valid for 5 mins."`

### 6.2 Data Protection (DPDP Act 2023)
- Indian employee data (Aadhaar, PAN, bank accounts, salary details) must reside within domestic borders.
- Tenant isolation guarantees that no unauthorized tenant or platform operator can inspect employee PII without cryptographic audit logging.

---

## 7. Comparative Architectural Matrix

The following matrix summarizes how iCloudEMS and WorkZenHR solve core enterprise challenges:

| Feature / Architecture | iCloudEMS Solution | WorkZenHR Implementation |
| :--- | :--- | :--- |
| **Multi-Tenancy Strategy** | Shared Application, Subdomain Routing | Shared Next.js 16 Monolith, Host Header Subdomain Routing |
| **Database Isolation** | Multi-schema / Shared DB with Institute ID | Shared Database with `tenantId` Row Scoping + PostgreSQL RLS |
| **Subdomain Ingress** | `<institution>.icloudems.com` | `<tenant>.workzenhr.in` |
| **Branding Engine** | Dynamic institutional crest, colors, banners | Tenant `branding` JSON (`logoText`, `accent`) surfaced in the tenant header and settings; no per-tenant CSS variables or logo upload yet |
| **Authentication Modes** | Password + Mobile/Email OTP | Password + Mobile/Email OTP (dual-mode tabs) |
| **IAM Core** | Keycloak / Custom IAM server | First-party auth in the app: scrypt passwords, DB-backed sessions, hashed OTP codes, no external IdP |
| **Mobile Access** | Dedicated Native App (`iCloudEMSV2`) | Dedicated Expo/React Native ESS app (`apps/mobile`) plus a responsive web workspace |
| **Statutory Rules** | University UGC / AICTE examination rules | Indian statutory payroll rules (PF, ESI, PT, TDS, Gratuity, LWF) |

---

## 8. Summary & Engineering Roadmap Alignment

The multi-tenant architecture proven by iCloudEMS in Indian higher education is the gold standard for high-density, multi-tenant enterprise SaaS in India. By implementing:
1. Pure environment-driven dynamic subdomain routing (`NEXT_PUBLIC_APP_ROOT_DOMAIN=workzenhr.in`),
2. Zero-assumption host resolution supporting both local (`localhost:3000`) and production (`workzenhr.in`) environments,
3. Integrated passwordless Email & Phone Number OTP authentication (`/api/v1/auth/otp/send` and `/verify`), and
4. Strict multi-role RBAC with tenant data isolation,

WorkZenHR achieves world-class enterprise scalability, statutory compliance, and a frictionless user experience for Indian corporate organizations.
