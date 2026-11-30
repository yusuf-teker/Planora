CREATE TABLE IF NOT EXISTS health_challenges (
    id VARCHAR(36) PRIMARY KEY,
    creator_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title VARCHAR(120) NOT NULL,
    type VARCHAR(30) NOT NULL,
    target_days_per_week INT NOT NULL,
    min_workout_minutes INT NOT NULL DEFAULT 20,
    calorie_tolerance_percent INT NOT NULL DEFAULT 5,
    duration_weeks INT NOT NULL DEFAULT 1,
    start_date VARCHAR(10),
    end_date VARCHAR(10),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    note VARCHAR(250),
    winner_user_id INT REFERENCES users(id) ON DELETE SET NULL,
    is_tie BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS health_challenge_participants (
    id SERIAL PRIMARY KEY,
    challenge_id VARCHAR(36) NOT NULL REFERENCES health_challenges(id) ON DELETE CASCADE,
    user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL DEFAULT 'INVITEE',
    invite_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    round_points INT NOT NULL DEFAULT 0,
    week_stars INT NOT NULL DEFAULT 0,
    total_qualified_days INT NOT NULL DEFAULT 0,
    total_metric_value INT NOT NULL DEFAULT 0,
    joined_at BIGINT,
    responded_at BIGINT,
    UNIQUE(challenge_id, user_id)
);

CREATE TABLE IF NOT EXISTS health_challenge_rounds (
    id SERIAL PRIMARY KEY,
    challenge_id VARCHAR(36) NOT NULL REFERENCES health_challenges(id) ON DELETE CASCADE,
    round_number INT NOT NULL,
    start_date VARCHAR(10) NOT NULL,
    end_date VARCHAR(10) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    star_user_id INT REFERENCES users(id) ON DELETE SET NULL,
    results_json TEXT NOT NULL DEFAULT '[]',
    completed_at BIGINT,
    UNIQUE(challenge_id, round_number)
);

CREATE INDEX IF NOT EXISTS idx_health_challenges_status ON health_challenges(status);
CREATE INDEX IF NOT EXISTS idx_health_challenge_participants_user_status ON health_challenge_participants(user_id, invite_status);
CREATE INDEX IF NOT EXISTS idx_health_challenge_participants_challenge ON health_challenge_participants(challenge_id);
CREATE INDEX IF NOT EXISTS idx_health_challenge_rounds_challenge ON health_challenge_rounds(challenge_id);
