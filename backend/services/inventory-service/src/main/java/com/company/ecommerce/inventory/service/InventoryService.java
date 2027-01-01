package com.company.ecommerce.inventory.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.inventory.entity.MovementType;
import com.company.ecommerce.inventory.entity.Reservation;
import com.company.ecommerce.inventory.entity.ReservationStatus;
import com.company.ecommerce.inventory.entity.Stock;
import com.company.ecommerce.inventory.entity.StockMovement;
import com.company.ecommerce.inventory.event.InventoryEventPublisher;
import com.company.ecommerce.inventory.exception.InsufficientStockException;
import com.company.ecommerce.inventory.repository.ReservationRepository;
import com.company.ecommerce.inventory.repository.StockMovementRepository;
import com.company.ecommerce.inventory.repository.StockRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Stock rules. Correctness comes from single-statement conditional updates in {@link StockRepository}; no Redis
 * lock is involved. All operations are idempotent per order so the saga may retry them safely.
 */
@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final StockRepository stocks;
    private final ReservationRepository reservations;
    private final StockMovementRepository movements;
    private final InventoryEventPublisher events;

    public InventoryService(StockRepository stocks,
                            ReservationRepository reservations,
                            StockMovementRepository movements,
                            InventoryEventPublisher events) {
        this.stocks = stocks;
        this.reservations = reservations;
        this.movements = movements;
        this.events = events;
    }

    /** Creates an empty stock row for a new product (called when ProductCreated arrives). */
    @Transactional
    public void createStockIfAbsent(UUID productId, String sku) {
        if (stocks.createIfAbsent(productId, sku) == 1) {
            record(productId, MovementType.INITIAL, 0, 0, null, "Stock row created", "system");
        }
    }

    /**
     * Reserves every item or none. Items are processed in product-id order so concurrent multi-item orders
     * always lock rows in the same order (no deadlocks).
     *
     * @throws InsufficientStockException if any item cannot be satisfied (the whole transaction rolls back)
     */
    @Transactional
    public void reserve(UUID orderId, List<ReservationItem> items, Duration ttl) {
        if (reservations.existsByOrderId(orderId)) {
            log.info("Order {} already has reservations, ignoring duplicate reserve request", orderId);
            return;
        }
        Map<UUID, Integer> merged = new TreeMap<>();
        for (ReservationItem item : items) {
            if (item.quantity() <= 0) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Quantity must be positive");
            }
            merged.merge(item.productId(), item.quantity(), Integer::sum);
        }

        Instant expiresAt = Instant.now().plus(ttl);
        for (Map.Entry<UUID, Integer> entry : merged.entrySet()) {
            UUID productId = entry.getKey();
            int quantity = entry.getValue();
            if (stocks.reserve(productId, quantity) == 0) {
                throw new InsufficientStockException(productId);
            }
            Reservation reservation = new Reservation();
            reservation.setOrderId(orderId);
            reservation.setProductId(productId);
            reservation.setQuantity(quantity);
            reservation.setExpiresAt(expiresAt);
            reservations.save(reservation);
            record(productId, MovementType.RESERVE, -quantity, quantity, orderId.toString(), null, "saga");
        }
        merged.forEach((productId, quantity) -> alertIfCrossedThreshold(productId, quantity));
    }

    /** Returns reserved stock to available. No active reservation means nothing to do (idempotent). */
    @Transactional
    public void release(UUID orderId) {
        for (Reservation reservation : reservations.findByOrderIdOrderByProductId(orderId)) {
            if (reservation.getStatus() == ReservationStatus.RESERVED) {
                giveBack(reservation, ReservationStatus.RELEASED, MovementType.RELEASE);
            }
        }
    }

    /**
     * Turns reserved stock into a final deduction. Fails if the order has no usable reservation (released or
     * expired), which the saga answers with a payment refund.
     */
    @Transactional
    public void confirm(UUID orderId) {
        List<Reservation> items = reservations.findByOrderIdOrderByProductId(orderId);
        if (items.isEmpty()) {
            throw new BusinessException(ErrorCode.CONFLICT, "No reservation for order " + orderId);
        }
        for (Reservation reservation : items) {
            switch (reservation.getStatus()) {
                case CONFIRMED -> { /* already done: idempotent */ }
                case RESERVED -> {
                    if (stocks.confirm(reservation.getProductId(), reservation.getQuantity()) == 0) {
                        throw new IllegalStateException("Stock row inconsistent for " + reservation.getProductId());
                    }
                    reservation.setStatus(ReservationStatus.CONFIRMED);
                    record(reservation.getProductId(), MovementType.CONFIRM, 0, -reservation.getQuantity(),
                            orderId.toString(), null, "saga");
                }
                default -> throw new BusinessException(ErrorCode.CONFLICT,
                        "Reservation for order " + orderId + " is " + reservation.getStatus());
            }
        }
    }

    /**
     * Puts the goods of a cancelled order back on the shelf. A confirmed reservation was already deducted, so its
     * quantity is added back to available stock; a reservation that was never confirmed is simply released.
     * Idempotent: reservations that are already restocked, released or expired are left alone.
     */
    @Transactional
    public void restock(UUID orderId) {
        for (Reservation reservation : reservations.findByOrderIdOrderByProductId(orderId)) {
            switch (reservation.getStatus()) {
                case CONFIRMED -> {
                    if (stocks.adjust(reservation.getProductId(), reservation.getQuantity()) == 0) {
                        throw new IllegalStateException("Stock row missing for " + reservation.getProductId());
                    }
                    reservation.setStatus(ReservationStatus.RESTOCKED);
                    record(reservation.getProductId(), MovementType.RESTOCK, reservation.getQuantity(), 0,
                            orderId.toString(), "Order cancelled", "saga");
                }
                case RESERVED -> giveBack(reservation, ReservationStatus.RELEASED, MovementType.RELEASE);
                default -> {
                    // already restocked, released or expired: nothing to do
                }
            }
        }
    }

    /** Releases reservations whose payment never arrived. Called periodically by the expiry job. */
    @Transactional
    public int expireOverdue() {
        List<Reservation> overdue = reservations.lockOverdue();
        for (Reservation reservation : overdue) {
            giveBack(reservation, ReservationStatus.EXPIRED, MovementType.EXPIRE);
        }
        return overdue.size();
    }

    @Transactional
    public Stock adjust(UUID productId, int delta, String reason, String actor) {
        if (delta == 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Delta must not be zero");
        }
        if (stocks.adjust(productId, delta) == 0) {
            if (!stocks.existsById(productId)) {
                throw new ResourceNotFoundException("Stock", productId);
            }
            throw new BusinessException(ErrorCode.CONFLICT, "Adjustment would make available stock negative");
        }
        record(productId, MovementType.ADJUSTMENT, delta, 0, null, reason, actor);
        if (delta < 0) {
            alertIfCrossedThreshold(productId, -delta);
        }
        return stocks.findById(productId).orElseThrow();
    }

    @Transactional
    public Stock updateThreshold(UUID productId, int threshold) {
        Stock stock = stocks.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Stock", productId));
        stock.setLowStockThreshold(threshold);
        return stock;
    }

    private void giveBack(Reservation reservation, ReservationStatus newStatus, MovementType movementType) {
        if (stocks.release(reservation.getProductId(), reservation.getQuantity()) == 0) {
            throw new IllegalStateException("Stock row inconsistent for " + reservation.getProductId());
        }
        reservation.setStatus(newStatus);
        record(reservation.getProductId(), movementType, reservation.getQuantity(), -reservation.getQuantity(),
                reservation.getOrderId().toString(), null, "saga");
    }

    /** Publishes LowStockDetected only when this change moved available stock down across the threshold. */
    private void alertIfCrossedThreshold(UUID productId, int decreasedBy) {
        stocks.findById(productId).ifPresent(stock -> {
            boolean nowLow = stock.getAvailable() <= stock.getLowStockThreshold();
            boolean wasLow = stock.getAvailable() + decreasedBy <= stock.getLowStockThreshold();
            if (nowLow && !wasLow) {
                events.publishLowStock(productId, stock.getAvailable(), stock.getLowStockThreshold(),
                        stock.getVersion());
            }
        });
    }

    private void record(UUID productId, MovementType type, int availableDelta, int reservedDelta,
                        String reference, String reason, String actor) {
        StockMovement movement = new StockMovement();
        movement.setProductId(productId);
        movement.setType(type);
        movement.setAvailableDelta(availableDelta);
        movement.setReservedDelta(reservedDelta);
        movement.setReference(reference);
        movement.setReason(reason);
        movement.setActor(actor);
        movements.save(movement);
    }
}
