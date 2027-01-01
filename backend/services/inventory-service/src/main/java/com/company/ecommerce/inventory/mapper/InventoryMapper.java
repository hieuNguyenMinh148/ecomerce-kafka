package com.company.ecommerce.inventory.mapper;

import com.company.ecommerce.inventory.dto.response.MovementResponse;
import com.company.ecommerce.inventory.dto.response.ReservationResponse;
import com.company.ecommerce.inventory.dto.response.StockResponse;
import com.company.ecommerce.inventory.entity.Reservation;
import com.company.ecommerce.inventory.entity.Stock;
import com.company.ecommerce.inventory.entity.StockMovement;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface InventoryMapper {

    StockResponse toResponse(Stock stock);

    MovementResponse toResponse(StockMovement movement);

    ReservationResponse toResponse(Reservation reservation);
}
