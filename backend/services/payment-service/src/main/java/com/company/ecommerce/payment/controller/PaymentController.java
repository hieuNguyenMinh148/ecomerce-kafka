package com.company.ecommerce.payment.controller;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.payment.dto.request.WebhookPayload;
import com.company.ecommerce.payment.dto.response.PaymentSummaryResponse;
import com.company.ecommerce.payment.security.WebhookSignatureVerifier;
import com.company.ecommerce.payment.service.PaymentQueryService;
import com.company.ecommerce.payment.service.PaymentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentQueryService queries;
    private final PaymentService paymentService;
    private final WebhookSignatureVerifier verifier;
    private final ObjectMapper mapper;

    public PaymentController(PaymentQueryService queries,
                             PaymentService paymentService,
                             WebhookSignatureVerifier verifier,
                             ObjectMapper mapper) {
        this.queries = queries;
        this.paymentService = paymentService;
        this.verifier = verifier;
        this.mapper = mapper;
    }

    /** "Payment result" for the customer: the status of the payment of one of their own orders. */
    @GetMapping("/orders/{orderId}")
    public PaymentSummaryResponse mine(@PathVariable UUID orderId) {
        return queries.getForUser(SecurityUtils.requireUserId(), orderId);
    }

    /**
     * Callback from the payment provider. No JWT: the HMAC signature of the raw body authenticates the caller.
     * The signature is checked on the exact bytes received, before anything is parsed.
     */
    @PostMapping("/webhook/mock")
    public ResponseEntity<Void> mockWebhook(
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody byte[] body) {
        if (!verifier.isConfigured()) {
            return ResponseEntity.status(503).build();
        }
        if (!verifier.isValid(body, signature)) {
            return ResponseEntity.status(401).build();
        }
        WebhookPayload payload;
        try {
            payload = mapper.readValue(body, WebhookPayload.class);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Malformed webhook body");
        }
        if (payload.providerReference() == null || payload.status() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "providerReference and status are required");
        }
        paymentService.applyWebhook(payload.providerReference(),
                "SUCCEEDED".equalsIgnoreCase(payload.status()), payload.reason());
        return ResponseEntity.noContent().build();
    }
}
