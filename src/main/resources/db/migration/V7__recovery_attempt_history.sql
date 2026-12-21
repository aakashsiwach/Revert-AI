CREATE TABLE action_recovery_attempt (
    id BIGSERIAL PRIMARY KEY,
    action_record_id UUID NOT NULL REFERENCES action_record(id),
    completed BOOLEAN NOT NULL,
    exact_restore BOOLEAN NOT NULL,
    verified BOOLEAN NOT NULL,
    outcome_message TEXT NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_action_recovery_attempt_recorded
    ON action_recovery_attempt(action_record_id, recorded_at);
