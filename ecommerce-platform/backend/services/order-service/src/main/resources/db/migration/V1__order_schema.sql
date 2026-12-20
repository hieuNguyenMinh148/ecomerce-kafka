CREATE TABLE orders (
    id                  UUID PRIMARY KEY,
    user_id             UUID           NOT NULL,
    status              VARCHAR(20)    NOT NULL,
    subtotal            NUMERIC(14, 2) NOT NULL,
    shipping_fee        NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total               NUMERIC(14, 2) NOT NULL,
    currency            VARCHAR(3)     NOT NULL,
    idempotency_key     VARCHAR(100)   NOT NULL,
    ship_recipient_name VARCHAR(150)   NOT NULL,
    ship_phone          VARCHAR(20)    NOT NULL,
    ship_address_line   VARCHAR(255)   NOT NULL,
    ship_ward           VARCHAR(100),
    ship_district       VARCHAR(100),
    ship_province       VARCHAR(100)   NOT NULL,
    note                VARCHAR(500),
    version             BIGINT         NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT uq_orders_user_idempotency UNIQUE (user_id, idempotency_key)
);
CREATE INDEX idx_orders_user_created ON orders (user_id, created_at DESC);
CREATE INDEX idx_orders_status_created ON orders (status, created_at DESC);

CREATE TABLE order_items (
    id           UUID PRIMARY KEY,
    order_id     UUID           NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    product_id   UUID           NOT NULL,
    sku          VARCHAR(64)    NOT NULL,
    product_name VARCHAR(200)   NOT NULL,
    unit_price   NUMERIC(14, 2) NOT NULL,
    quantity     INT            NOT NULL CHECK (quantity > 0),
    line_total   NUMERIC(14, 2) NOT NULL
);
CREATE INDEX idx_order_items_order ON order_items (order_id);

CREATE TABLE order_status_history (
    id          BIGSERIAL PRIMARY KEY,
    order_id    UUID        NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    from_status VARCHAR(20),
    to_status   VARCHAR(20) NOT NULL,
    reason      VARCHAR(255),
    actor       VARCHAR(100),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_order_history_order ON order_status_history (order_id, created_at);
