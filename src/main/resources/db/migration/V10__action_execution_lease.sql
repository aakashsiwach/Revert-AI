CREATE TABLE action_execution_lock (
    action_record_id UUID PRIMARY KEY REFERENCES action_record(id),
    lock_token UUID NOT NULL,
    lease_until TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
