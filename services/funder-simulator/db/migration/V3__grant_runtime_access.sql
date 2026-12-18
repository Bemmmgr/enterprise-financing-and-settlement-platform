GRANT USAGE ON SCHEMA sim TO funder_sim_app;
GRANT SELECT ON sim.account TO funder_sim_app;

GRANT SELECT, INSERT ON sim.payment_operation TO funder_sim_app;
GRANT UPDATE (status, status_sequence, started_at, executed_at, reason_code, bank_reference,
              claimed_by, claim_token, claim_expires_at)
    ON sim.payment_operation TO funder_sim_app;

GRANT INSERT ON sim.funder_booking TO funder_sim_app;
GRANT INSERT, SELECT (message_id) ON sim.processed_message TO funder_sim_app;
GRANT SELECT, INSERT, UPDATE (published_at) ON sim.outbox TO funder_sim_app;
