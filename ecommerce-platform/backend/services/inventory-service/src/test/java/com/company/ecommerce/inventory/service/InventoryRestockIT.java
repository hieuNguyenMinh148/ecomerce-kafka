package com.company.ecommerce.inventory.service;

import com.company.ecommerce.inventory.entity.Stock;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Cancellation after confirmation: the goods must come back exactly once. Runs against a real PostgreSQL. */
@SpringBootTest(properties = {
        "app.outbox.relay.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "app.inventory.expiry-scan-interval-ms=3600000"
})
@Testcontainers
class InventoryRestockIT {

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

    private UUID productWithStock(int available) {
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
    void confirmedOrderIsRestockedExactlyOnce() {
        UUID productId = productWithStock(10);
        UUID orderId = UUID.randomUUID();
        inventory.reserve(orderId, List.of(new ReservationItem(productId, 4)), Duration.ofMinutes(15));
        inventory.confirm(orderId);
        assertThat(quantities(productId)).containsExactly(6, 0);

        inventory.restock(orderId);
        inventory.restock(orderId);

        assertThat(quantities(productId)).containsExactly(10, 0);
        Integer restocked = jdbc.queryForObject(
                "SELECT count(*) FROM stock_movements WHERE product_id = ? AND type = 'RESTOCK'",
                Integer.class, productId);
        assertThat(restocked).isEqualTo(1);
    }

    @Test
    void reservationThatWasNeverConfirmedIsJustReleased() {
        UUID productId = productWithStock(10);
        UUID orderId = UUID.randomUUID();
        inventory.reserve(orderId, List.of(new ReservationItem(productId, 4)), Duration.ofMinutes(15));

        inventory.restock(orderId);

        assertThat(quantities(productId)).containsExactly(10, 0);
    }

    @Test
    void restockOfAnUnknownOrderChangesNothing() {
        UUID productId = productWithStock(7);

        inventory.restock(UUID.randomUUID());

        assertThat(quantities(productId)).containsExactly(7, 0);
    }
}
