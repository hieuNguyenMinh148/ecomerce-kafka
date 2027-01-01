package com.company.ecommerce.inventory.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.inventory.entity.Stock;
import com.company.ecommerce.inventory.exception.InsufficientStockException;
import com.company.ecommerce.inventory.repository.StockRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs against a real PostgreSQL: the guarantees under test live in the database, so mocks would prove nothing. */
@SpringBootTest(properties = {
        "app.outbox.relay.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "app.inventory.expiry-scan-interval-ms=3600000"
})
@Testcontainers
class InventoryServiceIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired InventoryService inventory;
    @Autowired StockRepository stocks;
    @Autowired JdbcTemplate jdbc;

    private UUID newProductWithStock(int available) {
        UUID productId = UUID.randomUUID();
        inventory.createStockIfAbsent(productId, "SKU-" + productId.toString().substring(0, 8));
        inventory.adjust(productId, available, "initial load", "test");
        return productId;
    }

    private int[] quantities(UUID productId) {
        Stock stock = stocks.findById(productId).orElseThrow();
        return new int[]{stock.getAvailable(), stock.getReserved()};
    }

    @Test
    void concurrentBuyersCanNeverOversell() throws Exception {
        UUID productId = newProductWithStock(10);
        int attempts = 40;
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(16);

        List<Future<Void>> futures = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            futures.add(pool.submit((Callable<Void>) () -> {
                start.await();
                try {
                    inventory.reserve(UUID.randomUUID(), List.of(new ReservationItem(productId, 1)),
                            Duration.ofMinutes(15));
                    succeeded.incrementAndGet();
                } catch (InsufficientStockException e) {
                    rejected.incrementAndGet();
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<Void> future : futures) {
            future.get(60, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(succeeded.get()).isEqualTo(10);
        assertThat(rejected.get()).isEqualTo(30);
        int[] q = quantities(productId);
        assertThat(q[0]).isZero();
        assertThat(q[1]).isEqualTo(10);
    }

    @Test
    void failedMultiItemReservationRollsBackEverything() {
        UUID plenty = newProductWithStock(5);
        UUID scarce = newProductWithStock(1);
        UUID orderId = UUID.randomUUID();

        assertThatThrownBy(() -> inventory.reserve(orderId,
                List.of(new ReservationItem(plenty, 2), new ReservationItem(scarce, 3)), Duration.ofMinutes(15)))
                .isInstanceOf(InsufficientStockException.class);

        assertThat(quantities(plenty)).containsExactly(5, 0);
        assertThat(quantities(scarce)).containsExactly(1, 0);
        Integer rows = jdbc.queryForObject("SELECT count(*) FROM reservations WHERE order_id = ?",
                Integer.class, orderId);
        assertThat(rows).isZero();
    }

    @Test
    void reserveIsIdempotentPerOrder() {
        UUID productId = newProductWithStock(5);
        UUID orderId = UUID.randomUUID();
        List<ReservationItem> items = List.of(new ReservationItem(productId, 2));

        inventory.reserve(orderId, items, Duration.ofMinutes(15));
        inventory.reserve(orderId, items, Duration.ofMinutes(15));

        assertThat(quantities(productId)).containsExactly(3, 2);
    }

    @Test
    void releaseIsIdempotentAndRestoresStock() {
        UUID productId = newProductWithStock(5);
        UUID orderId = UUID.randomUUID();
        inventory.reserve(orderId, List.of(new ReservationItem(productId, 2)), Duration.ofMinutes(15));

        inventory.release(orderId);
        inventory.release(orderId);

        assertThat(quantities(productId)).containsExactly(5, 0);
    }

    @Test
    void confirmDeductsPermanentlyAndIsIdempotent() {
        UUID productId = newProductWithStock(5);
        UUID orderId = UUID.randomUUID();
        inventory.reserve(orderId, List.of(new ReservationItem(productId, 2)), Duration.ofMinutes(15));

        inventory.confirm(orderId);
        inventory.confirm(orderId);

        assertThat(quantities(productId)).containsExactly(3, 0);
    }

    @Test
    void confirmFailsAfterRelease() {
        UUID productId = newProductWithStock(5);
        UUID orderId = UUID.randomUUID();
        inventory.reserve(orderId, List.of(new ReservationItem(productId, 2)), Duration.ofMinutes(15));
        inventory.release(orderId);

        assertThatThrownBy(() -> inventory.confirm(orderId)).isInstanceOf(BusinessException.class);
    }

    @Test
    void overdueReservationsAreExpiredAndStockReturned() {
        UUID productId = newProductWithStock(5);
        UUID orderId = UUID.randomUUID();
        inventory.reserve(orderId, List.of(new ReservationItem(productId, 2)), Duration.ofMinutes(15));
        jdbc.update("UPDATE reservations SET expires_at = now() - interval '1 minute' WHERE order_id = ?", orderId);

        int expired = inventory.expireOverdue();

        assertThat(expired).isGreaterThanOrEqualTo(1);
        assertThat(quantities(productId)).containsExactly(5, 0);
    }

    @Test
    void adjustCannotMakeStockNegative() {
        UUID productId = newProductWithStock(3);

        assertThatThrownBy(() -> inventory.adjust(productId, -4, "shrinkage", "test"))
                .isInstanceOf(BusinessException.class);
        assertThat(quantities(productId)).containsExactly(3, 0);
    }
}
