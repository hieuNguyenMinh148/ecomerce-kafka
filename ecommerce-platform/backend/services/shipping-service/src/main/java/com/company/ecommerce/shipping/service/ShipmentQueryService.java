package com.company.ecommerce.shipping.service;

import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.shipping.dto.response.PublicTrackingResponse;
import com.company.ecommerce.shipping.dto.response.ShipmentDetailResponse;
import com.company.ecommerce.shipping.dto.response.ShipmentEventResponse;
import com.company.ecommerce.shipping.dto.response.ShipmentResponse;
import com.company.ecommerce.shipping.entity.Shipment;
import com.company.ecommerce.shipping.entity.ShipmentStatus;
import com.company.ecommerce.shipping.mapper.ShippingMapper;
import com.company.ecommerce.shipping.repository.ShipmentEventRepository;
import com.company.ecommerce.shipping.repository.ShipmentRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class ShipmentQueryService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "status", "estimatedDelivery");

    private final ShipmentRepository shipments;
    private final ShipmentEventRepository trackingEvents;
    private final ShippingMapper mapper;

    public ShipmentQueryService(ShipmentRepository shipments,
                                ShipmentEventRepository trackingEvents,
                                ShippingMapper mapper) {
        this.shipments = shipments;
        this.trackingEvents = trackingEvents;
        this.mapper = mapper;
    }

    public PageResponse<ShipmentResponse> list(ShipmentStatus status, UUID orderId, Instant from, Instant to,
                                               int page, int size, String sort) {
        Pageable pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt");
        Specification<Shipment> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (orderId != null) {
                predicates.add(cb.equal(root.get("orderId"), orderId));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.<Instant>get("createdAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return PageResponse.of(shipments.findAll(spec, pageable).map(mapper::toResponse));
    }

    public ShipmentDetailResponse get(UUID shipmentId) {
        return detail(shipments.findById(shipmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment", shipmentId)));
    }

    public ShipmentDetailResponse getByOrder(UUID orderId) {
        return detail(shipments.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment for order", orderId)));
    }

    /** A customer only sees the shipment of their own order; another user's order id answers 404. */
    public ShipmentDetailResponse getForUser(UUID userId, UUID orderId) {
        return detail(shipments.findByOrderId(orderId)
                .filter(shipment -> shipment.getUserId().equals(userId))
                .orElseThrow(() -> new ResourceNotFoundException("Shipment for order", orderId)));
    }

    public PublicTrackingResponse track(String trackingNumber) {
        Shipment shipment = shipments.findByTrackingNumber(trackingNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment", trackingNumber));
        return new PublicTrackingResponse(shipment.getTrackingNumber(), shipment.getStatus(),
                shipment.getEstimatedDelivery(), timeline(shipment));
    }

    private ShipmentDetailResponse detail(Shipment shipment) {
        return new ShipmentDetailResponse(mapper.toResponse(shipment), timeline(shipment));
    }

    private List<ShipmentEventResponse> timeline(Shipment shipment) {
        return trackingEvents.findByShipmentIdOrderByCreatedAtAscIdAsc(shipment.getId()).stream()
                .map(mapper::toResponse).toList();
    }
}
