ALTER TABLE action_audit_event ADD COLUMN previous_hash CHAR(64);
ALTER TABLE action_audit_event ADD COLUMN event_hash CHAR(64);
ALTER TABLE action_audit_event ADD COLUMN hash_payload TEXT;
CREATE INDEX idx_action_audit_hash_chain ON action_audit_event(action_record_id, id) WHERE event_hash IS NOT NULL;
