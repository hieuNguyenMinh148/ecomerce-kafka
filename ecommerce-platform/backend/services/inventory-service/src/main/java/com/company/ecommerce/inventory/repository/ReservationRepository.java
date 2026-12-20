package com.company.ecommerce.inventory.repository;

import com.company.ecommerce.inventory.entity.Reservation;
import com.company.ecommerce.inventory.entity.ReservationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface ReservationRepository extends JpaRepository<Reservation, UUID> {

    boolean existsByOrderId(UUID orderId);

    List<Reservation> findByOrderIdOrderByProductId(UUID orderId);

    Page<Reservation> findByOrderId(UUID orderId, Pageable pageable);

    Page<Reservation> findByStatus(ReservationStatus status, Pageable pageable);

    /** Locks overdue reservations; rows locked by another instance are skipped, so instances never collide. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM reservations
             WHERE status = 'RESERVED' AND expires_at < now()
             ORDER BY product_id
             LIMIT 100
             FOR UPDATE SKIP LOCKED
            """)
    List<Reservation> lockOverdue();
}
