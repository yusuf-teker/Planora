-- Migration V40: Create room_finance_goals and room_finance_items tables for shared room savings (Premium)

CREATE TABLE IF NOT EXISTS room_finance_goals (
    id VARCHAR(100) PRIMARY KEY,
    room_id VARCHAR(100) NOT NULL REFERENCES plan_rooms(id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL,
    target_amount DOUBLE PRECISION,
    currency VARCHAR(10) NOT NULL DEFAULT 'TRY',
    image_url VARCHAR(500),
    created_by INTEGER NOT NULL REFERENCES users(id),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL
);

ALTER TABLE room_finance_goals
    ADD COLUMN IF NOT EXISTS image_url VARCHAR(500);

CREATE INDEX IF NOT EXISTS idx_room_finance_goals_room_id
    ON room_finance_goals (room_id, created_at ASC);

CREATE TABLE IF NOT EXISTS room_finance_items (
    id VARCHAR(100) PRIMARY KEY,
    room_id VARCHAR(100) NOT NULL REFERENCES plan_rooms(id) ON DELETE CASCADE,
    category VARCHAR(100) NOT NULL,
    title VARCHAR(150) NOT NULL,
    quantity DOUBLE PRECISION NOT NULL DEFAULT 0,
    unit VARCHAR(30) NOT NULL DEFAULT 'adet',
    estimated_value DOUBLE PRECISION NOT NULL DEFAULT 0,
    currency VARCHAR(10) NOT NULL DEFAULT 'TRY',
    note TEXT,
    color_hex VARCHAR(20),
    created_by INTEGER NOT NULL REFERENCES users(id),
    updated_by INTEGER NOT NULL REFERENCES users(id),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL
);

ALTER TABLE room_finance_items
    ADD COLUMN IF NOT EXISTS color_hex VARCHAR(20);

CREATE INDEX IF NOT EXISTS idx_room_finance_items_room_id
    ON room_finance_items (room_id, updated_at DESC);
