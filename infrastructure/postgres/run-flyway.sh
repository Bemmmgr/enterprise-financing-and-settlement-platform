#!/bin/sh
set -eu

fail() { printf '%s\n' "$1" >&2; exit 1; }

[ "$#" -gt 0 ] || set -- migrate
[ "$#" -eq 1 ] || fail 'Expected one Flyway command'
case "$1" in
    migrate|validate) ;;
    *) fail 'Only migrate or validate is permitted' ;;
esac

dir=/flyway/project/migrations
[ "$FLYWAY_URL" = jdbc:postgresql://postgres:5432/funder_sim ] &&
    [ "$FLYWAY_USER" = funder_sim_migrate ] &&
    [ -n "$FLYWAY_PASSWORD" ] &&
    [ "$FLYWAY_LOCATIONS" = "filesystem:$dir" ] || fail 'Invalid simulator migration target'

# A missing version on an empty database can otherwise look like a successful run.
for script in V1__payment_operations.sql V2__seed_account.sql V3__grant_runtime_access.sql; do
    [ -f "$dir/$script" ] && [ -s "$dir/$script" ] || fail "Missing or empty migration: $script"
done
count=$(find "$dir" -name '*.sql' | wc -l)
[ "$count" -eq 3 ] || fail 'Unexpected SQL files in the migration directory'

exec /flyway/flyway "$@"
