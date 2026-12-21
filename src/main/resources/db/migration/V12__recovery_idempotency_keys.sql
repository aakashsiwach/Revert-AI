CREATE TABLE action_recovery_idempotency (
    action_record_id UUID NOT NULL REFERENCES action_record(id),
    idempotency_key VARCHAR(128) NOT NULL,
    completed BOOLEAN NOT NULL,
    exact_restore BOOLEAN NOT NULL,
    verified BOOLEAN NOT NULL,
    outcome_message TEXT NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (action_record_id, idempotency_key)
);
