CREATE TABLE product_reviews (
    id         UUID        PRIMARY KEY,
    product_id UUID        NOT NULL REFERENCES products (id),
    user_id    UUID        NOT NULL,
    rating     SMALLINT    NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment    VARCHAR(2000),
    hidden     BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_review_per_user UNIQUE (product_id, user_id)
);
CREATE INDEX idx_reviews_product ON product_reviews (product_id, created_at DESC) WHERE hidden = FALSE;
CREATE INDEX idx_reviews_created ON product_reviews (created_at DESC);
