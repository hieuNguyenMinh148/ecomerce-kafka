CREATE TABLE stock (
    product_id          UUID PRIMARY KEY,
    sku                 VARCHAR(64),
    available           INT         NOT NULL DEFAULT 0 CHECK (available >= 0),
    reserved            INT         NOT NULL DEFAULT 0 CHECK (reserved >= 0),
    low_stock_threshold INT         NOT NULL DEFAULT 5 CHECK (low_stock_threshold >= 0),
    version             BIGINT      NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE reservations (
    id         UUID PRIMARY KEY,
    order_id   UUID        NOT NULL,
    product_id UUID        NOT NULL REFERENCES stock (product_id),
    quantity   INT         NOT NULL CHECK (quantity > 0),
    status     VARCHAR(20) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    version    BIGINT      NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_reservation_order_product UNIQUE (order_id, product_id)
);
CREATE INDEX idx_reservations_order ON reservations (order_id);
CREATE INDEX idx_reservations_expiry ON reservations (expires_at) WHERE status = 'RESERVED';

CREATE TABLE stock_movements (
    id              BIGSERIAL PRIMARY KEY,
    product_id      UUID        NOT NULL,
    type            VARCHAR(20) NOT NULL,
    available_delta INT         NOT NULL,
    reserved_delta  INT         NOT NULL,
    reference       VARCHAR(100),
    reason          VARCHAR(255),
    actor           VARCHAR(100),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_movements_product ON stock_movements (product_id, created_at DESC);
