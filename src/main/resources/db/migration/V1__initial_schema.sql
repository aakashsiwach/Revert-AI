CREATE TABLE action_record (
    id UUID PRIMARY KEY,
    action_definition_id VARCHAR(200) NOT NULL,
    action_definition_version VARCHAR(50) NOT NULL,
    actor VARCHAR(200) NOT NULL,
    target VARCHAR(500) NOT NULL,
    idempotency_key VARCHAR(200) NOT NULL,
    risk_level VARCHAR(20) NOT NULL,
    reversibility VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL,
    policy_decision VARCHAR(30),
    policy_reason TEXT,
    before_state_ref VARCHAR(500),
    outcome_message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (action_definition_id, idempotency_key)
);

CREATE TABLE action_audit_event (
    id BIGSERIAL PRIMARY KEY,
    action_record_id UUID NOT NULL REFERENCES action_record(id),
    event_type VARCHAR(100) NOT NULL,
    actor VARCHAR(200),
    detail JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_action_record_status ON action_record(status);
CREATE INDEX idx_action_audit_action_time ON action_audit_event(action_record_id, occurred_at);
