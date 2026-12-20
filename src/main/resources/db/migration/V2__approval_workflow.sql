CREATE TABLE action_approval (
    id UUID PRIMARY KEY,
    action_record_id UUID NOT NULL REFERENCES action_record(id),
    requested_by VARCHAR(200) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'EXPIRED')),
    decision_by VARCHAR(200),
    decision_reason TEXT,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_action_approval_pending ON action_approval(status, expires_at);
CREATE INDEX idx_action_approval_action ON action_approval(action_record_id, requested_at);
