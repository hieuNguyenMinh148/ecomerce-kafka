package com.company.ecommerce.product.repository;

import com.company.ecommerce.product.dto.response.ReviewResponse;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class ReviewRepositoryIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static JdbcTemplate jdbc;
    static ReviewRepository reviews;

    @BeforeAll
    static void migrate() {
        var dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        reviews = new ReviewRepository(jdbc);
    }

    private static UUID product() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO products (id, sku, name, price, status) VALUES (?, ?, 'P', 1, 'ACTIVE')",
                id, "SKU-" + id);
        return id;
    }

    @Test
    void secondReviewOfTheSameUserReplacesTheFirst() {
        UUID product = product();
        UUID user = UUID.randomUUID();

        ReviewResponse first = reviews.save(product, user, 2, "meh");
        ReviewResponse second = reviews.save(product, user, 5, null);

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(reviews.findVisible(product, 0, 20).content()).singleElement()
                .satisfies(review -> assertThat(review.rating()).isEqualTo(5));
    }

    @Test
    void hiddenReviewsDoNotCountAndStayHiddenAfterAnEdit() {
        UUID product = product();
        UUID rude = UUID.randomUUID();
        reviews.save(product, UUID.randomUUID(), 4, null);
        reviews.save(product, UUID.randomUUID(), 5, null);
        ReviewResponse hidden = reviews.save(product, rude, 1, "rude");

        assertThat(reviews.setHidden(hidden.id(), true)).isTrue();
        reviews.save(product, rude, 1, "still rude");

        assertThat(reviews.summary(product).total()).isEqualTo(2);
        assertThat(reviews.summary(product).average()).isEqualTo(4.5);
        assertThat(reviews.findVisible(product, 0, 1).totalPages()).isEqualTo(2);
        assertThat(reviews.findAll(product, 0, 20).totalElements()).isEqualTo(3);
    }
}
