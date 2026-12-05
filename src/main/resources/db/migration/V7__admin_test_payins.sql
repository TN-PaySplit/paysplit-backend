CREATE TABLE admin_test_payins (
    id                 UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    admin_user_id      UUID         NOT NULL REFERENCES users (id),
    target_user_id     UUID         NOT NULL REFERENCES users (id),
    salary_account_id  UUID         NOT NULL REFERENCES salary_accounts (id),
    salary_deposit_id  UUID         REFERENCES salary_deposits (id),
    split_execution_id UUID         REFERENCES split_executions (id),
    idempotency_key    VARCHAR(128) NOT NULL UNIQUE,
    provider_reference VARCHAR(128) NOT NULL UNIQUE,
    sender_name        VARCHAR(200) NOT NULL,
    amount_minor       BIGINT       NOT NULL CHECK (amount_minor > 0),
    currency_code      VARCHAR(3)   NOT NULL DEFAULT 'NGN',
    trigger_auto_split BOOLEAN      NOT NULL DEFAULT TRUE,
    status             VARCHAR(32)  NOT NULL,
    notes              VARCHAR(500),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_admin_test_payins_created
    ON admin_test_payins (created_at DESC);

CREATE INDEX idx_admin_test_payins_target
    ON admin_test_payins (target_user_id, created_at DESC);
