-- Who to write to. Built from UserRegistered / PasswordResetRequested events: no call to user-service is needed.
CREATE TABLE recipients (
    user_id    UUID PRIMARY KEY,
    email      VARCHAR(254) NOT NULL,
    full_name  VARCHAR(150),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Which user owns an order. Built from OrderCreated; payment and shipping events only carry the order id.
CREATE TABLE order_users (
    order_id   UUID PRIMARY KEY,
    user_id    UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE notifications (
    id         UUID PRIMARY KEY,
    event_id   UUID         NOT NULL UNIQUE,
    user_id    UUID,
    order_id   UUID,
    type       VARCHAR(40)  NOT NULL,
    channel    VARCHAR(10)  NOT NULL DEFAULT 'EMAIL',
    recipient  VARCHAR(254),
    subject    VARCHAR(200) NOT NULL,
    body       TEXT         NOT NULL,
    status     VARCHAR(10)  NOT NULL,
    retryable  BOOLEAN      NOT NULL DEFAULT TRUE,
    attempts   INT          NOT NULL DEFAULT 0,
    last_error VARCHAR(500),
    version    BIGINT       NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at    TIMESTAMPTZ,
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_notifications_user_created ON notifications (user_id, created_at DESC);
CREATE INDEX idx_notifications_status_created ON notifications (status, created_at DESC);
CREATE INDEX idx_notifications_retry ON notifications (updated_at)
    WHERE retryable AND status IN ('PENDING', 'FAILED');
