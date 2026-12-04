ALTER TABLE health_challenges
    ADD COLUMN IF NOT EXISTS mode VARCHAR(20) NOT NULL DEFAULT 'COMPETITIVE',
    ADD COLUMN IF NOT EXISTS coop_goal_type VARCHAR(30) NULL,
    ADD COLUMN IF NOT EXISTS coop_target_value INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS reward_title VARCHAR(160) NULL,
    ADD COLUMN IF NOT EXISTS reward_emoji VARCHAR(16) NULL,
    ADD COLUMN IF NOT EXISTS penalty_title VARCHAR(160) NULL,
    ADD COLUMN IF NOT EXISTS reward_claimed_at BIGINT NULL,
    ADD COLUMN IF NOT EXISTS last_milestone_pct INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_keep_going_push_at BIGINT NULL;

CREATE TABLE IF NOT EXISTS health_challenge_push_logs (
    id SERIAL PRIMARY KEY,
    challenge_id VARCHAR(36) NOT NULL REFERENCES health_challenges(id) ON DELETE CASCADE,
    recipient_user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    actor_user_id INT REFERENCES users(id) ON DELETE SET NULL,
    event_type VARCHAR(40) NOT NULL,
    dedup_key VARCHAR(160) NOT NULL UNIQUE,
    sent_at BIGINT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_hc_push_recipient_sent ON health_challenge_push_logs(challenge_id, recipient_user_id, sent_at);
CREATE INDEX IF NOT EXISTS idx_health_challenges_mode ON health_challenges(mode);
