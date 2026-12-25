package com.company.ecommerce.orchestrator.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "saga_instance")
@Getter
@Setter
@NoArgsConstructor
public class Saga {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "order_id", nullable = false, unique = true)
    private UUID orderId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private SagaState state;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    /** The OrderCreated payload as JSON: everything needed to build later commands after a restart. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String context;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "deadline_at")
    private Instant deadlineAt;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    /** Times staff restarted the shipment step after NEEDS_REVIEW. */
    @Column(name = "resume_count", nullable = false)
    private int resumeCount;

    /** Why the saga stopped for a human: SHIPMENT_FAILED, REFUND_FAILED, CANCEL_FAILED or OTHER. */
    @Column(name = "review_code", length = 30)
    private String reviewCode;

    @Version
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;
}
