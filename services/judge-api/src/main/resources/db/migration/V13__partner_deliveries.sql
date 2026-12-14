-- Durable, at-least-once delivery of completed evaluations to other UniCloud modules
-- (Team 1 Portal grade book, Team 4 Analytics). One row per (partner, submission):
-- the unique key is the deduplication boundary on our side, and the row id is sent
-- as Idempotency-Key so the receiver can drop replays on its side.
CREATE TABLE partner_deliveries (
    id UUID PRIMARY KEY,
    partner VARCHAR(32) NOT NULL CHECK (partner ~ '^[a-z0-9-]{1,32}$'),
    submission_id UUID NOT NULL REFERENCES submissions(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    last_error_code VARCHAR(32),
    last_status INTEGER,
    delivered_at TIMESTAMPTZ,
    abandoned_at TIMESTAMPTZ,
    CONSTRAINT partner_deliveries_once UNIQUE (partner, submission_id),
    CONSTRAINT partner_deliveries_terminal CHECK (delivered_at IS NULL OR abandoned_at IS NULL)
);

CREATE INDEX partner_deliveries_due_idx ON partner_deliveries(partner, next_attempt_at, created_at, id)
    WHERE delivered_at IS NULL AND abandoned_at IS NULL;

-- Finds newly completed submissions quickly when enqueueing.
CREATE INDEX IF NOT EXISTS submissions_completed_at_idx ON submissions(completed_at)
    WHERE status = 'COMPLETED';
