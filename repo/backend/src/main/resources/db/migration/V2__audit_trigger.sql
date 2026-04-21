-- V2 — Audit log FIFO retention trigger.
-- plan.md §1 / §4: audit_logs is capped at 10,000 rows. Before each
-- insert, if the table already holds 10,000 rows, delete the oldest
-- (by created_at, tie-broken by id) so the new row fits. No archival.

CREATE OR REPLACE FUNCTION audit_logs_ring_buffer() RETURNS TRIGGER AS $$
DECLARE
    row_count BIGINT;
BEGIN
    SELECT COUNT(*) INTO row_count FROM audit_logs;
    IF row_count >= 10000 THEN
        DELETE FROM audit_logs
         WHERE id = (
             SELECT id FROM audit_logs
              ORDER BY created_at ASC, id ASC
              LIMIT 1
         );
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_logs_ring_buffer
BEFORE INSERT ON audit_logs
FOR EACH ROW
EXECUTE FUNCTION audit_logs_ring_buffer();
