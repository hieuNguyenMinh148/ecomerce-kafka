CREATE TABLE payments (
    id                 UUID PRIMARY KEY,
    order_id           UUID           NOT NULL UNIQUE,
    user_id            UUID           NOT NULL,
    amount             NUMERIC(14, 2) NOT NULL,
    currency           VARCHAR(3)     NOT NULL,
    status             VARCHAR(20)    NOT NULL,
    provider           VARCHAR(30)    NOT NULL,
    provider_reference VARCHAR(100),
    failure_reason     VARCHAR(500),
    attempts           INT            NOT NULL DEFAULT 0,
    saga_id            VARCHAR(40),
    correlation_id     VARCHAR(64),
    version            BIGINT         NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ    NOT NULL DEFAULT now()
);
-- One payment per order, one payment per provider reference: duplicates are impossible at the database level.
CREATE UNIQUE INDEX uq_payments_provider_reference ON payments (provider_reference)
    WHERE provider_reference IS NOT NULL;
CREATE INDEX idx_payments_status_updated ON payments (status, updated_at);
CREATE INDEX idx_payments_user_created ON payments (user_id, created_at DESC);

-- Every call to the provider, successful or not: the audit trail for reconciliation.
CREATE TABLE payment_transactions (
    id                 BIGSERIAL PRIMARY KEY,
    payment_id         UUID           NOT NULL REFERENCES payments (id) ON DELETE CASCADE,
    type               VARCHAR(10)    NOT NULL,
    status             VARCHAR(10)    NOT NULL,
    amount             NUMERIC(14, 2) NOT NULL,
    provider_reference VARCHAR(100),
    error_message      VARCHAR(500),
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX idx_payment_txn_payment ON payment_transactions (payment_id, created_at);
