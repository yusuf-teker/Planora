-- Migration V42: Allow personal (non-room) finance goals and items by making room_id nullable
-- When room_id IS NULL, the goal/item is private to created_by.

ALTER TABLE room_finance_goals
    ALTER COLUMN room_id DROP NOT NULL;

ALTER TABLE room_finance_items
    ALTER COLUMN room_id DROP NOT NULL;

CREATE INDEX IF NOT EXISTS idx_room_finance_goals_personal_user
    ON room_finance_goals (created_by, created_at ASC)
    WHERE room_id IS NULL;

CREATE INDEX IF NOT EXISTS idx_room_finance_items_personal_user
    ON room_finance_items (created_by, updated_at DESC)
    WHERE room_id IS NULL;
