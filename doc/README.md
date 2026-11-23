# WorkZenHR Documentation Index

Welcome to the **WorkZenHR** documentation repository. This directory contains complete architectural, engineering, statutory compliance, and operational specifications for the WorkZenHR multi-tenant HRMS and Indian payroll SaaS platform.

---

## Table of Contents

| Specification Document | Area | Summary |
| :--- | :--- | :--- |
| [PRD.md](./PRD.md) | Product | Product Requirements Document, persona definitions, and core HRMS features. |
| [ARCHITECTURE.md](./ARCHITECTURE.md) | Architecture | Next.js 16 modular monolith structure, domain boundaries, and runtime design. |
| [MULTI_TENANCY.md](./MULTI_TENANCY.md) | Multi-Tenancy | Subdomain routing (`<tenant>.workzenhr.in`), shared-schema row-level isolation, and tenant resolution. |
| [ICLOUDEMS_ARCHITECTURE_ANALYSIS.md](./ICLOUDEMS_ARCHITECTURE_ANALYSIS.md) | Architecture Analysis | In-depth multi-tenant analysis of iCloudEMS (domain separation, branding, RBAC, Keycloak/OTP) and WorkZenHR adoption. |
| [DATABASE_DESIGN.md](./DATABASE_DESIGN.md) | Database | Prisma schema (~30 models), relational modeling, index design, and PostgreSQL compatibility. |
| [API_SPECIFICATION.md](./API_SPECIFICATION.md) | API | REST API endpoints under `/api/v1` for auth, tenants, employees, payroll, attendance, and compliance. |
| [COMPLIANCE.md](./COMPLIANCE.md) | Compliance | Indian statutory payroll rules for FY 2026-27 (PF, ESI, PT, TDS, Gratuity, Bonus, and LWF). |
| [SECURITY.md](./SECURITY.md) | Security | Threat model, trust boundaries, RBAC permissions, encrypted secrets, and session management. |
| [UI_DESIGN_SYSTEM.md](./UI_DESIGN_SYSTEM.md) | UI / UX | Design tokens, component primitives, typography, theme rules, and responsive layouts. |
| [IMPLEMENTATION_ROADMAP.md](./IMPLEMENTATION_ROADMAP.md) | Roadmap | Phased implementation plan, delivered scope, and acceptance criteria table. |
| [TASKS.md](./TASKS.md) | Execution Log | Granular development checklist and execution progress tracked against milestones. |

---

## Detailed Document Guides

### 1. Product & Architecture
- **[Product Requirements Document (PRD.md)](./PRD.md)**  
  Covers business goals, target SME personas, modules (Core HR, ESS, Leave, Attendance, Payroll, Performance, Recruitment), and functional requirements.
- **[System Architecture (ARCHITECTURE.md)](./ARCHITECTURE.md)**  
  Describes the modular monolith structure, directory layout, server/client boundaries, caching strategy, and integration layers.
- **[Multi-Tenancy Architecture (MULTI_TENANCY.md)](./MULTI_TENANCY.md)**  
  Details tenant onboarding, subdomain resolution (`subdomain.workzenhr.in`), session context injection, database query scoping via `tenantId`, and data isolation enforcement.
- **[iCloudEMS Architecture Analysis (ICLOUDEMS_ARCHITECTURE_ANALYSIS.md)](./ICLOUDEMS_ARCHITECTURE_ANALYSIS.md)**  
  Deconstructs the multi-tenant architecture of iCloudEMS (apex vs institution subdomains, dynamic institution branding, student/staff RBAC, Keycloak/SMS OTP) and how WorkZenHR adopts these identical patterns for Indian enterprises.

### 2. Data & APIs
- **[Database Design & Schema (DATABASE_DESIGN.md)](./DATABASE_DESIGN.md)**  
  Provides Prisma entity-relationship documentation, tenant scoping keys, indexing strategies, and portable schema configurations for SQLite and PostgreSQL.
- **[API Specification (API_SPECIFICATION.md)](./API_SPECIFICATION.md)**  
  Comprehensive endpoint reference for `/api/v1/*` routes including request/response payloads, authentication mechanisms (`mhr_session` cookies), error responses, and pagination formats.

### 3. Payroll & Statutory Compliance
- **[Indian Statutory Compliance Matrix (COMPLIANCE.md)](./COMPLIANCE.md)**  
  Defines legal limits, wage ceilings, contribution calculation formulas, and state-specific matrices for Provident Fund (PF), Employee State Insurance (ESI), Professional Tax (PT), Tax Deducted at Source (TDS), and Labour Welfare Fund (LWF).

### 4. Security & Access Control
- **[Security Architecture (SECURITY.md)](./SECURITY.md)**  
  Outlines the multi-tenant threat model, role-based access control (RBAC: `PLATFORM_ADMIN`, `SUPER_ADMIN`, `HR_ADMIN`, `PAYROLL_ADMIN`, `MANAGER`, `EMPLOYEE`), session security, CSRF protection, and audit logging.

### 5. UI & Design System
- **[UI Design System (UI_DESIGN_SYSTEM.md)](./UI_DESIGN_SYSTEM.md)**  
  Specifies the visual language, color tokens, typography, Radix/shadcn-based UI components, responsive behavior across mobile and desktop, and accessibility criteria (WCAG 2.1 AA).

### 6. Project Planning & Execution
- **[Implementation Roadmap (IMPLEMENTATION_ROADMAP.md)](./IMPLEMENTATION_ROADMAP.md)**  
  Tracks the 7 implementation phases from foundational tenancy to enterprise production readiness.
- **[Task Execution Checklist (TASKS.md)](./TASKS.md)**  
  Maintains step-by-step task logs, completed implementation details, and verification results across all application features.
