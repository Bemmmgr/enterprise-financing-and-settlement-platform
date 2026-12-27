CREATE SCHEMA identity;
CREATE SCHEMA program;

CREATE TABLE identity.organization (
    id uuid PRIMARY KEY,
    name text NOT NULL CONSTRAINT ck_organization_name CHECK (name ~ '[^[:space:]]'),
    type text NOT NULL CONSTRAINT ck_organization_type CHECK (type IN ('BUYER', 'SUPPLIER', 'FUNDER', 'OPERATOR')),
    country text NOT NULL CONSTRAINT ck_organization_country CHECK (country ~ '^[A-Z]{2}$')
);

CREATE TABLE identity.app_user (
    id uuid PRIMARY KEY,
    email text NOT NULL CONSTRAINT ck_app_user_email CHECK (email ~ '[^[:space:]]'),
    organization_id uuid NOT NULL,
    role text NOT NULL CONSTRAINT ck_app_user_role CHECK (role IN ('BUYER', 'SUPPLIER', 'FUNDER', 'OPERATOR')),
    CONSTRAINT uq_app_user_email UNIQUE (email),
    CONSTRAINT fk_app_user_organization FOREIGN KEY (organization_id) REFERENCES identity.organization (id)
);

CREATE TABLE program.program (
    id uuid PRIMARY KEY,
    buyer_id uuid NOT NULL,
    funder_id uuid NOT NULL,
    currency text NOT NULL CONSTRAINT ck_program_currency CHECK (currency = 'EUR'),
    min_tenor_days integer NOT NULL,
    max_tenor_days integer NOT NULL,
    stale_days integer NOT NULL CONSTRAINT ck_program_stale_days CHECK (stale_days >= 0),
    grace_business_days integer NOT NULL CONSTRAINT ck_program_grace CHECK (grace_business_days >= 0),
    execution_window_business_days integer NOT NULL
        CONSTRAINT ck_program_execution_window CHECK (execution_window_business_days >= 0),
    notice_lead_business_days integer NOT NULL CONSTRAINT ck_program_notice_lead CHECK (notice_lead_business_days >= 0),
    auto_accept boolean NOT NULL,
    quote_validity_minutes integer NOT NULL CONSTRAINT ck_program_quote_validity CHECK (quote_validity_minutes > 0),
    CONSTRAINT ck_program_tenor CHECK (min_tenor_days > 0 AND max_tenor_days >= min_tenor_days)
);

CREATE TABLE program.supplier_enrollment (
    id uuid PRIMARY KEY,
    program_id uuid NOT NULL,
    supplier_id uuid NOT NULL,
    status text NOT NULL CONSTRAINT ck_enrollment_status CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    payout_name text NOT NULL CONSTRAINT ck_enrollment_payout_name CHECK (payout_name ~ '[^[:space:]]'),
    payout_iban text NOT NULL CONSTRAINT ck_enrollment_payout_iban CHECK (payout_iban ~ '[^[:space:]]'),
    CONSTRAINT uq_enrollment_program_supplier UNIQUE (program_id, supplier_id),
    CONSTRAINT fk_enrollment_program FOREIGN KEY (program_id) REFERENCES program.program (id)
);
