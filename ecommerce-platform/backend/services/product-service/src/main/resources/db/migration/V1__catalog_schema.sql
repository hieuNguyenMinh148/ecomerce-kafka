CREATE TABLE categories (
    id         UUID PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    slug       VARCHAR(120) NOT NULL UNIQUE,
    parent_id  UUID REFERENCES categories (id),
    sort_order INT          NOT NULL DEFAULT 0,
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    version    BIGINT       NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_categories_parent ON categories (parent_id);

CREATE TABLE products (
    id          UUID PRIMARY KEY,
    sku         VARCHAR(64)    NOT NULL UNIQUE,
    name        VARCHAR(200)   NOT NULL,
    description TEXT,
    price       NUMERIC(14, 2) NOT NULL CHECK (price >= 0),
    currency    VARCHAR(3)     NOT NULL DEFAULT 'VND',
    category_id UUID REFERENCES categories (id),
    status      VARCHAR(20)    NOT NULL,
    deleted     BOOLEAN        NOT NULL DEFAULT FALSE,
    version     BIGINT         NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX idx_products_category ON products (category_id) WHERE deleted = FALSE;
CREATE INDEX idx_products_status_created ON products (status, created_at DESC) WHERE deleted = FALSE;
CREATE INDEX idx_products_name_lower ON products (lower(name)) WHERE deleted = FALSE;
CREATE INDEX idx_products_price ON products (price) WHERE deleted = FALSE;

CREATE TABLE product_images (
    product_id UUID         NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    sort_order INT          NOT NULL,
    url        VARCHAR(500) NOT NULL,
    PRIMARY KEY (product_id, sort_order)
);
