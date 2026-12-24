package com.company.ecommerce.notification.repository;

import com.company.ecommerce.notification.entity.Notification;
import com.company.ecommerce.notification.entity.NotificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Page<Notification> findByUserIdAndStatusNot(UUID userId, NotificationStatus excluded, Pageable pageable);

    Page<Notification> findByStatus(NotificationStatus status, Pageable pageable);

    /** Not delivered yet, content stored, attempts left, and untouched for a while. */
    @Query("""
            select n from Notification n
             where n.retryable = true
               and n.status in (com.company.ecommerce.notification.entity.NotificationStatus.PENDING,
                                com.company.ecommerce.notification.entity.NotificationStatus.FAILED)
               and n.attempts < :maxAttempts
               and n.updatedAt < :cutoff
             order by n.updatedAt asc
            """)
    List<Notification> findRetryable(@Param("maxAttempts") int maxAttempts,
                                     @Param("cutoff") Instant cutoff,
                                     Pageable pageable);

    /** Atomic claim: 1 means this instance now owns the retry (another instance sees 0). */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE notifications
               SET updated_at = now(), version = version + 1
             WHERE id = :id AND retryable AND status IN ('PENDING', 'FAILED') AND updated_at < :cutoff
            """)
    int claim(@Param("id") UUID id, @Param("cutoff") Instant cutoff);

    long countByStatusIn(Collection<NotificationStatus> statuses);
}
