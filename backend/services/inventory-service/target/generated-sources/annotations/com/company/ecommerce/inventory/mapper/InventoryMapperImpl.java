package com.company.ecommerce.inventory.mapper;

import com.company.ecommerce.inventory.dto.response.MovementResponse;
import com.company.ecommerce.inventory.dto.response.ReservationResponse;
import com.company.ecommerce.inventory.dto.response.StockResponse;
import com.company.ecommerce.inventory.entity.MovementType;
import com.company.ecommerce.inventory.entity.Reservation;
import com.company.ecommerce.inventory.entity.ReservationStatus;
import com.company.ecommerce.inventory.entity.Stock;
import com.company.ecommerce.inventory.entity.StockMovement;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-25T11:41:35+0700",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Amazon.com Inc.)"
)
@Component
public class InventoryMapperImpl implements InventoryMapper {

    @Override
    public StockResponse toResponse(Stock stock) {
        if ( stock == null ) {
            return null;
        }

        UUID productId = null;
        String sku = null;
        int available = 0;
        int reserved = 0;
        int lowStockThreshold = 0;
        boolean lowStock = false;
        Instant updatedAt = null;

        productId = stock.getProductId();
        sku = stock.getSku();
        available = stock.getAvailable();
        reserved = stock.getReserved();
        lowStockThreshold = stock.getLowStockThreshold();
        lowStock = stock.isLowStock();
        updatedAt = stock.getUpdatedAt();

        StockResponse stockResponse = new StockResponse( productId, sku, available, reserved, lowStockThreshold, lowStock, updatedAt );

        return stockResponse;
    }

    @Override
    public MovementResponse toResponse(StockMovement movement) {
        if ( movement == null ) {
            return null;
        }

        Long id = null;
        MovementType type = null;
        int availableDelta = 0;
        int reservedDelta = 0;
        String reference = null;
        String reason = null;
        String actor = null;
        Instant createdAt = null;

        id = movement.getId();
        type = movement.getType();
        availableDelta = movement.getAvailableDelta();
        reservedDelta = movement.getReservedDelta();
        reference = movement.getReference();
        reason = movement.getReason();
        actor = movement.getActor();
        createdAt = movement.getCreatedAt();

        MovementResponse movementResponse = new MovementResponse( id, type, availableDelta, reservedDelta, reference, reason, actor, createdAt );

        return movementResponse;
    }

    @Override
    public ReservationResponse toResponse(Reservation reservation) {
        if ( reservation == null ) {
            return null;
        }

        UUID id = null;
        UUID orderId = null;
        UUID productId = null;
        int quantity = 0;
        ReservationStatus status = null;
        Instant expiresAt = null;
        Instant createdAt = null;

        id = reservation.getId();
        orderId = reservation.getOrderId();
        productId = reservation.getProductId();
        quantity = reservation.getQuantity();
        status = reservation.getStatus();
        expiresAt = reservation.getExpiresAt();
        createdAt = reservation.getCreatedAt();

        ReservationResponse reservationResponse = new ReservationResponse( id, orderId, productId, quantity, status, expiresAt, createdAt );

        return reservationResponse;
    }
}
