#!/bin/sh
# ---------------------------------------------------------------------------
# Creates the RLS-enforced runtime role for WorkZenHR.
#
# The postgres image's POSTGRES_USER is a SUPERUSER: it bypasses row-level
# security, so using it for the app means the RLS migration is decorative.
# Runtime traffic therefore uses APP_DB_USER (a plain login role) while
# migrations and the platform plane keep the owner role.
#
#   DATABASE_URL          -> APP_DB_USER   (RLS enforced, tenant plane)
#   PLATFORM_DATABASE_URL -> POSTGRES_USER (superuser: auth + platform console)
#   migrate job           -> POSTGRES_USER (owner: needs DDL)
#
# Runs once, on an empty data directory, from /docker-entrypoint-initdb.d/.
# ---------------------------------------------------------------------------
set -e

APP_USER="${APP_DB_USER:-workzen_app}"
APP_PASSWORD="${APP_DB_PASSWORD:?set APP_DB_PASSWORD in infra/docker/.env}"
OWNER="${POSTGRES_USER:-workzen_user}"
DB="${POSTGRES_DB:-workzen_production}"

echo "==> [WorkZenHR] provisioning RLS runtime role '${APP_USER}' (owner: ${OWNER})"

psql -v ON_ERROR_STOP=1 --username "$OWNER" --dbname "$DB" \
  -v app_user="$APP_USER" -v app_password="$APP_PASSWORD" -v owner="$OWNER" <<'SQL'
-- login role, deliberately NOT superuser and NOT the owner: FORCE ROW LEVEL
-- SECURITY applies to it, which is the whole point.
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'app_user', :'app_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'app_user')
\gexec

SELECT format('ALTER ROLE %I LOGIN PASSWORD %L NOSUPERUSER NOBYPASSRLS', :'app_user', :'app_password')
\gexec

GRANT USAGE ON SCHEMA public TO :"app_user";

-- objects that already exist (fresh volumes have none; re-runs are safe)
SELECT format('GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO %I', :'app_user')
\gexec
SELECT format('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO %I', :'app_user')
\gexec

-- and everything the owner creates later (the migration job runs as the owner)
SELECT format(
  'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO %I',
  :'owner', :'app_user'
)
\gexec
SELECT format(
  'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO %I',
  :'owner', :'app_user'
)
\gexec
SQL

echo "==> [WorkZenHR] '${APP_USER}' ready: RLS applies to it, migrations use '${OWNER}'"
