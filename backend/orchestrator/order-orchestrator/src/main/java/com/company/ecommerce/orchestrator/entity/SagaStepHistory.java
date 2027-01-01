package com.company.ecommerce.orchestrator.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "saga_step_history")
@Getter
@Setter
@NoArgsConstructor
public class SagaStepHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "saga_id", nullable = false)
    private UUID sagaId;

    @Column(nullable = false, length = 60)
    private String step;

    /** FORWARD, COMPENSATE or INFO. */
    @Column(nullable = false, length = 12)
    private String direction;

    /** SENT, DONE, FAILED, TIMEOUT or IGNORED. */
    @Column(nullable = false, length = 12)
    private String status;

    @Column(length = 500)
    private String detail;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
