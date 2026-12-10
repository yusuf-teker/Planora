-- Migration V37: Create subscription_plans table for remote per-app pricing & offer management

CREATE TABLE IF NOT EXISTS subscription_plans (
    id VARCHAR(100) PRIMARY KEY,
    app_id VARCHAR(50) NOT NULL,
    name VARCHAR(120) NOT NULL,
    price_text VARCHAR(100) NOT NULL,
    price_amount DOUBLE PRECISION NOT NULL,
    currency VARCHAR(20) NOT NULL DEFAULT '₺',
    period VARCHAR(20) NOT NULL DEFAULT 'MONTHLY',
    discount_percentage INTEGER NOT NULL DEFAULT 0,
    is_popular BOOLEAN NOT NULL DEFAULT FALSE,
    description TEXT NOT NULL DEFAULT '',
    original_price_text VARCHAR(100),
    is_limited_time_offer BOOLEAN NOT NULL DEFAULT FALSE,
    offer_badge_text VARCHAR(150),
    store_offer_id VARCHAR(150),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_subscription_plans_app_id ON subscription_plans (app_id);

INSERT INTO subscription_plans (
    id, app_id, name, price_text, price_amount, currency, period,
    discount_percentage, is_popular, description, original_price_text,
    is_limited_time_offer, offer_badge_text, store_offer_id, is_active, sort_order
) VALUES
(
    'planora_premium_annual_offer', 'planora', 'Özel Yıllık Fırsat',
    '249.99 ₺ / Yıl', 249.99, '₺', 'ANNUAL',
    48, TRUE, 'Aylık sadece 20.80 ₺ (%48 Tasarruf)', '299.99 ₺',
    TRUE, '🔥 SINIRLI SÜRELİ FIRSAT', 'limited_annual_offer', TRUE, 0
),
(
    'planora_premium_annual', 'planora', 'Yıllık',
    '299.99 ₺ / Yıl', 299.99, '₺', 'ANNUAL',
    37, TRUE, 'Aylık sadece 25.00 ₺ (%37 Tasarruf)', NULL,
    FALSE, NULL, NULL, TRUE, 1
),
(
    'planora_premium_monthly', 'planora', 'Aylık',
    '39.99 ₺ / Ay', 39.99, '₺', 'MONTHLY',
    0, FALSE, 'İstediğiniz zaman iptal edebilirsiniz', NULL,
    FALSE, NULL, NULL, TRUE, 2
),
(
    'healthtrack_premium_annual_offer', 'healthtrack', 'Özel Yıllık Fırsat',
    '249.99 ₺ / Yıl', 249.99, '₺', 'ANNUAL',
    48, TRUE, 'Aylık sadece 20.80 ₺ (%48 Tasarruf)', '299.99 ₺',
    TRUE, '🔥 SINIRLI SÜRELİ FIRSAT', 'limited_annual_offer', TRUE, 0
),
(
    'healthtrack_premium_annual', 'healthtrack', 'Yıllık',
    '299.99 ₺ / Yıl', 299.99, '₺', 'ANNUAL',
    37, TRUE, 'Aylık sadece 25.00 ₺ (%37 Tasarruf)', NULL,
    FALSE, NULL, NULL, TRUE, 1
),
(
    'healthtrack_premium_monthly', 'healthtrack', 'Aylık',
    '39.99 ₺ / Ay', 39.99, '₺', 'MONTHLY',
    0, FALSE, 'İstediğiniz zaman iptal edebilirsiniz', NULL,
    FALSE, NULL, NULL, TRUE, 2
)
ON CONFLICT (id) DO NOTHING;
