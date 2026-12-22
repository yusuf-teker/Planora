-- Expand OTP token columns to hold SHA-256 hex digests (64 chars)
-- and persist failed OTP attempt counts in PostgreSQL instead of in-memory maps.

ALTER TABLE email_verification_tokens
    ALTER COLUMN token TYPE VARCHAR(64);

ALTER TABLE email_verification_tokens
    ADD COLUMN IF NOT EXISTS failed_attempts INT NOT NULL DEFAULT 0;

ALTER TABLE password_reset_tokens
    ALTER COLUMN token TYPE VARCHAR(64);

ALTER TABLE password_reset_tokens
    ADD COLUMN IF NOT EXISTS failed_attempts INT NOT NULL DEFAULT 0;
