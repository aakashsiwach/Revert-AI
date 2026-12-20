ALTER TABLE action_record
    ADD COLUMN request_fingerprint VARCHAR(64) NOT NULL DEFAULT '';

CREATE INDEX idx_action_record_idempotency
    ON action_record(action_definition_id, idempotency_key);
