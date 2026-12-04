ALTER TABLE users
    ADD COLUMN IF NOT EXISTS currency_code VARCHAR(3)  NOT NULL DEFAULT 'NGN',
    ADD COLUMN IF NOT EXISTS timezone      VARCHAR(64) NOT NULL DEFAULT 'Africa/Lagos';

CREATE TABLE kyc_verifications (
    id                 UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    region_code        VARCHAR(16)  NOT NULL,
    provider_name      VARCHAR(32)  NOT NULL,
    id_type            VARCHAR(32)  NOT NULL,
    id_masked          VARCHAR(64)  NOT NULL,
    id_hash            VARCHAR(64)  NOT NULL,
    provider_reference VARCHAR(128),
    status             VARCHAR(32)  NOT NULL,
    liveness_passed    BOOLEAN      NOT NULL DEFAULT FALSE,
    liveness_reference VARCHAR(128),
    failure_reason     VARCHAR(500),
    verified_at        TIMESTAMPTZ,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_kyc_verifications_user_created
    ON kyc_verifications (user_id, created_at DESC);

CREATE INDEX idx_kyc_verifications_provider_ref
    ON kyc_verifications (provider_reference);

CREATE TABLE salary_accounts (
    id                     UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                UUID         NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE,
    provider_name          VARCHAR(32)  NOT NULL,
    provider_customer_code VARCHAR(128) NOT NULL,
    provider_account_id    VARCHAR(128) NOT NULL,
    bank_name              VARCHAR(120) NOT NULL,
    account_number         VARCHAR(32)  NOT NULL UNIQUE,
    account_name           VARCHAR(200) NOT NULL,
    currency_code          VARCHAR(3)   NOT NULL DEFAULT 'NGN',
    status                 VARCHAR(24)  NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('PENDING', 'ACTIVE', 'SUSPENDED')),
    employer_name          VARCHAR(150),
    expected_salary_minor  BIGINT
        CHECK (expected_salary_minor IS NULL OR expected_salary_minor >= 0),
    expected_salary_day    SMALLINT
        CHECK (expected_salary_day IS NULL OR (expected_salary_day BETWEEN 1 AND 31)),
    provisioned_at         TIMESTAMPTZ,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
