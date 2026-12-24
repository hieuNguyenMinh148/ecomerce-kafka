package com.company.ecommerce.shipping.controller;

import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.shipping.dto.response.PublicTrackingResponse;
import com.company.ecommerce.shipping.dto.response.QuoteResponse;
import com.company.ecommerce.shipping.dto.response.ShipmentDetailResponse;
import com.company.ecommerce.shipping.service.ShipmentQueryService;
import com.company.ecommerce.shipping.service.ShippingFeeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class ShippingController {

    private final ShippingFeeService fees;
    private final ShipmentQueryService queries;

    public ShippingController(ShippingFeeService fees, ShipmentQueryService queries) {
        this.fees = fees;
        this.queries = queries;
    }

    /** Public: used by checkout and by order-service when it prices an order. */
    @GetMapping("/shipping/quote")
    public QuoteResponse quote(@RequestParam String province,
                               @RequestParam(defaultValue = "0") BigDecimal subtotal) {
        ShippingFeeService.Quote quote = fees.quote(province, subtotal);
        return new QuoteResponse(quote.fee(), "VND", quote.estimatedDays(), quote.freeShipping());
    }

    /** Public tracking by tracking number: status and timeline only. */
    @GetMapping("/shipping/track/{trackingNumber}")
    public PublicTrackingResponse track(@PathVariable String trackingNumber) {
        return queries.track(trackingNumber);
    }

    /** Delivery tracking for the customer's own order. */
    @GetMapping("/shipments/orders/{orderId}")
    public ShipmentDetailResponse mine(@PathVariable UUID orderId) {
        return queries.getForUser(SecurityUtils.requireUserId(), orderId);
    }
}
