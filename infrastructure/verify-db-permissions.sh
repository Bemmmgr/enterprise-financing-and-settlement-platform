#!/bin/sh
set -eu

cd "$(dirname "$0")"
# Pass only the role and database on argv. Resolve its password inside postgres.
login() {
    docker compose -p efsp --env-file .env -f docker-compose.yml exec -T postgres sh -eu -c '
        case "$1" in
            efsp_core_app)     PGPASSWORD=$EFSP_CORE_APP_PASSWORD ;;
            efsp_core_migrate) PGPASSWORD=$EFSP_CORE_MIGRATE_PASSWORD ;;
            funder_sim_app)     PGPASSWORD=$FUNDER_SIM_APP_PASSWORD ;;
            funder_sim_migrate) PGPASSWORD=$FUNDER_SIM_MIGRATE_PASSWORD ;;
            *) exit 2 ;;
        esac
        export PGPASSWORD LC_ALL=C
        exec psql -X -w -qAt -v ON_ERROR_STOP=1 -v VERBOSITY=verbose \
            -h 127.0.0.1 -U "$1" -d "$2"
    ' sh "$1" "$2"
}

fail() { printf 'FAIL %s\n' "$*" >&2; exit 1; }

expect_value() {
    actual=$(printf '%s\n' "$3" | login "$1" "$2")
    [ "$actual" = "$4" ] || fail "$1 @ $2: expected $4, got $actual"
}

# W-2 destructive probes now run against fresh Testcontainers clusters.
for db in efsp_core funder_sim; do
    for role in "${db}_app" "${db}_migrate"; do
        expect_value "$role" "$db" "SELECT current_user || '@' || current_database()" "$role@$db"
        printf 'PASS login %s @ %s\n' "$role" "$db"
    done
    expect_value "${db}_app" "$db" "
        SELECT NOT has_database_privilege(current_database(), 'CREATE,TEMP')
           AND NOT has_schema_privilege('public', 'CREATE,USAGE')" t
done

expect_value efsp_core_migrate efsp_core "SELECT to_regnamespace('flyway_meta') IS NULL" t
expect_value funder_sim_migrate funder_sim "
    SELECT count(*) = 5 AND bool_and(tableowner = current_user)
    FROM pg_tables WHERE schemaname = 'sim'" t
expect_value funder_sim_migrate funder_sim "
    SELECT string_agg(version || ':' || script, ',' ORDER BY installed_rank)
    FROM flyway_meta.flyway_schema_history
    WHERE type = 'SQL' AND success AND installed_by = current_user AND checksum IS NOT NULL" \
    '1:V1__payment_operations.sql,2:V2__seed_account.sql,3:V3__grant_runtime_access.sql'

login funder_sim_migrate funder_sim <<'SQL'
SELECT 'Funder migration ' || concat_ws('|',version,script,checksum,installed_by,success)
FROM flyway_meta.flyway_schema_history WHERE type='SQL' ORDER BY installed_rank;
SQL

expect_value funder_sim_app funder_sim "
    SELECT has_schema_privilege('sim','USAGE')
       AND NOT has_schema_privilege('sim','CREATE')
       AND NOT has_schema_privilege('flyway_meta','USAGE,CREATE')
       AND has_table_privilege('sim.funder_booking','INSERT')
       AND NOT has_table_privilege('sim.funder_booking','SELECT,UPDATE,DELETE,TRUNCATE')
       AND NOT has_any_column_privilege('sim.funder_booking','UPDATE')
       AND has_column_privilege('sim.payment_operation','status','UPDATE')
       AND NOT has_column_privilege('sim.payment_operation','amount','UPDATE')
       AND has_column_privilege('sim.outbox','published_at','UPDATE')
       AND NOT has_column_privilege('sim.outbox','envelope','UPDATE')
       AND EXISTS (SELECT FROM sim.account WHERE name='Northbank' AND currency='EUR')" t
printf 'PASS simulator ownership, migrations and runtime grants\n'
