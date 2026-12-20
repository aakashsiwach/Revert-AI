CREATE TABLE action_before_state (
    id UUID PRIMARY KEY,
    action_record_id UUID NOT NULL REFERENCES action_record(id),
    encrypted_payload BYTEA NOT NULL,
    nonce BYTEA NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (action_record_id)
);
