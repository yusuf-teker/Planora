ALTER TABLE health_challenge_participants
    ADD COLUMN IF NOT EXISTS last_nudge_at BIGINT;
