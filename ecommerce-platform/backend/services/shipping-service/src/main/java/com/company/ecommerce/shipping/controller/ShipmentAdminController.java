package com.company.ecommerce.shipping.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.shipping.dto.request.UpdateShipmentStatusRequest;
import com.company.ecommerce.shipping.dto.response.ShipmentDetailResponse;
import com.company.ecommerce.shipping.dto.response.ShipmentResponse;
import com.company.ecommerce.shipping.entity.ShipmentStatus;
import com.company.ecommerce.shipping.service.ShipmentQueryService;
import com.company.ecommerce.shipping.service.ShipmentService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/shipments")
public class ShipmentAdminController {

    private final ShipmentQueryService queries;
    private final ShipmentService shipmentService;

    public ShipmentAdminController(ShipmentQueryService queries, ShipmentService shipmentService) {
        this.queries = queries;
        this.shipmentService = shipmentService;
    }

    @GetMapping
    @PreAuthorize(Authz.SHIPPING_READ)
    public PageResponse<ShipmentResponse> list(
            @RequestParam(required = false) ShipmentStatus status,
            @RequestParam(required = false) UUID orderId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return queries.list(status, orderId, from, to, page, size, sort);
    }

    @GetMapping("/{id}")
    @PreAuthorize(Authz.SHIPPING_READ)
    public ShipmentDetailResponse get(@PathVariable UUID id) {
        return queries.get(id);
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize(Authz.SHIPPING_READ)
    public ShipmentDetailResponse byOrder(@PathVariable UUID orderId) {
        return queries.getByOrder(orderId);
    }

    /** Records the next tracking step (picked up, in transit, delivered, ...). Invalid jumps answer 409. */
    @PatchMapping("/{id}/status")
    @PreAuthorize(Authz.SHIPPING_UPDATE)
    public ShipmentDetailResponse updateStatus(@PathVariable UUID id,
                                               @Valid @RequestBody UpdateShipmentStatusRequest request) {
        String actor = SecurityUtils.currentUserId().orElse("unknown");
        shipmentService.updateStatus(id, request.status(), request.location(), request.description(), actor);
        return queries.get(id);
    }
}
