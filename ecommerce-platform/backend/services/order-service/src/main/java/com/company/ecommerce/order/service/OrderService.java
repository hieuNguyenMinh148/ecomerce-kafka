package com.company.ecommerce.order.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.OrderCreated;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.order.client.ProductClient;
import com.company.ecommerce.order.client.ProductInfo;
import com.company.ecommerce.order.dto.request.CreateOrderRequest;
import com.company.ecommerce.order.dto.request.OrderItemRequest;
import com.company.ecommerce.order.dto.response.OrderDetailResponse;
import com.company.ecommerce.order.dto.response.OrderResponse;
import com.company.ecommerce.order.dto.response.StatusHistoryResponse;
import com.company.ecommerce.order.entity.Order;
import com.company.ecommerce.order.entity.OrderItem;
import com.company.ecommerce.order.entity.OrderStatus;
import com.company.ecommerce.order.entity.OrderStatusHistory;
import com.company.ecommerce.order.entity.ShippingAddress;
import com.company.ecommerce.order.mapper.OrderMapper;
import com.company.ecommerce.order.repository.OrderRepository;
import com.company.ecommerce.order.repository.OrderSpecifications;
import com.company.ecommerce.order.repository.OrderStatusHistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Order creation and queries.
 *
 * <p>Creation never talks to Kafka directly: the order, its first status entry and the {@code OrderCreated} outbox
 * row commit in one transaction; the outbox relay publishes afterwards and the saga (Phase 4) takes over.
 * The REST call to product-service happens <em>before</em> the transaction so no database connection is held while
 * waiting for the network.</p>
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final Set<String> SORTABLE = Set.of("createdAt", "total", "status");

    private record PricedItem(ProductInfo product, int quantity) {
    }

    private final OrderRepository orders;
    private final OrderStatusHistoryRepository history;
    private final ProductClient products;
    private final ShippingFeeCalculator shippingFees;
    private final OrderMapper mapper;
    private final OutboxPublisher outbox;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    public OrderService(OrderRepository orders,
                        OrderStatusHistoryRepository history,
                        ProductClient products,
                        ShippingFeeCalculator shippingFees,
                        OrderMapper mapper,
                        OutboxPublisher outbox,
                        PlatformTransactionManager transactionManager) {
        this.orders = orders;
        this.history = history;
        this.products = products;
        this.shippingFees = shippingFees;
        this.mapper = mapper;
        this.outbox = outbox;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    /**
     * Idempotent per (user, key): a retry with the same key returns the order created the first time, even when
     * two identical requests race (the unique constraint decides the winner).
     */
    public OrderResponse create(UUID userId, String idempotencyKey, CreateOrderRequest request) {
        OrderResponse replay = findByKey(userId, idempotencyKey);
        if (replay != null) {
            return replay;
        }

        List<PricedItem> priced = priceItems(request.items());
        try {
            return writeTx.execute(status -> persist(userId, idempotencyKey, request, priced));
        } catch (DataIntegrityViolationException e) {
            OrderResponse winner = findByKey(userId, idempotencyKey);
            if (winner != null) {
                log.info("Concurrent duplicate order request for key {}, returning the first order", idempotencyKey);
                return winner;
            }
            throw e;
        }
    }

    public OrderDetailResponse getForUser(UUID userId, UUID orderId) {
        return readTx.execute(status -> {
            Order order = orders.findById(orderId)
                    .filter(found -> found.getUserId().equals(userId))
                    .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
            return detail(order);
        });
    }

    public OrderDetailResponse getAny(UUID orderId) {
        return readTx.execute(status -> detail(orders.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId))));
    }

    public PageResponse<OrderResponse> listForUser(UUID userId, OrderStatus status,
                                                   int page, int size, String sort) {
        Pageable pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt");
        return readTx.execute(tx -> PageResponse.of(
                orders.findAll(OrderSpecifications.filter(userId, status, null, null), pageable)
                        .map(mapper::toResponse)));
    }

    public PageResponse<OrderResponse> listAll(UUID userId, OrderStatus status, Instant from, Instant to,
                                               int page, int size, String sort) {
        Pageable pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt");
        return readTx.execute(tx -> PageResponse.of(
                orders.findAll(OrderSpecifications.filter(userId, status, from, to), pageable)
                        .map(mapper::toResponse)));
    }

    private OrderResponse findByKey(UUID userId, String idempotencyKey) {
        return readTx.execute(status -> orders.findByUserIdAndIdempotencyKey(userId, idempotencyKey)
                .map(mapper::toResponse).orElse(null));
    }

    private OrderDetailResponse detail(Order order) {
        List<StatusHistoryResponse> timeline = history.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId()).stream()
                .map(mapper::toResponse).toList();
        return new OrderDetailResponse(mapper.toResponse(order), timeline);
    }

    /** Validates every line against the live catalog and snapshots the current prices. */
    private List<PricedItem> priceItems(List<OrderItemRequest> requested) {
        Map<UUID, Integer> merged = new LinkedHashMap<>();
        for (OrderItemRequest item : requested) {
            merged.merge(item.productId(), item.quantity(), Integer::sum);
        }
        Map<UUID, ProductInfo> catalog = products.fetchActive(merged.keySet());

        List<PricedItem> priced = new ArrayList<>();
        for (Map.Entry<UUID, Integer> line : merged.entrySet()) {
            ProductInfo product = catalog.get(line.getKey());
            if (product == null) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "Product is not available: " + line.getKey());
            }
            if (line.getValue() > 99) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "At most 99 units of one product per order");
            }
            priced.add(new PricedItem(product, line.getValue()));
        }
        return priced;
    }

    private OrderResponse persist(UUID userId, String idempotencyKey, CreateOrderRequest request,
                                  List<PricedItem> priced) {
        String currency = priced.get(0).product().currency();
        Order order = new Order();
        order.setUserId(userId);
        order.setIdempotencyKey(idempotencyKey);
        order.setStatus(OrderStatus.PENDING);
        order.setCurrency(currency);
        order.setNote(request.note());
        order.setShippingAddress(mapper.toEntity(request.shippingAddress()));

        BigDecimal subtotal = BigDecimal.ZERO;
        for (PricedItem line : priced) {
            if (!currency.equals(line.product().currency())) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "All products in one order must use the same currency");
            }
            BigDecimal lineTotal = line.product().price().multiply(BigDecimal.valueOf(line.quantity()));
            OrderItem item = new OrderItem();
            item.setProductId(line.product().id());
            item.setSku(line.product().sku());
            item.setProductName(line.product().name());
            item.setUnitPrice(line.product().price());
            item.setQuantity(line.quantity());
            item.setLineTotal(lineTotal);
            order.addItem(item);
            subtotal = subtotal.add(lineTotal);
        }
        ShippingAddress address = order.getShippingAddress();
        BigDecimal shippingFee = shippingFees.calculate(address, subtotal, currency);
        order.setSubtotal(subtotal);
        order.setShippingFee(shippingFee);
        order.setTotal(subtotal.add(shippingFee));

        orders.saveAndFlush(order);

        OrderStatusHistory entry = new OrderStatusHistory();
        entry.setOrderId(order.getId());
        entry.setToStatus(OrderStatus.PENDING);
        entry.setReason("Order placed");
        entry.setActor(userId.toString());
        history.save(entry);

        publishOrderCreated(order);
        return mapper.toResponse(order);
    }

    private void publishOrderCreated(Order order) {
        List<OrderCreated.Item> items = order.getItems().stream()
                .map(i -> new OrderCreated.Item(i.getProductId(), i.getSku(), i.getProductName(),
                        i.getQuantity(), i.getUnitPrice()))
                .toList();
        ShippingAddress delivery = order.getShippingAddress();
        OrderCreated.ShippingAddress address = new OrderCreated.ShippingAddress(delivery.getRecipientName(),
                delivery.getPhone(), delivery.getAddressLine(), delivery.getWard(), delivery.getDistrict(),
                delivery.getProvince());
        String id = order.getId().toString();
        EventEnvelope<OrderCreated> envelope = EventEnvelope.create(
                EventTypes.ORDER_CREATED, 1, id, order.getVersion(), OutboxPublisher.currentCorrelationId(),
                null, null,
                new OrderCreated(order.getId(), order.getUserId(), order.getCurrency(), order.getTotal(),
                        order.getShippingFee(), items, address));
        outbox.publish(new OutboxMessage(Topics.ORDER_EVENTS, "Order", id, id, envelope));
    }
}
