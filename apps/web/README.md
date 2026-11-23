# WorkZen Applications (`apps/`)

This directory organizes the website and frontend applications powering **WorkZenHR**, an enterprise-grade multi-tenant HRMS SaaS platform tailored for Indian and global enterprises.

---

## 🏛️ Application Architecture Overview

WorkZenHR leverages a unified, high-performance Next.js 16 (App Router + Turbopack) architecture supporting multi-surface tenant isolation, dynamic subdomains, and role-based views.

The workspace is structured into dedicated modular application definitions:

| Application Module | Surface / Domain | Description | Key Components |
|---|---|---|---|
| **[web](file:///D:/devops/workzen/apps/web/README.md)** | `*` (Unified App) | Core Next.js application shell, hash router, unified API client, and layout runtime | `src/app/`, `src/components/hrms/app-root.tsx` |
| **[marketing](file:///D:/devops/workzen/apps/marketing/README.md)** | `www.workzenhr.in` | Public marketing website, product tours, pricing calculator, JSON-LD SEO, and workspace finder | `src/components/hrms/landing.tsx`, `src/lib/marketing-content.ts` |
| **[tenant-workspace](file:///D:/devops/workzen/apps/tenant-workspace/README.md)** | `{slug}.workzenhr.in` | Enterprise Tenant HRMS portal: Core HR, Indian Payroll (EPF/ESI/PT/TDS), Attendance, Leave, Recruitment | `src/components/hrms/tenant-*.tsx` |
| **[platform-admin](file:///D:/devops/workzen/apps/platform-admin/README.md)** | `admin.workzenhr.in` | Super-admin control plane: Tenant provisioning, subscription tiers, Razorpay billing, and audit logs | `src/components/hrms/platform-*.tsx` |

---

## 🌐 Virtual-Host & Subdomain Model

WorkZen operates both in modern wildcard subdomain environments and local single-origin development through host classification (`src/lib/host.ts`):

- **Marketing Website & Public Auth**: `www.workzenhr.in` or `localhost:3000` (root `/`)
- **Tenant HRMS Workspace**: `https://{tenant-slug}.workzenhr.in` (e.g., `acme.workzenhr.in`)
- **Platform Administration**: `https://admin.workzenhr.in`
- **Hash-routing fallback**: `#/www.workzenhr.in`, `#/{slug}.workzenhr.in`, `#/admin.workzenhr.in` for environments without wildcard DNS setup.

---

## 📁 Source Code Mapping

All application modules link directly to source code maintained in the repository:
- **`src/app/`**: Next.js App Router entry points, layout, globals.css, and REST APIs.
- **`src/components/hrms/`**: Surface implementations (Landing, Auth, Tenant Portal, Admin Portal).
- **`src/components/ui/`**: Radix UI + Tailwind CSS design system components.
- **`src/lib/`**: Business logic, RBAC, Indian Payroll Engine, and database clients.
- **`public/`**: Logos, brand assets, icons, and static documents.

---

## 🚀 Quick Commands

Run all applications locally:
```bash
bun run dev      # Start dev server on http://localhost:3000
bun run build    # Build production Next.js standalone package
bun run lint     # Lint check all application components
```
