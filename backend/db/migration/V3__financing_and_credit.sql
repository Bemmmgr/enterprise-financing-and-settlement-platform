CREATE SCHEMA financing;
CREATE SCHEMA credit;

CREATE TABLE financing.financing (
    id uuid PRIMARY KEY,
    invoice_id uuid NOT NULL,
    quote_id uuid NOT NULL,
    pricing_version_id uuid NOT NULL,
    face_value numeric NOT NULL,
    discount numeric NOT NULL,
    purchase_price numeric NOT NULL,
    planned_payment_date date NOT NULL,
    execute_by timestamptz NOT NULL,
    locked_at timestamptz NOT NULL,
    repayment_reference text NOT NULL CONSTRAINT ck_financing_reference CHECK (repayment_reference ~ '[^[:space:]]'),
    status text NOT NULL,
    maturity_status text NOT NULL,
    payment_hold boolean NOT NULL DEFAULT false,
    funded_at timestamptz,
    closed_at timestamptz,
    claimed_by text,
    claim_expires_at timestamptz,
    claim_token uuid,
    CONSTRAINT uq_financing_quote UNIQUE (quote_id),
    CONSTRAINT uq_financing_reference UNIQUE (repayment_reference),
    CONSTRAINT ck_financing_face_value CHECK (
        face_value > 0 AND face_value < 'Infinity'::numeric AND face_value = trunc(face_value, 2)
    ),
    CONSTRAINT ck_financing_discount CHECK (
        discount >= 0 AND discount < 'Infinity'::numeric AND discount = trunc(discount, 2)
    ),
    CONSTRAINT ck_financing_purchase_price CHECK (
        purchase_price > 0 AND purchase_price < 'Infinity'::numeric AND purchase_price = trunc(purchase_price, 2)
    ),
    CONSTRAINT ck_financing_locked_price CHECK (face_value = discount + purchase_price),
    CONSTRAINT ck_financing_status CHECK (
        status IN ('ACCEPTED', 'APPROVED', 'PAYMENT_PENDING', 'ACTIVE', 'PARTIALLY_REPAID',
                   'CLOSED', 'REJECTED_BY_FUNDER', 'PAYMENT_FAILED')
    ),
    CONSTRAINT ck_financing_maturity CHECK (maturity_status IN ('NOT_DUE', 'DUE', 'OVERDUE'))
);

CREATE TABLE financing.funder_decision (
    financing_id uuid PRIMARY KEY,
    decision text NOT NULL CONSTRAINT ck_decision_result CHECK (decision IN ('APPROVED', 'REJECTED')),
    checked_conditions jsonb NOT NULL,
    failed_condition text,
    decided_at timestamptz NOT NULL,
    CONSTRAINT fk_decision_financing FOREIGN KEY (financing_id) REFERENCES financing.financing (id)
);

CREATE TABLE financing.assignment (
    financing_id uuid PRIMARY KEY,
    effective_at timestamptz NOT NULL,
    basis text NOT NULL CONSTRAINT ck_assignment_basis CHECK (basis = 'V1_EXECUTION_EVIDENCE'),
    CONSTRAINT fk_assignment_financing FOREIGN KEY (financing_id) REFERENCES financing.financing (id)
);

CREATE TABLE financing.assignment_notice (
    id uuid PRIMARY KEY,
    financing_id uuid NOT NULL,
    content_version text NOT NULL CONSTRAINT ck_notice_version CHECK (content_version ~ '[^[:space:]]'),
    repayment_reference text NOT NULL CONSTRAINT ck_notice_reference CHECK (repayment_reference ~ '[^[:space:]]'),
    status text NOT NULL CONSTRAINT ck_notice_status CHECK (status IN ('AVAILABLE', 'FETCHED', 'ACKNOWLEDGED')),
    available_at timestamptz NOT NULL,
    first_fetched_at timestamptz,
    fetch_count integer NOT NULL DEFAULT 0 CONSTRAINT ck_notice_fetch_count CHECK (fetch_count >= 0),
    buyer_acknowledged_at timestamptz,
    payee_updated_at timestamptz,
    CONSTRAINT uq_notice_financing UNIQUE (financing_id),
    CONSTRAINT fk_notice_financing FOREIGN KEY (financing_id) REFERENCES financing.financing (id)
);

CREATE TABLE credit.credit_facility (
    id uuid PRIMARY KEY,
    program_id uuid NOT NULL,
    funder_id uuid NOT NULL,
    buyer_id uuid NOT NULL,
    credit_limit numeric NOT NULL,
    reserved_total numeric NOT NULL DEFAULT 0,
    funded_total numeric NOT NULL DEFAULT 0,
    CONSTRAINT uq_facility_program UNIQUE (program_id),
    CONSTRAINT ck_facility_limit CHECK (
        credit_limit > 0 AND credit_limit < 'Infinity'::numeric AND credit_limit = trunc(credit_limit, 2)
    ),
    CONSTRAINT ck_facility_reserved_total CHECK (
        reserved_total >= 0 AND reserved_total < 'Infinity'::numeric AND reserved_total = trunc(reserved_total, 2)
    ),
    CONSTRAINT ck_facility_funded_total CHECK (
        funded_total >= 0 AND funded_total < 'Infinity'::numeric AND funded_total = trunc(funded_total, 2)
    ),
    CONSTRAINT ck_facility_exposure CHECK (reserved_total + funded_total <= credit_limit)
);

CREATE TABLE credit.credit_reservation (
    id uuid PRIMARY KEY,
    facility_id uuid NOT NULL,
    financing_id uuid NOT NULL,
    amount numeric NOT NULL,
    status text NOT NULL,
    released_amount numeric NOT NULL DEFAULT 0,
    CONSTRAINT uq_reservation_financing UNIQUE (financing_id),
    CONSTRAINT fk_reservation_facility FOREIGN KEY (facility_id) REFERENCES credit.credit_facility (id),
    CONSTRAINT ck_reservation_amount CHECK (
        amount > 0 AND amount < 'Infinity'::numeric AND amount = trunc(amount, 2)
    ),
    CONSTRAINT ck_reservation_released_amount CHECK (
        released_amount >= 0 AND released_amount < 'Infinity'::numeric AND released_amount = trunc(released_amount, 2)
    ),
    CONSTRAINT ck_reservation_release_bound CHECK (released_amount <= amount),
    CONSTRAINT ck_reservation_status CHECK (
        status IN ('RESERVED', 'FUNDED', 'PARTIALLY_RELEASED', 'RELEASED', 'CANCELLED')
    )
);
