CREATE SCHEMA ledger;
CREATE SCHEMA operations;

CREATE TABLE ledger.posting_group (
    id uuid PRIMARY KEY,
    source_key text NOT NULL CONSTRAINT ck_group_key CHECK (source_key ~ '[^[:space:]]'),
    source_type text NOT NULL CONSTRAINT ck_group_type CHECK (source_type ~ '[^[:space:]]'),
    posting_date date NOT NULL,
    recorded_at timestamptz NOT NULL,
    CONSTRAINT uq_group_source UNIQUE (source_key)
);

CREATE TABLE ledger.posting (
    id uuid PRIMARY KEY,
    posting_group_id uuid NOT NULL,
    program_id uuid NOT NULL,
    financing_id uuid,
    bank_transaction_id uuid,
    account text NOT NULL,
    direction text NOT NULL CONSTRAINT ck_posting_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    amount numeric NOT NULL,
    currency text NOT NULL CONSTRAINT ck_posting_currency CHECK (currency = 'EUR'),
    CONSTRAINT fk_posting_group FOREIGN KEY (posting_group_id) REFERENCES ledger.posting_group (id),
    CONSTRAINT ck_posting_account CHECK (
        account IN ('PURCHASED_RECEIVABLES', 'CASH_CLEARING', 'UNAMORTIZED_DISCOUNT',
                    'DISCOUNT_INCOME', 'UNALLOCATED_RECEIPTS')
    ),
    CONSTRAINT ck_posting_amount CHECK (
        amount > 0 AND amount < 'Infinity'::numeric AND amount = trunc(amount, 2)
    )
);

CREATE TABLE operations.audit_entry (
    id uuid PRIMARY KEY,
    actor_user_id uuid,
    actor_role text NOT NULL,
    organization_id uuid,
    action text NOT NULL CONSTRAINT ck_audit_action CHECK (action ~ '[^[:space:]]'),
    subject_type text NOT NULL CONSTRAINT ck_audit_subject_type CHECK (subject_type ~ '[^[:space:]]'),
    subject_id text NOT NULL CONSTRAINT ck_audit_subject_id CHECK (subject_id ~ '[^[:space:]]'),
    at timestamptz NOT NULL,
    details jsonb NOT NULL DEFAULT '{}',
    CONSTRAINT ck_audit_actor CHECK (
        (actor_role = 'SYSTEM' AND actor_user_id IS NULL AND organization_id IS NULL)
        OR (actor_role IN ('BUYER', 'SUPPLIER', 'FUNDER', 'OPERATOR')
            AND actor_user_id IS NOT NULL AND organization_id IS NOT NULL)
    ),
    -- Store only symbolic transition metadata, never a request body or a user profile.
    CONSTRAINT ck_audit_details CHECK (
        jsonb_typeof(details) = 'object'
        AND (details - ARRAY['fromStatus', 'toStatus', 'reasonCode']) = '{}'::jsonb
        AND (NOT details ? 'fromStatus' OR (details ->> 'fromStatus' ~ '^[A-Z][A-Z0-9_]*$') IS TRUE)
        AND (NOT details ? 'toStatus' OR (details ->> 'toStatus' ~ '^[A-Z][A-Z0-9_]*$') IS TRUE)
        AND (NOT details ? 'reasonCode' OR (details ->> 'reasonCode' ~ '^[A-Z][A-Z0-9_]*$') IS TRUE)
    )
);
