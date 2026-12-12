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

# A rejected statement closes this session with an open transaction. PostgreSQL
# rolls it back. An unexpectedly permitted statement is explicitly rolled back.
expect_denied() {
    if result=$(printf 'BEGIN;\n%s;\nROLLBACK;\n' "$3" | login "$1" "$2" 2>&1); then
        fail "$1 @ $2: allowed $3"
    fi
    printf '%s\n' "$result" | grep -Eq '^ERROR: +42501:' || fail "$1 @ $2: $result"
    printf 'PASS %s @ %s: 42501 for %s\n' "$1" "$2" "$3"
}

deny_connection() {
    if result=$(printf 'SELECT 1;\n' | login "$1" "$2" 2>&1); then
        fail "$1 could connect to $2"
    fi
    printf '%s\n' "$result" | grep -F "permission denied for database \"$2\"" >/dev/null ||
        fail "$1 @ $2: unexpected connection error: $result"
    printf 'PASS %s: CONNECT denied on %s\n' "$1" "$2"
}

probe=
cleanup() {
    if [ -n "$probe" ]; then
        printf 'DROP SCHEMA "%s" CASCADE;\n' "$probe" | login "$migrate" "$db" || return 1
        probe=
    fi
}
trap 'cleanup || exit 1' EXIT
trap 'exit 1' HUP INT TERM

for db in efsp_core funder_sim; do
    case "$db" in
        efsp_core) other=funder_sim ;;
        funder_sim) other=efsp_core ;;
    esac
    app=${db}_app
    migrate=${db}_migrate
    for role in "$app" "$migrate"; do
        expect_value "$role" "$db" 'SELECT current_user, current_database(), 1' "$role|$db|1"
        deny_connection "$role" "$other"
    done

    expect_value "$app" "$db" "SELECT
        has_database_privilege(current_database(),'CONNECT'),
        has_database_privilege(current_database(),'CREATE'),
        has_database_privilege(current_database(),'TEMP'),
        has_schema_privilege('public','CREATE'),
        has_schema_privilege('public','USAGE'),
        has_database_privilege('$other','CONNECT'),
        has_database_privilege('postgres','CONNECT'),
        has_database_privilege('template1','CONNECT')" 't|f|f|f|f|f|f|f'
    expect_value "$app" "$db" "SELECT NOT (rolsuper OR rolcreatedb OR rolcreaterole OR
        rolreplication OR rolbypassrls), NOT EXISTS
        (SELECT FROM pg_auth_members WHERE member = r.oid)
        FROM pg_roles r WHERE rolname = current_user" 't|t'
    printf 'PASS %s @ %s: identity, database/schema ACLs, role flags and memberships\n' "$app" "$db"

    name=$(printf "SELECT 'w02_' || replace(gen_random_uuid()::text, '-', '')\n" | login "$migrate" "$db")
    expect_denied "$app" "$db" "CREATE SCHEMA $name"
    expect_denied "$app" "$db" "CREATE TABLE public.$name(i integer)"
    expect_denied "$app" "$db" "CREATE TEMP TABLE $name(i integer)"
    expect_value "$migrate" "$db" "BEGIN;
        CREATE SCHEMA $name;
        CREATE TABLE $name.sample(i integer);
        SELECT relowner::regrole FROM pg_class WHERE oid = '$name.sample'::regclass;
        ROLLBACK;" "$migrate"
    printf 'PASS %s @ %s: owns the new table, probe transaction rolled back\n' "$migrate" "$db"

    # A committed probe lets a separate, authenticated app session test table ACLs.
    login "$migrate" "$db" <<SQL
BEGIN;
CREATE SCHEMA $name;
CREATE TABLE $name.sample(i integer);
GRANT USAGE ON SCHEMA $name TO $app;
COMMIT;
SQL
    probe=$name
    expect_value "$app" "$db" "SELECT has_schema_privilege('$name','USAGE')" t
    expect_denied "$app" "$db" "SELECT * FROM $name.sample"
    expect_denied "$app" "$db" "INSERT INTO $name.sample VALUES (1)"
    expect_denied "$app" "$db" "UPDATE $name.sample SET i = 2"
    expect_denied "$app" "$db" "DELETE FROM $name.sample"
    cleanup
done
