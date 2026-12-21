CREATE TABLE revert_ai_demo_item (
    id UUID PRIMARY KEY,
    value TEXT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
