# WorkZenHR Infrastructure & Environment Guide

This directory houses the complete infrastructure provisioning and deployment automation for WorkZenHR multi-tenant SaaS platform.

## Infrastructure Directory Layout

```
infra/
├── docker/
│   ├── Dockerfile                  # Multi-stage production build for Next.js standalone (Node/Bun)
│   ├── docker-compose.yml          # Multi-service stack (Next.js Web, PostgreSQL 16, Redis, Caddy Proxy)
│   ├── Caddyfile                   # Wildcard subdomain router & reverse proxy
│   ├── .dockerignore               # Optimized Docker build context exclusions
│   └── README.md                   # Docker quickstart and local developer guide
└── terraform/
    ├── providers.tf                # AWS provider (~> 5.30) & version constraints (>= 1.5.0)
    ├── variables.tf                # Parameterized inputs (networking, DB, compute, domains)
    ├── main.tf                     # VPC (multi-AZ), RDS PostgreSQL 16, ECS Fargate, ALB Wildcard Routing, S3
    ├── outputs.tf                  # Exported resource identifiers and DNS endpoints
    ├── terraform.tfvars.example    # Production configuration variable template
    └── README.md                   # AWS Terraform deployment guide
```

---

## Single Environment Variable Domain Model (`NEXT_PUBLIC_APP_ROOT_DOMAIN`)

WorkZenHR uses **one unified environment variable** for all domain parsing, virtual host classification, and cookie isolation: `NEXT_PUBLIC_APP_ROOT_DOMAIN`.

### How It Works

The application dynamically inspects `NEXT_PUBLIC_APP_ROOT_DOMAIN` at boot:

1. **Local Development Mode**:
   ```bash
   NEXT_PUBLIC_APP_ROOT_DOMAIN="localhost:3000"
   # or "localhost"
   ```
   - **Port extraction**: Automatically recognizes `:3000` port suffix.
   - **Tenant Subdomains**: Generated as `{slug}.localhost:3000` (e.g. `acme.localhost:3000`).
   - **Platform Admin**: `admin.localhost:3000`.
   - **Apex / Marketing**: `localhost:3000`.
   - **Cookie Domain**: Set to `localhost` so modern browsers share cookies across all local subdomains.

2. **Production Deployment Mode**:
   ```bash
   NEXT_PUBLIC_APP_ROOT_DOMAIN="workzenhr.in"
   ```
   - **Tenant Subdomains**: Generated as `{slug}.workzenhr.in` (e.g. `acme.workzenhr.in`).
   - **Platform Admin**: `admin.workzenhr.in`.
   - **Apex / Marketing**: `workzenhr.in` and `www.workzenhr.in`.
   - **Cookie Domain**: Set to `.workzenhr.in` so cookies seamlessly persist across all subdomains.

---

## Summary of Key Environment Variables

| Variable | Dev Value | Prod Value | Purpose |
|---|---|---|---|
| `NEXT_PUBLIC_APP_ROOT_DOMAIN` | `localhost:3000` (or `localhost`) | `workzenhr.in` | **Unified domain variable** for virtual host parsing, tenant subdomains, and cookie scoping. |
| `NEXT_PUBLIC_APP_URL` | `http://localhost:3000` | `https://workzenhr.in` | Canonical public origin of the application. |
| `DATABASE_URL` | SQLite file / local postgres | PostgreSQL connection string | Relational database connection. |
| `REDIS_URL` | `redis://localhost:6379` | ElastiCache / Redis connection | Cache & session acceleration. |
| `SESSION_SECRET` | 32-byte key | Secure 32-byte production key | HMAC session cookie signing. |
| `RAZORPAY_KEY_ID` | `rzp_test_...` | Live Razorpay key | Payment gateway order generation. |
| `RAZORPAY_KEY_SECRET` | Secret test key | Live secret key | Server-side signature validation. |

---

## Quickstart Commands

### Running Locally with Docker Compose
```bash
cd infra/docker
docker compose up -d --build
```

### Deploying to AWS with Terraform
```bash
cd infra/terraform
cp terraform.tfvars.example terraform.tfvars
terraform init
terraform plan
terraform apply
```
