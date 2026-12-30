#!/bin/sh
set -eu

cd "$(dirname "$0")"
# Pass only the role and database on argv. Resolve its password inside postgres.
login() {
    docker compose -p "${COMPOSE_PROJECT_NAME:-efsp}" --env-file .env -f docker-compose.yml exec -T postgres sh -eu -c '
        case "$1" in
            efsp_core_app)     PGPASSWORD=$EFSP_CORE_APP_PASSWORD ;;
            efsp_core_migrate) PGPASSWORD=$EFSP_CORE_MIGRATE_PASSWORD ;;
            funder_sim_app)     PGPASSWORD=$FUNDER_SIM_APP_PASSWORD ;;
            funder_sim_migrate) PGPASSWORD=$FUNDER_SIM_MIGRATE_PASSWORD ;;
            *) exit 2 ;;
        esac
        export PGPASSWORD LC_ALL=C PGOPTIONS="-c default_transaction_read_only=on"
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

check_history() {
    # Never interpolate manifest contents into SQL.
    expected=$(awk -v db="$1" '
        NR == 1 { if ($0 != "database=" db) exit 1; next }
        !/^V[1-9][0-9]*__[A-Za-z0-9_]+[.]sql$/ { exit 1 }
        {
            split(substr($0, 2), parts, "__")
            if (parts[1] + 0 <= previous + 0) exit 1
            previous = parts[1]
            print previous ":" $0
        }
        END { if (NR < 2) exit 1 }
    ' "$2") || fail "Invalid manifest for $1"
    expect_value "${1}_migrate" "$1" "
        SELECT CASE WHEN success AND installed_by = current_user AND checksum IS NOT NULL
                    THEN version || ':' || script ELSE 'INVALID' END
        FROM flyway_meta.flyway_schema_history WHERE type='SQL' ORDER BY installed_rank" "$expected"
    login "${1}_migrate" "$1" <<SQL
SELECT '$3 migration ' || concat_ws('|',version,script,checksum,installed_by,success)
FROM flyway_meta.flyway_schema_history WHERE type='SQL' ORDER BY installed_rank;
SQL
}

check_history efsp_core ../backend/db/migrations.list Core
check_history funder_sim ../services/funder-simulator/db/migrations.list Funder

expect_value efsp_core_migrate efsp_core "
    SELECT count(*) = 23 AND count(DISTINCT schemaname) = 10 AND bool_and(tableowner = current_user)
    FROM pg_tables WHERE schemaname IN ('identity','program','receivables','pricing','financing',
                                         'credit','payment','shared','ledger','operations')" t
expect_value efsp_core_app efsp_core "
    SELECT count(*) = 10 AND bool_and(has_schema_privilege(oid,'USAGE') AND NOT has_schema_privilege(oid,'CREATE'))
    FROM pg_namespace WHERE nspname IN ('identity','program','receivables','pricing','financing',
                                        'credit','payment','shared','ledger','operations')" t
expect_value efsp_core_app efsp_core "
    SELECT NOT has_schema_privilege('flyway_meta','USAGE,CREATE')
       AND has_column_privilege('credit.credit_facility','reserved_total','UPDATE')
       AND has_column_privilege('credit.credit_facility','funded_total','UPDATE')
       AND NOT has_column_privilege('credit.credit_facility','credit_limit','UPDATE')
       AND has_column_privilege('receivables.invoice','status','UPDATE')
       AND NOT has_column_privilege('receivables.invoice','face_value','UPDATE')
       AND NOT has_any_column_privilege('payment.payment_status_report','SELECT')
       AND NOT has_any_column_privilege('shared.processed_message','SELECT')
       AND bool_and(has_table_privilege(t,'SELECT') AND has_table_privilege(t,'INSERT')
                    AND NOT has_any_column_privilege(t,'UPDATE')
                    AND NOT has_table_privilege(t,'DELETE,TRUNCATE'))
    FROM unnest(ARRAY['ledger.posting_group','ledger.posting','operations.audit_entry']) AS tables(t)" t

expect_value efsp_core_app efsp_core "
    SELECT count(*)=5 AND count(DISTINCT organization_id)=5 FROM identity.app_user" t
expect_value efsp_core_app efsp_core "
    SELECT count(*)=2 AND count(DISTINCT supplier_id)=2 FROM program.supplier_enrollment
    WHERE program_id='30000000-0000-4000-8000-000000000001' AND status='ACTIVE'" t
expect_value efsp_core_app efsp_core "
    SELECT EXISTS (SELECT FROM credit.credit_facility
        WHERE program_id='30000000-0000-4000-8000-000000000001' AND credit_limit=5000000)" t
expect_value efsp_core_app efsp_core "
    SELECT EXISTS (SELECT FROM pricing.pricing_version WHERE program_id='30000000-0000-4000-8000-000000000001'
                   AND effective_from=DATE '2026-01-01' AND annual_rate=0.06 AND day_count_basis='ACT/360')" t
printf 'PASS core ownership, migrations, seeds and runtime grants\n'

expect_value funder_sim_migrate funder_sim "
    SELECT count(*) = 5 AND bool_and(tableowner = current_user)
    FROM pg_tables WHERE schemaname = 'sim'" t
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
