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
manifest=/flyway/project/migrations.list
case "${MIGRATION_DATABASE:-}" in
    efsp_core|funder_sim) ;;
    *) fail 'Invalid migration database' ;;
esac
[ "${FLYWAY_URL:-}" = "jdbc:postgresql://postgres:5432/$MIGRATION_DATABASE" ] &&
    [ "${FLYWAY_USER:-}" = "${MIGRATION_DATABASE}_migrate" ] &&
    [ -n "${FLYWAY_PASSWORD:-}" ] &&
    [ "${FLYWAY_LOCATIONS:-}" = "filesystem:$dir" ] || fail 'Invalid migration target'

# Treat the manifest as data. Flyway alone cannot detect a missing last version on a new database.
[ -d "$dir" ] && [ ! -L "$dir" ] && [ -f "$manifest" ] && [ ! -L "$manifest" ] ||
    fail 'Missing or invalid migration mount'
{
    IFS= read -r header && [ "$header" = "database=$MIGRATION_DATABASE" ] ||
        fail 'Wrong or missing database in migration manifest'
    previous=0
    while IFS= read -r script || [ -n "$script" ]; do
        printf '%s\n' "$script" | LC_ALL=C grep -Eq '^V[1-9][0-9]*__[A-Za-z0-9_]+\.sql$' ||
            fail 'Invalid migration filename'
        version=${script%%__*}
        version=${version#V}
        [ "$version" -gt "$previous" ] || fail 'Duplicate or unordered migration version'
        previous=$version
        [ ! -L "$dir/$script" ] && [ -f "$dir/$script" ] && [ -s "$dir/$script" ] &&
            grep -q '[^[:space:]]' "$dir/$script" || fail "Missing or empty migration: $script"
    done
    [ "$previous" -gt 0 ] || fail 'Empty migration manifest'
} < "$manifest"

# Do not let Flyway discover a second set of inputs via hidden files, links or subdirectories.
for path in "$dir"/* "$dir"/.[!.]* "$dir"/..?*; do
    [ ! -L "$path" ] || fail 'Unexpected migration symlink'
    [ -e "$path" ] || continue
    case "${path##*/}" in V*.sql) ;; *) fail 'Unexpected migration directory entry' ;; esac
    [ -f "$path" ] && grep -Fxq -e "${path##*/}" "$manifest" ||
        fail 'Unexpected file or directory in the migration directory'
done

exec /flyway/flyway "$@"
