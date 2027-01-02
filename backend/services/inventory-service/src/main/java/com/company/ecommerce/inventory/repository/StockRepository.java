package com.company.ecommerce.inventory.repository;

import com.company.ecommerce.inventory.entity.Stock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

/**
 * Every quantity change is ONE conditional UPDATE: the database row lock serializes concurrent buyers and the
 * WHERE clause makes overselling impossible. A return value of 0 means the condition did not hold.
 * Do not load a Stock entity before calling these inside the same transaction (the entity would be stale).
 */
public interface StockRepository extends JpaRepository<Stock, UUID>, JpaSpecificationExecutor<Stock> {

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE stock
               SET available = available - :qty, reserved = reserved + :qty, version = version + 1, updated_at = now()
             WHERE product_id = :productId AND available >= :qty
            """)
    int reserve(@Param("productId") UUID productId, @Param("qty") int qty);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE stock
               SET available = available + :qty, reserved = reserved - :qty, version = version + 1, updated_at = now()
             WHERE product_id = :productId AND reserved >= :qty
            """)
    int release(@Param("productId") UUID productId, @Param("qty") int qty);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE stock
               SET reserved = reserved - :qty, version = version + 1, updated_at = now()
             WHERE product_id = :productId AND reserved >= :qty
            """)
    int confirm(@Param("productId") UUID productId, @Param("qty") int qty);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE stock
               SET available = available + :delta, version = version + 1, updated_at = now()
             WHERE product_id = :productId AND available + :delta >= 0
            """)
    int adjust(@Param("productId") UUID productId, @Param("delta") int delta);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO stock (product_id, sku, available, reserved, low_stock_threshold)
            VALUES (:productId, :sku, 0, 0, 5)
            ON CONFLICT (product_id) DO NOTHING
            """)
    int createIfAbsent(@Param("productId") UUID productId, @Param("sku") String sku);
}
