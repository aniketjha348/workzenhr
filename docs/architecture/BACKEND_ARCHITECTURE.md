# Backend Architecture — Modular Monolith → Microservices

Stack: **Java 25 LTS + Spring Boot 3.5.16** (docs: Boot 3.5.16 Java 25 tak supported;
Boot 4.x abhi nahi liya — breaking changes se bachne ke liye, code likhne se pehle decide hua).

## Shape: ek deployable, andar modules

```
backend/src/main/java/com/workzenhr/
├── WorkzenhrApplication.java
├── common/                 ← shared kernel (sirf contract types: ApiResponse, BusinessException)
├── tenant/                 ← FOUNDATION: tenant resolution + RLS context
├── auth/                   ← FOUNDATION: login/session/identity (audio: sabko chahiye)
├── infrastructure/         ← FOUNDATION: DB/Redis/queue/email/storage adapters
├── worker/                 ← background jobs (daily-ops)
└── <module>/               ← 20 business modules, har ek self-contained
    ├── api/                ← REST controllers (/api/v1/... contract)
    ├── application/        ← service interfaces + DTOs (business logic yahan)
    ├── domain/             ← JPA entities + enums (Prisma models ka roop)
    └── infrastructure/     ← repositories (Spring Data), external clients
```

## Modules (20) — source mapping

| TS module (D:\hrms\src\modules) | Java package | Frontend API prefix |
|---|---|---|
| auth | `auth` (foundation) | `/api/v1/auth/*` |
| employees | `employees` | `/api/v1/tenant/employees, organization, org-chart, ess` |
| payroll | `payroll` | `/api/v1/tenant/payroll/*` (runs, loans, payslips, rules, tax-*) |
| attendance | `attendance` | `/api/v1/tenant/attendance/*` |
| leave | `leave` | `/api/v1/tenant/leave/*` |
| recruitment | `recruitment` | `/api/v1/tenant/recruitment/*`, `/public/careers` |
| approvals | `approvals` | `/api/v1/tenant/approvals/*` |
| assets | `assets` | `/api/v1/tenant/assets/*` |
| billing | `billing` | plans/subscriptions/payments (platform + razorpay) |
| communications | `communications` | announcements, polls, helpdesk |
| documents | `documents` | documents, letters |
| expenses | `expenses` | `/api/v1/tenant/expenses/*` |
| lifecycle | `lifecycle` | onboarding, probation, exits |
| marketing | `marketing` | `/api/v1/public/*` (careers apply, demo, plans) |
| notifications | `notifications` | `/api/v1/tenant/notifications/*` |
| performance | `performance` | goals, reviews, overview |
| platform-admin | `platformadmin` | `/api/v1/platform/*` |
| reports | `reports` | reports, overview, search |
| settings | `settings` | settings, audit-logs, roles |
| tenant-workspace | `tenantworkspace` | workspace/overview aggregation |

## Boundary rules (ArchUnit se enforce)

`backend/src/test/java/com/workzenhr/architecture/ModularArchitectureTest.java` chalti hai har `mvn test` par:

1. **Koi business module dusre business module ko import nahi karega.**
2. Sirf foundation par dependency allowed hai: `common`, `tenant`, `auth`, `infrastructure`.
3. Business logic `application` me, DB access sirf module ke `infrastructure` (repositories) me,
   HTTP mapping sirf `api` me. Domain entities par controller/service annotations nahi.
4. Cross-module kaam jab zaroori ho to method call ki jagah **event/domain contract**
   `common` me define hoga — baad me wahi contract HTTP/event banega jab module service banega.

## Microservice extraction path (baad me, bina rewrite)

1. Module ke `api/application/domain/infrastructure` folders ko naye Spring Boot project me copy karo.
2. `common` + `tenant` + `auth` ke client stubs naye service me copy karo (contract same rahega).
3. Monolith me us module ke controller routes hatao, Caddy `/api/v1/tenant/<module>/*` naye service par point karo.
4. DB: module ke tables alag schema/service DB me move karo (pehle din se hi har entity par `tenant_id` hai).

Isi liye abhi se layers + boundaries rakhi hain — baad me sirf folder uthana hai, logic dobara nahi likhna.

## Naya module jodne ka tareeka

1. `com.workzenhr.<name>` package banao (api/application/domain/infrastructure + package-info).
2. `ModularArchitectureTest.MODULES` me naam jodo.
3. Upar wali table me row jodo. Bas — naya module apne aap boundary rules ke andar aa jayega.
