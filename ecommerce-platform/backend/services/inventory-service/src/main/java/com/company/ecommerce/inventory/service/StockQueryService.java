package com.company.ecommerce.inventory.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.web.Like;
import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.inventory.dto.response.AvailabilityResponse;
import com.company.ecommerce.inventory.dto.response.MovementResponse;
import com.company.ecommerce.inventory.dto.response.ReservationResponse;
import com.company.ecommerce.inventory.dto.response.StockResponse;
import com.company.ecommerce.inventory.entity.Reservation;
import com.company.ecommerce.inventory.entity.ReservationStatus;
import com.company.ecommerce.inventory.entity.Stock;
import com.company.ecommerce.inventory.mapper.InventoryMapper;
import com.company.ecommerce.inventory.repository.ReservationRepository;
import com.company.ecommerce.inventory.repository.StockMovementRepository;
import com.company.ecommerce.inventory.repository.StockRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Read side for the admin portal and for public availability checks. */
@Service
@Transactional(readOnly = true)
public class StockQueryService {

    private static final Set<String> STOCK_SORT = Set.of("available", "reserved", "updatedAt", "sku");
    private static final Set<String> MOVEMENT_SORT = Set.of("createdAt");
    private static final Set<String> RESERVATION_SORT = Set.of("createdAt", "expiresAt");
    private static final int MAX_AVAILABILITY_IDS = 100;

    private final StockRepository stocks;
    private final ReservationRepository reservations;
    private final StockMovementRepository movements;
    private final InventoryMapper mapper;

    public StockQueryService(StockRepository stocks,
                             ReservationRepository reservations,
                             StockMovementRepository movements,
                             InventoryMapper mapper) {
        this.stocks = stocks;
        this.reservations = reservations;
        this.movements = movements;
        this.mapper = mapper;
    }

    public PageResponse<StockResponse> list(String query, boolean lowStockOnly, int page, int size, String sort) {
        Pageable pageable = PageRequests.of(page, size, sort, STOCK_SORT, "updatedAt");
        Specification<Stock> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query != null && !query.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("sku")), Like.contains(query), Like.ESCAPE));
            }
            if (lowStockOnly) {
                predicates.add(cb.lessThanOrEqualTo(root.<Integer>get("available"),
                        root.<Integer>get("lowStockThreshold")));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return PageResponse.of(stocks.findAll(spec, pageable).map(mapper::toResponse));
    }

    public StockResponse get(UUID productId) {
        return mapper.toResponse(stocks.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Stock", productId)));
    }

    public PageResponse<MovementResponse> movements(UUID productId, int page, int size) {
        Pageable pageable = PageRequests.of(page, size, null, MOVEMENT_SORT, "createdAt");
        return PageResponse.of(movements.findByProductId(productId, pageable).map(mapper::toResponse));
    }

    public PageResponse<ReservationResponse> reservations(ReservationStatus status, UUID orderId,
                                                          int page, int size) {
        Pageable pageable = PageRequests.of(page, size, null, RESERVATION_SORT, "createdAt");
        Page<Reservation> result;
        if (orderId != null) {
            result = reservations.findByOrderId(orderId, pageable);
        } else if (status != null) {
            result = reservations.findByStatus(status, pageable);
        } else {
            result = reservations.findAll(pageable);
        }
        return PageResponse.of(result.map(mapper::toResponse));
    }

    /** Public: how many units can be bought right now. Unknown products are reported as 0. */
    public List<AvailabilityResponse> availability(Set<UUID> ids) {
        if (ids.size() > MAX_AVAILABILITY_IDS) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "At most " + MAX_AVAILABILITY_IDS + " ids per request");
        }
        return stocks.findAllById(ids).stream()
                .map(stock -> new AvailabilityResponse(stock.getProductId(), stock.getAvailable()))
                .toList();
    }
}
