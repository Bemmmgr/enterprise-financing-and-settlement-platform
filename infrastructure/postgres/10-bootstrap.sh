#!/bin/sh
set -eu

# The official entrypoint runs this once, against its temporary local server.
bootstrap() {
    psql -X -w -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" "$@"
}

bootstrap --dbname postgres <<'SQL'
\getenv core_migrate EFSP_CORE_MIGRATE_PASSWORD
\getenv core_app EFSP_CORE_APP_PASSWORD
\getenv funder_migrate FUNDER_SIM_MIGRATE_PASSWORD
\getenv funder_app FUNDER_SIM_APP_PASSWORD

BEGIN;
CREATE ROLE efsp_core_migrate LOGIN PASSWORD :'core_migrate';
CREATE ROLE efsp_core_app     LOGIN PASSWORD :'core_app';
CREATE ROLE funder_sim_migrate LOGIN PASSWORD :'funder_migrate';
CREATE ROLE funder_sim_app     LOGIN PASSWORD :'funder_app';
REVOKE ALL ON DATABASE postgres, template1 FROM PUBLIC;
COMMIT;

CREATE DATABASE efsp_core OWNER efsp_core_migrate;
CREATE DATABASE funder_sim OWNER funder_sim_migrate;
REVOKE ALL ON DATABASE efsp_core, funder_sim FROM PUBLIC;
GRANT CONNECT ON DATABASE efsp_core TO efsp_core_app;
GRANT CONNECT ON DATABASE funder_sim TO funder_sim_app;
SQL

for database in efsp_core funder_sim; do
    bootstrap --dbname "$database" -c 'REVOKE ALL ON SCHEMA public FROM PUBLIC'
done
