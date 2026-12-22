-- Migration V39: Add image_url to room_finance_goals and color_hex to room_finance_items

ALTER TABLE room_finance_goals
    ADD COLUMN IF NOT EXISTS image_url VARCHAR(500);

ALTER TABLE room_finance_items
    ADD COLUMN IF NOT EXISTS color_hex VARCHAR(20);
