package com.company.ecommerce.shipping.mapper;

import com.company.ecommerce.shipping.dto.response.RateResponse;
import com.company.ecommerce.shipping.dto.response.ShipmentEventResponse;
import com.company.ecommerce.shipping.dto.response.ShipmentResponse;
import com.company.ecommerce.shipping.entity.Shipment;
import com.company.ecommerce.shipping.entity.ShipmentEvent;
import com.company.ecommerce.shipping.entity.ShipmentStatus;
import com.company.ecommerce.shipping.entity.ShippingRate;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-25T11:42:34+0700",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Amazon.com Inc.)"
)
@Component
public class ShippingMapperImpl implements ShippingMapper {

    @Override
    public ShipmentResponse toResponse(Shipment shipment) {
        if ( shipment == null ) {
            return null;
        }

        UUID id = null;
        UUID orderId = null;
        UUID userId = null;
        ShipmentStatus status = null;
        String trackingNumber = null;
        String carrier = null;
        String recipientName = null;
        String phone = null;
        String addressLine = null;
        String ward = null;
        String district = null;
        String province = null;
        int itemCount = 0;
        LocalDate estimatedDelivery = null;
        Instant createdAt = null;
        Instant updatedAt = null;

        id = shipment.getId();
        orderId = shipment.getOrderId();
        userId = shipment.getUserId();
        status = shipment.getStatus();
        trackingNumber = shipment.getTrackingNumber();
        carrier = shipment.getCarrier();
        recipientName = shipment.getRecipientName();
        phone = shipment.getPhone();
        addressLine = shipment.getAddressLine();
        ward = shipment.getWard();
        district = shipment.getDistrict();
        province = shipment.getProvince();
        itemCount = shipment.getItemCount();
        estimatedDelivery = shipment.getEstimatedDelivery();
        createdAt = shipment.getCreatedAt();
        updatedAt = shipment.getUpdatedAt();

        ShipmentResponse shipmentResponse = new ShipmentResponse( id, orderId, userId, status, trackingNumber, carrier, recipientName, phone, addressLine, ward, district, province, itemCount, estimatedDelivery, createdAt, updatedAt );

        return shipmentResponse;
    }

    @Override
    public ShipmentEventResponse toResponse(ShipmentEvent event) {
        if ( event == null ) {
            return null;
        }

        ShipmentStatus status = null;
        String description = null;
        String location = null;
        Instant createdAt = null;

        status = event.getStatus();
        description = event.getDescription();
        location = event.getLocation();
        createdAt = event.getCreatedAt();

        ShipmentEventResponse shipmentEventResponse = new ShipmentEventResponse( status, description, location, createdAt );

        return shipmentEventResponse;
    }

    @Override
    public RateResponse toResponse(ShippingRate rate) {
        if ( rate == null ) {
            return null;
        }

        String province = null;
        BigDecimal baseFee = null;
        int estimatedDays = 0;
        Instant updatedAt = null;

        province = rate.getProvince();
        baseFee = rate.getBaseFee();
        estimatedDays = rate.getEstimatedDays();
        updatedAt = rate.getUpdatedAt();

        RateResponse rateResponse = new RateResponse( province, baseFee, estimatedDays, updatedAt );

        return rateResponse;
    }
}
