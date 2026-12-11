#!/bin/sh
set -eu

topics() {
    /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 "$@"
}

ensure_topic() {
    name=$1
    partitions=$2
    topics --create --if-not-exists --topic "$name" --partitions "$partitions" --replication-factor 1
    description=$(topics --describe --topic "$name")
    printf '%s\n' "$description"
    # Check the summary for this exact name even if --topic matched a pattern.
    printf '%s\n' "$description" | awk -v topic="$name" -v partitions="$partitions" '
        $1 == "Topic:" && $2 == topic {
            p = r = 0
            for (i = 3; i < NF; i++) {
                if ($i == "PartitionCount:") p = $(i+1)
                if ($i == "ReplicationFactor:") r = $(i+1)
            }
            if (p == partitions && r == 1) found = 1
        }
        END { exit !found }
    ' || { printf 'Unexpected partition or replica count for %s\n' "$name" >&2; exit 1; }
}

for base in efsp.payment-instructions.v1 funder.payment-reports.v1; do
    ensure_topic "$base" 3
    ensure_topic "$base.dlt" 1
done
