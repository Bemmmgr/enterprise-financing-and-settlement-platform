GRANT USAGE ON SCHEMA identity, program, receivables, pricing, financing, credit,
    payment, shared, ledger, operations TO efsp_core_app;

GRANT SELECT ON identity.organization, identity.app_user, program.program,
    program.supplier_enrollment, pricing.pricing_version TO efsp_core_app;

GRANT SELECT, INSERT ON receivables.import_batch TO efsp_core_app;
GRANT SELECT, INSERT, UPDATE (status, version) ON receivables.invoice TO efsp_core_app;
GRANT SELECT, INSERT, UPDATE (status, released_at, release_reason)
    ON receivables.invoice_encumbrance TO efsp_core_app;
GRANT SELECT, INSERT, UPDATE (status) ON pricing.quote TO efsp_core_app;

GRANT SELECT, INSERT, UPDATE (status, maturity_status, payment_hold, funded_at, closed_at,
    claimed_by, claim_expires_at, claim_token) ON financing.financing TO efsp_core_app;
GRANT SELECT, INSERT ON financing.funder_decision, financing.assignment,
    financing.assignment_notice TO efsp_core_app;

GRANT SELECT, INSERT, UPDATE (status, released_amount) ON credit.credit_reservation TO efsp_core_app;
-- 额度：应用可以读，只能调整两个计数器；上限和归属（项目、买方、资金方）不可改，也不能新增或删除额度
-- 读（SELECT）是必需的：W-8 的条件更新要读旧值和上限（reserved_total + ... <= credit_limit）
GRANT SELECT, UPDATE (reserved_total, funded_total) ON credit.credit_facility TO efsp_core_app;

GRANT SELECT, INSERT, UPDATE (status, status_sequence, attempts, dispatched_at, last_status_at,
    next_query_at, executed_at, reason_code, bank_reference, claimed_by, claim_expires_at, claim_token)
    ON payment.payment_instruction TO efsp_core_app;
GRANT INSERT ON payment.payment_status_report TO efsp_core_app;

GRANT SELECT, INSERT, UPDATE (published_at) ON shared.outbox TO efsp_core_app;
GRANT INSERT ON shared.processed_message TO efsp_core_app;
GRANT SELECT, INSERT, UPDATE (response_status, response_body, completed_at)
    ON shared.idempotency_record TO efsp_core_app;

GRANT SELECT, INSERT ON operations.audit_entry TO efsp_core_app;

-- I-11 分录只追加：应用账号只能读和新增，不授予 UPDATE、DELETE、TRUNCATE
-- 读（SELECT）是需要的：以后要按分录求余额（D-57），过账前也要按来源键查重
GRANT SELECT, INSERT ON ledger.posting_group, ledger.posting TO efsp_core_app;
