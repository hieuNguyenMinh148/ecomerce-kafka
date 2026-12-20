package com.company.ecommerce.orchestrator.repository;

import com.company.ecommerce.orchestrator.entity.Saga;
import com.company.ecommerce.orchestrator.entity.SagaState;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SagaRepository extends JpaRepository<Saga, UUID> {

    boolean existsByOrderId(UUID orderId);

    Optional<Saga> findByOrderId(UUID orderId);

    Page<Saga> findByState(SagaState state, Pageable pageable);

    /** Row lock: events for the same order that arrive on different topics are processed one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Saga s where s.orderId = :orderId")
    Optional<Saga> findForUpdateByOrderId(@Param("orderId") UUID orderId);

    /** Sagas whose current step timed out. Rows locked by another instance are skipped. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM saga_instance
             WHERE deadline_at IS NOT NULL AND deadline_at < now()
               AND state NOT IN ('COMPLETED', 'CANCELLED', 'NEEDS_REVIEW')
             ORDER BY deadline_at
             LIMIT 50
             FOR UPDATE SKIP LOCKED
            """)
    List<Saga> lockOverdue();

    /** Sagas waiting for their next shipment attempt. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM saga_instance
             WHERE state = 'SHIPMENT_RETRYING' AND next_retry_at IS NOT NULL AND next_retry_at < now()
             ORDER BY next_retry_at
             LIMIT 50
             FOR UPDATE SKIP LOCKED
            """)
    List<Saga> lockRetryDue();
}
