-- One row per order: the persistent state of the order saga. Nothing about a saga lives only in memory.
CREATE TABLE saga_instance (
    id             UUID PRIMARY KEY,
    order_id       UUID           NOT NULL UNIQUE,
    user_id        UUID           NOT NULL,
    state          VARCHAR(40)    NOT NULL,
    amount         NUMERIC(14, 2) NOT NULL,
    currency       VARCHAR(3)     NOT NULL,
    context        TEXT           NOT NULL,
    retry_count    INT            NOT NULL DEFAULT 0,
    deadline_at    TIMESTAMPTZ,
    next_retry_at  TIMESTAMPTZ,
    failure_reason VARCHAR(500),
    version        BIGINT         NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    completed_at   TIMESTAMPTZ
);
CREATE INDEX idx_saga_deadline ON saga_instance (deadline_at)
    WHERE deadline_at IS NOT NULL AND state NOT IN ('COMPLETED', 'CANCELLED', 'NEEDS_REVIEW');
CREATE INDEX idx_saga_retry ON saga_instance (next_retry_at)
    WHERE state = 'SHIPMENT_RETRYING';
CREATE INDEX idx_saga_state_created ON saga_instance (state, created_at DESC);

-- Append-only transaction history: every step sent, every outcome, every ignored event.
CREATE TABLE saga_step_history (
    id         BIGSERIAL PRIMARY KEY,
    saga_id    UUID         NOT NULL REFERENCES saga_instance (id) ON DELETE CASCADE,
    step       VARCHAR(60)  NOT NULL,
    direction  VARCHAR(12)  NOT NULL,
    status     VARCHAR(12)  NOT NULL,
    detail     VARCHAR(500),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_saga_history_saga ON saga_step_history (saga_id, created_at);
