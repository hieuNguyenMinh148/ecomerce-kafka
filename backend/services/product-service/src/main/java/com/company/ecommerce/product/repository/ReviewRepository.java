package com.company.ecommerce.product.repository;

import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.product.dto.response.AdminReviewResponse;
import com.company.ecommerce.product.dto.response.ReviewResponse;
import com.company.ecommerce.product.dto.response.ReviewSummaryResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ReviewRepository {

    private static final RowMapper<ReviewResponse> PUBLIC = (rs, row) -> new ReviewResponse(
            rs.getObject("id", UUID.class), rs.getInt("rating"), rs.getString("comment"),
            instant(rs, "created_at"), instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;

    public ReviewRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** One review per user and product. Editing keeps a moderator's decision to hide it. */
    public ReviewResponse save(UUID productId, UUID userId, int rating, String comment) {
        return jdbc.queryForObject("""
                INSERT INTO product_reviews (id, product_id, user_id, rating, comment)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (product_id, user_id)
                DO UPDATE SET rating = EXCLUDED.rating, comment = EXCLUDED.comment, updated_at = now()
                RETURNING id, rating, comment, created_at, updated_at
                """, PUBLIC, UUID.randomUUID(), productId, userId, rating, comment);
    }

    public Optional<ReviewResponse> findByUser(UUID productId, UUID userId) {
        return jdbc.query("SELECT * FROM product_reviews WHERE product_id = ? AND user_id = ?",
                PUBLIC, productId, userId).stream().findFirst();
    }

    public boolean delete(UUID productId, UUID userId) {
        return jdbc.update("DELETE FROM product_reviews WHERE product_id = ? AND user_id = ?",
                productId, userId) > 0;
    }

    public PageResponse<ReviewResponse> findVisible(UUID productId, int page, int size) {
        long total = jdbc.queryForObject(
                "SELECT count(*) FROM product_reviews WHERE product_id = ? AND hidden = FALSE", Long.class, productId);
        List<ReviewResponse> content = jdbc.query("""
                SELECT * FROM product_reviews WHERE product_id = ? AND hidden = FALSE
                ORDER BY created_at DESC, id LIMIT ? OFFSET ?
                """, PUBLIC, productId, limit(size), offset(page, size));
        return page(content, page, size, total);
    }

    public ReviewSummaryResponse summary(UUID productId) {
        Map<Integer, Long> counts = new LinkedHashMap<>();
        for (int rating = 1; rating <= 5; rating++) {
            counts.put(rating, 0L);
        }
        jdbc.query("""
                        SELECT rating, count(*) AS n FROM product_reviews
                        WHERE product_id = ? AND hidden = FALSE GROUP BY rating
                        """,
                rs -> {
                    counts.put(rs.getInt("rating"), rs.getLong("n"));
                }, productId);
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        double sum = counts.entrySet().stream().mapToDouble(e -> e.getKey() * (double) e.getValue()).sum();
        double average = total == 0 ? 0 : Math.round(sum / total * 10) / 10.0;
        return new ReviewSummaryResponse(total, average, counts);
    }

    /** Moderation list, including hidden reviews. {@code productId} is optional. */
    public PageResponse<AdminReviewResponse> findAll(UUID productId, int page, int size) {
        String where = productId == null ? "" : " WHERE product_id = ?";
        List<Object> args = new ArrayList<>();
        if (productId != null) {
            args.add(productId);
        }
        long total = jdbc.queryForObject("SELECT count(*) FROM product_reviews" + where, Long.class, args.toArray());
        args.add(limit(size));
        args.add(offset(page, size));
        List<AdminReviewResponse> content = jdbc.query(
                "SELECT * FROM product_reviews" + where + " ORDER BY created_at DESC, id LIMIT ? OFFSET ?",
                (rs, row) -> new AdminReviewResponse(rs.getObject("id", UUID.class),
                        rs.getObject("product_id", UUID.class), rs.getObject("user_id", UUID.class),
                        rs.getInt("rating"), rs.getString("comment"), rs.getBoolean("hidden"),
                        instant(rs, "created_at")),
                args.toArray());
        return page(content, page, size, total);
    }

    public boolean setHidden(UUID reviewId, boolean hidden) {
        return jdbc.update("UPDATE product_reviews SET hidden = ? WHERE id = ?", hidden, reviewId) > 0;
    }

    private static int limit(int size) {
        return Math.min(Math.max(size, 1), PageRequests.MAX_SIZE);
    }

    private static long offset(int page, int size) {
        return (long) Math.max(page, 0) * limit(size);
    }

    private static <T> PageResponse<T> page(List<T> content, int page, int size, long total) {
        int safeSize = limit(size);
        return new PageResponse<>(content, Math.max(page, 0), safeSize, total,
                (int) ((total + safeSize - 1) / safeSize));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }
}
