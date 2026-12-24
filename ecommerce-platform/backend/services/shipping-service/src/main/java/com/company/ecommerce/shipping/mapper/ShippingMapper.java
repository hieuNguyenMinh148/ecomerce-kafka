package com.company.ecommerce.shipping.mapper;

import com.company.ecommerce.shipping.dto.response.RateResponse;
import com.company.ecommerce.shipping.dto.response.ShipmentEventResponse;
import com.company.ecommerce.shipping.dto.response.ShipmentResponse;
import com.company.ecommerce.shipping.entity.Shipment;
import com.company.ecommerce.shipping.entity.ShipmentEvent;
import com.company.ecommerce.shipping.entity.ShippingRate;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ShippingMapper {

    ShipmentResponse toResponse(Shipment shipment);

    ShipmentEventResponse toResponse(ShipmentEvent event);

    RateResponse toResponse(ShippingRate rate);
}
