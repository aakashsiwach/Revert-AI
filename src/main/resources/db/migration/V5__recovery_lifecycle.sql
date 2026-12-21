CREATE TABLE action_recovery (
    action_record_id UUID PRIMARY KEY REFERENCES action_record(id),
    completed BOOLEAN NOT NULL,
    exact_restore BOOLEAN NOT NULL,
    outcome_message TEXT NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_action_recovery_recorded_at ON action_recovery(recorded_at);
