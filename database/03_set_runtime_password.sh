#!/usr/bin/env bash
set -euo pipefail

# Invoked by Docker on first initialization, or manually after migration 02.
# Pass the password through the environment, never through process arguments.
: "${ASCAT_DB_PASSWORD:?Set ASCAT_DB_PASSWORD for the ascat_app database login}"
psql -X -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv app_password ASCAT_DB_PASSWORD
SELECT format('ALTER ROLE ascat_app PASSWORD %L', :'app_password')
\gexec
SQL
