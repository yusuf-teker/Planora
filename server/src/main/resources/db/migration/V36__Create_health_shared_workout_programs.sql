CREATE TABLE IF NOT EXISTS health_shared_workout_programs (
    id VARCHAR(36) PRIMARY KEY,
    sender_user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    recipient_user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    program_name VARCHAR(120) NOT NULL,
    note VARCHAR(250) NULL,
    days_per_week INT NOT NULL DEFAULT 4,
    exercise_count INT NOT NULL DEFAULT 0,
    environment VARCHAR(20) NOT NULL DEFAULT 'GYM',
    split_type VARCHAR(30) NOT NULL DEFAULT 'CUSTOM',
    goal VARCHAR(30) NOT NULL DEFAULT 'BUILD_MUSCLE',
    level VARCHAR(30) NOT NULL DEFAULT 'INTERMEDIATE',
    duration VARCHAR(20) NOT NULL DEFAULT 'WEEKLY',
    program_json TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at BIGINT NOT NULL,
    responded_at BIGINT NULL
);

CREATE INDEX IF NOT EXISTS idx_health_shared_programs_recipient
    ON health_shared_workout_programs(recipient_user_id, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_health_shared_programs_sender
    ON health_shared_workout_programs(sender_user_id, created_at DESC);
