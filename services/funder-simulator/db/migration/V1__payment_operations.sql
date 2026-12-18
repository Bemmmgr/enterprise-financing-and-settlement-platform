CREATE SCHEMA sim;

CREATE TABLE sim.account (
    id uuid PRIMARY KEY,
    name text NOT NULL,
    currency text NOT NULL CHECK (currency = 'EUR')
);

CREATE TABLE sim.payment_operation (
    operation_id text PRIMARY KEY CHECK (operation_id ~ '[^[:space:]]'),
    status text NOT NULL CHECK (status IN ('RECEIVED', 'EXECUTING', 'EXECUTED', 'REJECTED', 'CANCELLED')),
    status_sequence bigint NOT NULL CHECK (status_sequence >= 0),
    request_payload jsonb,
    financing_ref text CHECK (financing_ref ~ '[^[:space:]]'),
    amount numeric CHECK (amount > 0 AND amount < 'Infinity'::numeric AND amount = trunc(amount, 2)),
    currency text CHECK (currency = 'EUR'),
    beneficiary_name text CHECK (beneficiary_name ~ '[^[:space:]]'),
    beneficiary_iban text CHECK (beneficiary_iban ~ '[^[:space:]]'),
    planned_payment_date date,
    execute_by timestamptz,
    remittance_info text,
    started_at timestamptz,
    executed_at timestamptz,
    reason_code text,
    bank_reference text,
    claimed_by text,
    claim_token uuid,
    claim_expires_at timestamptz,
    -- A cancellation can win the race with delivery of the original instruction.
    CONSTRAINT complete_instruction_or_cancellation CHECK (
        num_nonnulls(request_payload, financing_ref, amount, currency, beneficiary_name,
                     beneficiary_iban, planned_payment_date, execute_by, remittance_info) = 9
        OR (status = 'CANCELLED' AND num_nonnulls(request_payload, financing_ref, amount, currency,
            beneficiary_name, beneficiary_iban, planned_payment_date, execute_by, remittance_info) = 0)
    )
);

CREATE TABLE sim.funder_booking (
    id uuid PRIMARY KEY,
    operation_id text NOT NULL UNIQUE REFERENCES sim.payment_operation (operation_id),
    account_id uuid NOT NULL REFERENCES sim.account (id),
    amount numeric NOT NULL CHECK (amount > 0 AND amount < 'Infinity'::numeric AND amount = trunc(amount, 2)),
    currency text NOT NULL CHECK (currency = 'EUR'),
    booked_at timestamptz NOT NULL
);

CREATE TABLE sim.processed_message (
    message_id uuid PRIMARY KEY,
    processed_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE sim.outbox (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    message_id uuid NOT NULL UNIQUE,
    topic text NOT NULL,
    message_key text NOT NULL,
    envelope jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at timestamptz
);

CREATE INDEX ix_outbox_unpublished_id ON sim.outbox (id) WHERE published_at IS NULL;
