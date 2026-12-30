INSERT INTO identity.organization (id, name, type, country) VALUES
    ('10000000-0000-4000-8000-000000000001', 'Hollandia Distribution', 'BUYER', 'NL'),
    ('10000000-0000-4000-8000-000000000002', 'Polsteel', 'SUPPLIER', 'PL'),
    ('10000000-0000-4000-8000-000000000003', 'Baltic Coils', 'SUPPLIER', 'LT'),
    ('10000000-0000-4000-8000-000000000004', 'Northbank', 'FUNDER', 'NL'),
    ('10000000-0000-4000-8000-000000000005', 'EFSP', 'OPERATOR', 'NL');

INSERT INTO identity.app_user (id, email, organization_id, role) VALUES
    ('20000000-0000-4000-8000-000000000001', 'anna@hollandia.example',
     '10000000-0000-4000-8000-000000000001', 'BUYER'),
    ('20000000-0000-4000-8000-000000000002', 'piotr@polsteel.example',
     '10000000-0000-4000-8000-000000000002', 'SUPPLIER'),
    ('20000000-0000-4000-8000-000000000003', 'lena@baltic-coils.example',
     '10000000-0000-4000-8000-000000000003', 'SUPPLIER'),
    ('20000000-0000-4000-8000-000000000004', 'mark@northbank.example',
     '10000000-0000-4000-8000-000000000004', 'FUNDER'),
    ('20000000-0000-4000-8000-000000000005', 'ops@efsp.example',
     '10000000-0000-4000-8000-000000000005', 'OPERATOR');

INSERT INTO program.program
    (id, buyer_id, funder_id, currency, min_tenor_days, max_tenor_days, stale_days,
     grace_business_days, execution_window_business_days, notice_lead_business_days,
     auto_accept, quote_validity_minutes)
VALUES
    ('30000000-0000-4000-8000-000000000001', '10000000-0000-4000-8000-000000000001',
     '10000000-0000-4000-8000-000000000004', 'EUR', 20, 180, 30, 3, 2, 10, true, 15);

-- Synthetic payout details for the simulator only.
INSERT INTO program.supplier_enrollment (id, program_id, supplier_id, status, payout_name, payout_iban) VALUES
    ('40000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000001',
     '10000000-0000-4000-8000-000000000002', 'ACTIVE', 'Polsteel Sp. z o.o.', 'PL74000000000000000000000001'),
    ('40000000-0000-4000-8000-000000000002', '30000000-0000-4000-8000-000000000001',
     '10000000-0000-4000-8000-000000000003', 'ACTIVE', 'Baltic Coils UAB', 'LT590000000000000002');

INSERT INTO credit.credit_facility
    (id, program_id, buyer_id, funder_id, credit_limit, reserved_total, funded_total)
VALUES
    ('50000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000001',
     '10000000-0000-4000-8000-000000000001', '10000000-0000-4000-8000-000000000004',
     5000000.00, 0, 0);

INSERT INTO pricing.pricing_version (id, program_id, annual_rate, day_count_basis, effective_from)
VALUES
    ('60000000-0000-4000-8000-000000000001', '30000000-0000-4000-8000-000000000001',
     0.06, 'ACT/360', DATE '2026-01-01');
