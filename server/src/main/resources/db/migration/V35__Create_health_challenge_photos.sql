CREATE TABLE IF NOT EXISTS health_challenge_photos (
    id SERIAL PRIMARY KEY,
    challenge_id VARCHAR(36) NOT NULL REFERENCES health_challenges(id) ON DELETE CASCADE,
    user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    round_number INT NOT NULL,
    date VARCHAR(10) NOT NULL,
    photo_key VARCHAR(255) NOT NULL,
    photo_url TEXT NOT NULL,
    created_at BIGINT NOT NULL,
    UNIQUE(challenge_id, user_id, date)
);

CREATE INDEX IF NOT EXISTS idx_health_challenge_photos_challenge_round
    ON health_challenge_photos(challenge_id, round_number);

CREATE INDEX IF NOT EXISTS idx_health_challenge_photos_challenge_user_date
    ON health_challenge_photos(challenge_id, user_id, date);
