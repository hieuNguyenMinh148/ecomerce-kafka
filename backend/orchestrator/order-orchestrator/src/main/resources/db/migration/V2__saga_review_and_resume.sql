-- review_code: why a saga stopped for a human (SHIPMENT_FAILED, REFUND_FAILED, CANCEL_FAILED, OTHER).
-- resume_count: how many times staff restarted the shipment step; it keeps command ids unique across resumes.
ALTER TABLE saga_instance
    ADD COLUMN resume_count INT NOT NULL DEFAULT 0,
    ADD COLUMN review_code  VARCHAR(30);
