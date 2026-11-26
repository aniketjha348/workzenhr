# WorkZenHR Docker Infrastructure

This directory contains the production-ready Docker configuration for WorkZenHR multi-tenant HRMS.

## Architecture Overview

```
                      Internet / Browser
                              │
               ┌──────────────┴──────────────┐
               │    Port 80 / 443 (HTTP/S)   │
                              ▼
            ┌───────────────────────────────────┐
            │         Caddy Reverse Proxy       │
            │  - Automatic TLS / Let's Encrypt  │
            │  - Wildcard Subdomains (*.domain) │
            │  - Localhost testing support      │
            └─────────────────┬─────────────────┘
                              │ Port 3000 (Internal)
                              ▼
            ┌───────────────────────────────────┐
            │       WorkZenHR Web App           │
            │  - Next.js Standalone Runner      │
            │  - Multi-tenant Session Resolver  │
            └───────────┬───────────────┬───────┘
                        │               │
       PostgreSQL Port  │               │ Redis Port
       5432             ▼               ▼ 6379
            ┌───────────────┐       ┌───────────────┐
            │ PostgreSQL 16 │       │ Redis Cache   │
            │  Shared DB /  │       │  Sessions &   │
            │  Shared Schema│       │  Rate Limits  │
            └───────────────┘       └───────────────┘
```

## Services Included

1. **`web`**: Next.js 16 standalone application built with multi-stage Docker build on Alpine Linux with Node 20 & Bun.
2. **`postgres`**: PostgreSQL 16 Alpine database with health checks and persistent storage volume.
3. **`redis`**: Redis 7 Alpine for session caching, rate limiting, and pub/sub.
4. **`caddy`**: Caddy 2 reverse proxy with automatic SSL and wildcard subdomain routing (`*.workzenhr.in` and `*.localhost`).

---

## Quickstart Guide

### 1. Prerequisites
- Docker (version 24.0 or newer)
- Docker Compose v2 (`docker compose`)

### 2. Configure Environment Variables
Copy `.env.example` to `.env` in this directory and fill it in:

```bash
cp .env.example .env
# then set at least: POSTGRES_PASSWORD, APP_DB_PASSWORD, SESSION_SECRET
```

Two database roles are required, and `docker compose` refuses to start without
them (see `doc/POSTGRES_RLS.md`):

| role | used by | why |
| --- | --- | --- |
| `POSTGRES_USER` (owner) | `migrate` job, `PLATFORM_DATABASE_URL` | DDL needs the owner; auth and the platform console read tenant rows **before** a tenant context exists, so they must bypass row-level security |
| `APP_DB_USER` (`workzen_app`) | `DATABASE_URL` in `web` + `worker` | a plain login role, so the RLS policies are actually enforced for every workspace query and payroll job |

The app role is created once, on an empty data directory, by
`init/10-rls-app-role.sh`. Pointing both URLs at the same role is the bug this
split fixes: with a single role the RLS migration is decorative (if that role is
the superuser) or login fails for every tenant user (if it is not).

### 3. Build and Run Containers

From the repository root or the `infra/docker/` directory:

```bash
# From infra/docker/
docker compose up -d --build
```

To view logs:
```bash
docker compose logs -f web
```

To stop all services:
```bash
docker compose down
```

---

## Database Migrations

Once PostgreSQL is up and healthy, initialize your database schema and seed data using Prisma:

```bash
# Run migrations inside the web container
docker compose exec web bunx prisma migrate deploy

# (Optional) Seed demo tenant data (Acme, TechNova, Northwind)
docker compose exec web bun run prisma/seed.ts
```

---

## Subdomain & Multi-Tenancy Testing

Caddy is configured to route wildcard subdomains:

- **Local Development**:
  Modern browsers automatically route any `*.localhost` to `127.0.0.1`:
  - `http://localhost:80` (Marketing / Platform Admin)
  - `http://acme.localhost` (Acme HRMS Workspace)
  - `http://technova.localhost` (TechNova HRMS Workspace)

- **Production**:
  Set your DNS provider with an `A` or `CNAME` record pointing `*.workzenhr.in` and `workzenhr.in` to your host's public IP address. Caddy will automatically issue and renew wildcard Let's Encrypt certificates.

---

## Production Security Notes

1. **Secrets Management**: Replace default passwords and `SESSION_SECRET` with strong, randomly generated keys in production.
2. **Database Isolation**: In production, do not expose port `5432` publicly; keep it bound only to the internal Docker network.
3. **Health Checks**: All containers feature built-in health checks for zero-downtime rolling updates.
