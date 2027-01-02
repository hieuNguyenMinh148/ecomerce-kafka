package com.company.ecommerce.payment.repository;

import com.company.ecommerce.payment.entity.Payment;
import com.company.ecommerce.payment.entity.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID>, JpaSpecificationExecutor<Payment> {

    Optional<Payment> findByOrderId(UUID orderId);

    Optional<Payment> findByProviderReference(String providerReference);

    /**
     * Payments waiting on us for too long: a charge that never reached the provider (no reference) or a refund that
     * was requested but not confirmed.
     */
    @Query("""
            select p from Payment p
             where p.updatedAt < :cutoff
               and ((p.status = com.company.ecommerce.payment.entity.PaymentStatus.PENDING and p.providerReference is null)
                    or p.status = com.company.ecommerce.payment.entity.PaymentStatus.REFUNDING)
             order by p.updatedAt asc
            """)
    List<Payment> findStuck(@Param("cutoff") Instant cutoff, org.springframework.data.domain.Pageable pageable);

    /** Atomic claim so two instances never drive the same stuck payment (1 = this instance owns it now). */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE payments
               SET attempts = attempts + 1, updated_at = now(), version = version + 1
             WHERE id = :id AND updated_at < :cutoff
               AND ((status = 'PENDING' AND provider_reference IS NULL) OR status = 'REFUNDING')
            """)
    int claim(@Param("id") UUID id, @Param("cutoff") Instant cutoff);

    @Query("""
            select p.status, count(p), coalesce(sum(p.amount), 0) from Payment p
             where p.createdAt >= :from and p.createdAt < :to
             group by p.status
            """)
    List<Object[]> totalsByStatus(@Param("from") Instant from, @Param("to") Instant to);
}
