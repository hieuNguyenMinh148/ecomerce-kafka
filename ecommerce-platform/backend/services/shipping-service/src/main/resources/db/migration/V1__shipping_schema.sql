CREATE TABLE shipments (
    id                 UUID PRIMARY KEY,
    order_id           UUID         NOT NULL UNIQUE,
    user_id            UUID         NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    tracking_number    VARCHAR(40)  NOT NULL UNIQUE,
    carrier            VARCHAR(30)  NOT NULL,
    recipient_name     VARCHAR(150) NOT NULL,
    phone              VARCHAR(20)  NOT NULL,
    address_line       VARCHAR(255) NOT NULL,
    ward               VARCHAR(100),
    district           VARCHAR(100),
    province           VARCHAR(100) NOT NULL,
    item_count         INT          NOT NULL,
    estimated_delivery DATE,
    version            BIGINT       NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_shipments_status_created ON shipments (status, created_at DESC);
CREATE INDEX idx_shipments_user ON shipments (user_id, created_at DESC);

-- Tracking timeline: one row per status change.
CREATE TABLE shipment_events (
    id          BIGSERIAL PRIMARY KEY,
    shipment_id UUID         NOT NULL REFERENCES shipments (id) ON DELETE CASCADE,
    status      VARCHAR(20)  NOT NULL,
    description VARCHAR(255),
    location    VARCHAR(150),
    actor       VARCHAR(100),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_shipment_events_shipment ON shipment_events (shipment_id, created_at);

-- Fee per destination province. Keys are normalized (lower case, no diacritics, see ProvinceNames).
CREATE TABLE shipping_rates (
    province       VARCHAR(100)   PRIMARY KEY,
    base_fee       NUMERIC(14, 2) NOT NULL CHECK (base_fee >= 0),
    estimated_days INT            NOT NULL CHECK (estimated_days > 0),
    version        BIGINT         NOT NULL DEFAULT 0,
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT now()
);
INSERT INTO shipping_rates (province, base_fee, estimated_days) VALUES
    ('default',     30000, 5),
    ('ho chi minh', 20000, 2),
    ('ha noi',      25000, 3),
    ('da nang',     25000, 3);
