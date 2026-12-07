-- Migration V34: Add height_cm, age, and gender columns to health_nutrition_goals
ALTER TABLE health_nutrition_goals ADD COLUMN IF NOT EXISTS height_cm DOUBLE PRECISION;
ALTER TABLE health_nutrition_goals ADD COLUMN IF NOT EXISTS age INT;
ALTER TABLE health_nutrition_goals ADD COLUMN IF NOT EXISTS gender VARCHAR(20);
