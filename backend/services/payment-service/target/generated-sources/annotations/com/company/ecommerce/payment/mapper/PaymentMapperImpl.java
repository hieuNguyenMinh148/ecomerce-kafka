package com.company.ecommerce.payment.mapper;

import com.company.ecommerce.payment.dto.response.PaymentResponse;
import com.company.ecommerce.payment.dto.response.PaymentSummaryResponse;
import com.company.ecommerce.payment.dto.response.TransactionResponse;
import com.company.ecommerce.payment.entity.Payment;
import com.company.ecommerce.payment.entity.PaymentStatus;
import com.company.ecommerce.payment.entity.PaymentTransaction;
import com.company.ecommerce.payment.entity.TransactionStatus;
import com.company.ecommerce.payment.entity.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-25T11:42:24+0700",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Amazon.com Inc.)"
)
@Component
public class PaymentMapperImpl implements PaymentMapper {

    @Override
    public PaymentResponse toResponse(Payment payment) {
        if ( payment == null ) {
            return null;
        }

        UUID id = null;
        UUID orderId = null;
        UUID userId = null;
        BigDecimal amount = null;
        String currency = null;
        PaymentStatus status = null;
        String provider = null;
        String providerReference = null;
        String failureReason = null;
        int attempts = 0;
        Instant createdAt = null;
        Instant updatedAt = null;

        id = payment.getId();
        orderId = payment.getOrderId();
        userId = payment.getUserId();
        amount = payment.getAmount();
        currency = payment.getCurrency();
        status = payment.getStatus();
        provider = payment.getProvider();
        providerReference = payment.getProviderReference();
        failureReason = payment.getFailureReason();
        attempts = payment.getAttempts();
        createdAt = payment.getCreatedAt();
        updatedAt = payment.getUpdatedAt();

        PaymentResponse paymentResponse = new PaymentResponse( id, orderId, userId, amount, currency, status, provider, providerReference, failureReason, attempts, createdAt, updatedAt );

        return paymentResponse;
    }

    @Override
    public PaymentSummaryResponse toSummary(Payment payment) {
        if ( payment == null ) {
            return null;
        }

        UUID orderId = null;
        BigDecimal amount = null;
        String currency = null;
        PaymentStatus status = null;
        String failureReason = null;
        Instant createdAt = null;

        orderId = payment.getOrderId();
        amount = payment.getAmount();
        currency = payment.getCurrency();
        status = payment.getStatus();
        failureReason = payment.getFailureReason();
        createdAt = payment.getCreatedAt();

        PaymentSummaryResponse paymentSummaryResponse = new PaymentSummaryResponse( orderId, amount, currency, status, failureReason, createdAt );

        return paymentSummaryResponse;
    }

    @Override
    public TransactionResponse toResponse(PaymentTransaction transaction) {
        if ( transaction == null ) {
            return null;
        }

        TransactionType type = null;
        TransactionStatus status = null;
        BigDecimal amount = null;
        String providerReference = null;
        String errorMessage = null;
        Instant createdAt = null;

        type = transaction.getType();
        status = transaction.getStatus();
        amount = transaction.getAmount();
        providerReference = transaction.getProviderReference();
        errorMessage = transaction.getErrorMessage();
        createdAt = transaction.getCreatedAt();

        TransactionResponse transactionResponse = new TransactionResponse( type, status, amount, providerReference, errorMessage, createdAt );

        return transactionResponse;
    }
}
