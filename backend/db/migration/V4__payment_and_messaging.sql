CREATE SCHEMA payment;
CREATE SCHEMA shared;

CREATE TABLE payment.payment_instruction (
    id uuid PRIMARY KEY,
    operation_id text NOT NULL CONSTRAINT ck_instruction_operation CHECK (operation_id ~ '[^[:space:]]'),
    financing_id uuid NOT NULL,
    financing_ref text NOT NULL CONSTRAINT ck_instruction_reference CHECK (financing_ref ~ '[^[:space:]]'),
    amount numeric NOT NULL,
    currency text NOT NULL CONSTRAINT ck_instruction_currency CHECK (currency = 'EUR'),
    beneficiary_name text NOT NULL CONSTRAINT ck_instruction_name CHECK (beneficiary_name ~ '[^[:space:]]'),
    beneficiary_iban text NOT NULL CONSTRAINT ck_instruction_iban CHECK (beneficiary_iban ~ '[^[:space:]]'),
    planned_payment_date date NOT NULL,
    execute_by timestamptz NOT NULL,
    remittance_info text NOT NULL,
    status text NOT NULL,
    status_sequence bigint CONSTRAINT ck_instruction_sequence CHECK (status_sequence >= 0),
    attempts integer NOT NULL DEFAULT 0 CONSTRAINT ck_instruction_attempts CHECK (attempts >= 0),
    created_at timestamptz NOT NULL,
    dispatched_at timestamptz,
    last_status_at timestamptz,
    next_query_at timestamptz,
    executed_at timestamptz,
    reason_code text,
    bank_reference text,
    claimed_by text,
    claim_expires_at timestamptz,
    claim_token uuid,
    CONSTRAINT uq_instruction_operation UNIQUE (operation_id),
    CONSTRAINT uq_instruction_financing UNIQUE (financing_id),
    CONSTRAINT ck_instruction_amount CHECK (
        amount > 0 AND amount < 'Infinity'::numeric AND amount = trunc(amount, 2)
    ),
    CONSTRAINT ck_instruction_status CHECK (
        status IN ('CREATED', 'DISPATCHED', 'ACKNOWLEDGED', 'EXECUTED', 'REJECTED', 'CANCELLED', 'UNKNOWN')
    ),
    CONSTRAINT ck_instruction_execution CHECK (
        status <> 'EXECUTED' OR
        (executed_at IS NOT NULL AND bank_reference IS NOT NULL AND bank_reference ~ '[^[:space:]]')
    )
);

CREATE TABLE payment.payment_status_report (
    message_id uuid PRIMARY KEY,
    -- Preserve the reported operation even if it cannot be matched locally (X-35).
    operation_id text NOT NULL CONSTRAINT ck_report_operation CHECK (operation_id ~ '[^[:space:]]'),
    matched_operation_id text,
    external_status text NOT NULL,
    status_sequence bigint NOT NULL CONSTRAINT ck_report_sequence CHECK (status_sequence >= 0),
    reported_at timestamptz NOT NULL,
    received_at timestamptz NOT NULL,
    reason_code text,
    bank_reference text,
    executed_at timestamptz,
    raw_payload text NOT NULL,
    CONSTRAINT fk_report_instruction FOREIGN KEY (matched_operation_id)
        REFERENCES payment.payment_instruction (operation_id),
    CONSTRAINT ck_report_match CHECK (matched_operation_id IS NULL OR matched_operation_id = operation_id),
    CONSTRAINT ck_report_status CHECK (
        external_status IN ('ACCEPTED', 'EXECUTING', 'EXECUTED', 'REJECTED', 'CANCELLED')
    ),
    CONSTRAINT ck_report_execution CHECK (
        external_status <> 'EXECUTED' OR
        (executed_at IS NOT NULL AND bank_reference IS NOT NULL AND bank_reference ~ '[^[:space:]]')
    ),
    CONSTRAINT ck_report_reason CHECK (
        external_status NOT IN ('REJECTED', 'CANCELLED') OR
        (reason_code IS NOT NULL AND reason_code ~ '[^[:space:]]')
    )
);

CREATE TABLE shared.outbox (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    message_id uuid NOT NULL CONSTRAINT uq_outbox_message UNIQUE,
    topic text NOT NULL CONSTRAINT ck_outbox_topic CHECK (topic ~ '[^[:space:]]'),
    message_key text NOT NULL CONSTRAINT ck_outbox_key CHECK (message_key ~ '[^[:space:]]'),
    envelope jsonb NOT NULL,
    created_at timestamptz NOT NULL,
    published_at timestamptz
);

-- I-08 发布器每秒查询 WHERE published_at IS NULL ORDER BY id：
-- 只把"还没发"的行放进索引，发出后自动移出，所以无论历史有多少条，索引始终很小
-- 普通索引，不加 UNIQUE：它只用来加速查询，不承担业务规则（id 本身已是主键）
CREATE INDEX ix_outbox_unpublished_id ON shared.outbox (id) WHERE published_at IS NULL;

-- The message_id primary key is the only possible uniqueness conflict.
-- Use ON CONFLICT DO NOTHING without a target so the consumer needs only INSERT.
-- Revisit the conflict target and grants before adding another unique key.
-- Otherwise an unrelated conflict could be mistaken for a duplicate message.
CREATE TABLE shared.processed_message (
    message_id uuid PRIMARY KEY,
    processed_at timestamptz NOT NULL
);

CREATE TABLE shared.idempotency_record (
    principal text NOT NULL CONSTRAINT ck_idempotency_principal CHECK (principal ~ '[^[:space:]]'),
    idempotency_key text NOT NULL CONSTRAINT ck_idempotency_key CHECK (idempotency_key ~ '[^[:space:]]'),
    request_digest text NOT NULL CONSTRAINT ck_idempotency_digest CHECK (request_digest ~ '[^[:space:]]'),
    created_at timestamptz NOT NULL,
    response_status integer,
    response_body text,
    completed_at timestamptz,
    PRIMARY KEY (principal, idempotency_key),
    CONSTRAINT ck_idempotency_response CHECK (
        (completed_at IS NULL AND response_status IS NULL AND response_body IS NULL)
        OR (completed_at IS NOT NULL AND response_status IS NOT NULL AND response_status BETWEEN 100 AND 599)
    )
);
