CREATE SCHEMA receivables;
CREATE SCHEMA pricing;

CREATE TABLE receivables.import_batch (
    id uuid PRIMARY KEY,
    buyer_id uuid NOT NULL,
    idempotency_key text NOT NULL CONSTRAINT ck_batch_key CHECK (idempotency_key ~ '[^[:space:]]'),
    received_at timestamptz NOT NULL,
    accepted_count integer NOT NULL CONSTRAINT ck_batch_accepted_count CHECK (accepted_count >= 0),
    rejected_lines jsonb NOT NULL,
    CONSTRAINT uq_batch_buyer_key UNIQUE (buyer_id, idempotency_key)
);

CREATE TABLE receivables.invoice (
    id uuid PRIMARY KEY,
    program_id uuid NOT NULL,
    buyer_id uuid NOT NULL,
    supplier_id uuid NOT NULL,
    invoice_number text NOT NULL CONSTRAINT ck_invoice_number CHECK (invoice_number ~ '[^[:space:]]'),
    face_value numeric NOT NULL,
    currency text NOT NULL CONSTRAINT ck_invoice_currency CHECK (currency = 'EUR'),
    issue_date date NOT NULL,
    due_date date NOT NULL,
    adjusted_due_date date NOT NULL,
    buyer_approved_at timestamptz NOT NULL,
    commitment_at timestamptz,
    commitment_ref text CONSTRAINT ck_invoice_commitment_ref CHECK (commitment_ref ~ '[^[:space:]]'),
    status text NOT NULL,
    version bigint NOT NULL DEFAULT 0 CONSTRAINT ck_invoice_version CHECK (version >= 0),
    CONSTRAINT uq_invoice_buyer_supplier_number UNIQUE (buyer_id, supplier_id, invoice_number),
    CONSTRAINT ck_invoice_face_value CHECK (
        face_value > 0 AND face_value < 'Infinity'::numeric AND face_value = trunc(face_value, 2)
    ),
    CONSTRAINT ck_invoice_dates CHECK (due_date >= issue_date AND adjusted_due_date >= due_date),
    CONSTRAINT ck_invoice_status CHECK (
        status IN ('OPEN', 'IN_FINANCING', 'FINANCED', 'CLOSED', 'WITHDRAWN', 'MATURED_UNFINANCED')
    )
);

CREATE TABLE receivables.invoice_encumbrance (
    id uuid PRIMARY KEY,
    invoice_id uuid NOT NULL,
    financing_id uuid NOT NULL,
    status text NOT NULL CONSTRAINT ck_encumbrance_status CHECK (status IN ('ACTIVE', 'RELEASED')),
    created_at timestamptz NOT NULL,
    released_at timestamptz,
    release_reason text,
    CONSTRAINT fk_encumbrance_invoice FOREIGN KEY (invoice_id) REFERENCES receivables.invoice (id)
);

CREATE UNIQUE INDEX uq_encumbrance_active_invoice ON receivables.invoice_encumbrance (invoice_id) Where status = 'ACTIVE';


CREATE TABLE pricing.pricing_version (
    id uuid PRIMARY KEY,
    program_id uuid NOT NULL,
    annual_rate numeric NOT NULL CONSTRAINT ck_pricing_rate CHECK (annual_rate >= 0 AND annual_rate < 'Infinity'::numeric),
    day_count_basis text NOT NULL CONSTRAINT ck_pricing_basis CHECK (day_count_basis = 'ACT/360'),
    effective_from date NOT NULL
);

CREATE TABLE pricing.quote (
    id uuid PRIMARY KEY,
    invoice_id uuid NOT NULL,
    pricing_version_id uuid NOT NULL,
    planned_payment_date date NOT NULL,
    days_financed integer NOT NULL CONSTRAINT ck_quote_days CHECK (days_financed > 0),
    discount numeric NOT NULL,
    purchase_price numeric NOT NULL,
    valid_until timestamptz NOT NULL,
    status text NOT NULL CONSTRAINT ck_quote_status CHECK (status IN ('ISSUED', 'ACCEPTED', 'EXPIRED', 'SUPERSEDED')),
    CONSTRAINT fk_quote_pricing_version FOREIGN KEY (pricing_version_id) REFERENCES pricing.pricing_version (id),
    CONSTRAINT ck_quote_discount CHECK (
        discount >= 0 AND discount < 'Infinity'::numeric AND discount = trunc(discount, 2)
    ),
    CONSTRAINT ck_quote_purchase_price CHECK (
        purchase_price > 0 AND purchase_price < 'Infinity'::numeric AND purchase_price = trunc(purchase_price, 2)
    )
);
