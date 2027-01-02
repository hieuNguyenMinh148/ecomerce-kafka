CREATE TABLE audit_log (
    id             UUID PRIMARY KEY,
    actor_id       VARCHAR(100) NOT NULL,
    service        VARCHAR(100) NOT NULL,
    method         VARCHAR(10)  NOT NULL,
    path           VARCHAR(500) NOT NULL,
    status         INT          NOT NULL,
    correlation_id VARCHAR(100),
    occurred_at    TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_audit_occurred ON audit_log (occurred_at DESC);
CREATE INDEX idx_audit_actor ON audit_log (actor_id, occurred_at DESC);
