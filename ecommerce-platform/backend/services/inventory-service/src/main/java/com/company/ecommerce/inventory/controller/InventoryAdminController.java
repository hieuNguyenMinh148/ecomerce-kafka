package com.company.ecommerce.inventory.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.inventory.dto.request.AdjustStockRequest;
import com.company.ecommerce.inventory.dto.request.ThresholdRequest;
import com.company.ecommerce.inventory.dto.response.MovementResponse;
import com.company.ecommerce.inventory.dto.response.ReservationResponse;
import com.company.ecommerce.inventory.dto.response.StockResponse;
import com.company.ecommerce.inventory.entity.ReservationStatus;
import com.company.ecommerce.inventory.mapper.InventoryMapper;
import com.company.ecommerce.inventory.service.InventoryService;
import com.company.ecommerce.inventory.service.StockQueryService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/inventory")
public class InventoryAdminController {

    private final StockQueryService queries;
    private final InventoryService inventory;
    private final InventoryMapper mapper;

    public InventoryAdminController(StockQueryService queries, InventoryService inventory, InventoryMapper mapper) {
        this.queries = queries;
        this.inventory = inventory;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize(Authz.INVENTORY_READ)
    public PageResponse<StockResponse> list(@RequestParam(required = false) String q,
                                            @RequestParam(defaultValue = "false") boolean lowStock,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size,
                                            @RequestParam(required = false) String sort) {
        return queries.list(q, lowStock, page, size, sort);
    }

    @GetMapping("/reservations")
    @PreAuthorize(Authz.INVENTORY_READ)
    public PageResponse<ReservationResponse> reservations(@RequestParam(required = false) ReservationStatus status,
                                                          @RequestParam(required = false) UUID orderId,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "20") int size) {
        return queries.reservations(status, orderId, page, size);
    }

    @GetMapping("/{productId}")
    @PreAuthorize(Authz.INVENTORY_READ)
    public StockResponse get(@PathVariable UUID productId) {
        return queries.get(productId);
    }

    @GetMapping("/{productId}/movements")
    @PreAuthorize(Authz.INVENTORY_READ)
    public PageResponse<MovementResponse> movements(@PathVariable UUID productId,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return queries.movements(productId, page, size);
    }

    @PostMapping("/{productId}/adjust")
    @PreAuthorize(Authz.INVENTORY_ADJUST)
    public StockResponse adjust(@PathVariable UUID productId, @Valid @RequestBody AdjustStockRequest request) {
        String actor = SecurityUtils.currentUserId().orElse("unknown");
        return mapper.toResponse(inventory.adjust(productId, request.delta(), request.reason(), actor));
    }

    @PatchMapping("/{productId}/threshold")
    @PreAuthorize(Authz.INVENTORY_ADJUST)
    public StockResponse threshold(@PathVariable UUID productId, @Valid @RequestBody ThresholdRequest request) {
        return mapper.toResponse(inventory.updateThreshold(productId, request.threshold()));
    }
}
