package com.company.ecommerce.payment.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.PaymentMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.outbox.InboxRepository;
import com.company.ecommerce.payment.config.PaymentProperties;
import com.company.ecommerce.payment.entity.Payment;
import com.company.ecommerce.payment.entity.PaymentStatus;
import com.company.ecommerce.payment.entity.PaymentTransaction;
import com.company.ecommerce.payment.event.PaymentEventPublisher;
import com.company.ecommerce.payment.provider.ChargeRequest;
import com.company.ecommerce.payment.provider.ChargeResult;
import com.company.ecommerce.payment.provider.PaymentProvider;
import com.company.ecommerce.payment.provider.RefundRequest;
import com.company.ecommerce.payment.provider.RefundResult;
import com.company.ecommerce.payment.repository.PaymentRepository;
import com.company.ecommerce.payment.repository.PaymentTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The payment lifecycle with a stubbed provider, repositories and publisher. No Spring, database or Kafka. */
@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock PaymentRepository payments;
    @Mock PaymentTransactionRepository transactions;
    @Mock PaymentProvider provider;
    @Mock PaymentEventPublisher events;
    @Mock InboxRepository inbox;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);
    private final PaymentProperties props = new PaymentProperties();
    private final UUID orderId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final BigDecimal amount = new BigDecimal("500000");

    private PaymentService service;
    private Payment stored;

    @BeforeEach
    void setUp() {
        service = new PaymentService(payments, transactions, provider, events, inbox, props, clock,
                mock(PlatformTransactionManager.class));
        lenient().when(provider.name()).thenReturn("mock");
        lenient().when(inbox.markProcessed(any(), any())).thenReturn(true);
        lenient().when(payments.saveAndFlush(any(Payment.class))).thenAnswer(i -> {
            Payment payment = i.getArgument(0);
            payment.setId(UUID.randomUUID());
            stored = payment;
            return payment;
        });
        lenient().when(payments.findById(any())).thenAnswer(i -> Optional.ofNullable(stored));
        lenient().when(payments.findByOrderId(orderId)).thenAnswer(i -> Optional.ofNullable(stored));
        lenient().when(payments.findByProviderReference(any())).thenAnswer(i -> Optional.ofNullable(stored));
    }

    private EventEnvelope<Object> command(String type, Object payload) {
        return EventEnvelope.create(type, 1, orderId.toString(), 0, "corr-12345678", null,
                UUID.randomUUID().toString(), payload);
    }

    private EventEnvelope<Object> requestPayment() {
        return command(EventTypes.REQUEST_PAYMENT,
                new PaymentMessages.RequestPayment(orderId, userId, amount, "VND"));
    }

    private Payment existing(PaymentStatus status) {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setOrderId(orderId);
        payment.setUserId(userId);
        payment.setAmount(amount);
        payment.setCurrency("VND");
        payment.setStatus(status);
        payment.setProvider("mock");
        payment.setProviderReference("mock_ch_1");
        stored = payment;
        return payment;
    }

    // ------------------------------------------------------------------ charging

    @Test
    void successfulChargeMarksSucceededAndPublishesPaymentSucceeded() {
        when(provider.charge(any(ChargeRequest.class))).thenReturn(ChargeResult.success("ref-1"));

        service.handleRequestPayment(requestPayment());

        assertThat(stored.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(stored.getProviderReference()).isEqualTo("ref-1");
        verify(events).publish(eq(stored), eq(EventTypes.PAYMENT_SUCCEEDED),
                any(PaymentMessages.PaymentSucceeded.class));
        verify(transactions).save(any(PaymentTransaction.class));
    }

    @Test
    void chargeUsesThePaymentIdAsIdempotencyKey() {
        when(provider.charge(any(ChargeRequest.class))).thenReturn(ChargeResult.success("ref-1"));

        service.handleRequestPayment(requestPayment());

        org.mockito.ArgumentCaptor<ChargeRequest> captor = org.mockito.ArgumentCaptor.forClass(ChargeRequest.class);
        verify(provider).charge(captor.capture());
        assertThat(captor.getValue().idempotencyKey()).isEqualTo(stored.getId().toString());
    }

    @Test
    void declinedChargeMarksFailedAndPublishesPaymentFailed() {
        when(provider.charge(any(ChargeRequest.class))).thenReturn(ChargeResult.declined("ref-1", "no funds"));

        service.handleRequestPayment(requestPayment());

        assertThat(stored.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(stored.getFailureReason()).isEqualTo("no funds");
        verify(events).publish(eq(stored), eq(EventTypes.PAYMENT_FAILED), any(PaymentMessages.PaymentFailed.class));
    }

    @Test
    void pendingChargeWaitsForTheWebhookWithoutAnEvent() {
        when(provider.charge(any(ChargeRequest.class))).thenReturn(ChargeResult.pending("ref-pending"));

        service.handleRequestPayment(requestPayment());

        assertThat(stored.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(stored.getProviderReference()).isEqualTo("ref-pending");
        verify(events, never()).publish(any(), any(), any());
    }

    @Test
    void unreachableProviderLeavesThePaymentPendingForTheRecoveryJob() {
        when(provider.charge(any(ChargeRequest.class))).thenThrow(new IllegalStateException("timeout"));

        service.handleRequestPayment(requestPayment());

        assertThat(stored.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(stored.getProviderReference()).isNull();
        verify(events, never()).publish(any(), any(), any());
    }

    @Test
    void duplicateCommandNeverReachesTheProvider() {
        when(inbox.markProcessed(any(), any())).thenReturn(false);

        service.handleRequestPayment(requestPayment());

        verify(provider, never()).charge(any());
        verify(payments, never()).saveAndFlush(any());
    }

    // ------------------------------------------------------------------ webhook

    @Test
    void webhookConfirmsAPendingPaymentOnlyOnce() {
        Payment payment = existing(PaymentStatus.PENDING);

        service.applyWebhook("mock_ch_1", true, null);
        service.applyWebhook("mock_ch_1", true, null);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        verify(events, org.mockito.Mockito.times(1)).publish(eq(payment), eq(EventTypes.PAYMENT_SUCCEEDED), any());
    }

    @Test
    void webhookFailureFailsThePayment() {
        Payment payment = existing(PaymentStatus.PENDING);

        service.applyWebhook("mock_ch_1", false, "3-D Secure failed");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(events).publish(eq(payment), eq(EventTypes.PAYMENT_FAILED), any(PaymentMessages.PaymentFailed.class));
    }

    // ------------------------------------------------------------------ refunds

    private EventEnvelope<Object> refundCommand() {
        return command(EventTypes.REFUND_PAYMENT, new PaymentMessages.RefundPayment(orderId, "stock unavailable"));
    }

    @Test
    void refundOfASucceededPaymentEndsRefundedAndAnnouncesIt() {
        Payment payment = existing(PaymentStatus.SUCCEEDED);
        when(provider.refund(any(RefundRequest.class))).thenReturn(RefundResult.ok("rf-1"));

        service.handleRefund(refundCommand());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(events).publish(eq(payment), eq(EventTypes.PAYMENT_REFUNDED),
                any(PaymentMessages.PaymentRefunded.class));
    }

    @Test
    void rejectedRefundEndsRefundFailedAndAnnouncesIt() {
        Payment payment = existing(PaymentStatus.SUCCEEDED);
        when(provider.refund(any(RefundRequest.class))).thenReturn(RefundResult.failed("rejected"));

        service.handleRefund(refundCommand());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUND_FAILED);
        verify(events).publish(eq(payment), eq(EventTypes.PAYMENT_REFUND_FAILED),
                any(PaymentMessages.PaymentRefundFailed.class));
    }

    @Test
    void refundWhenNothingWasChargedIsAnImmediateSuccess() {
        stored = null;

        service.handleRefund(refundCommand());

        verify(provider, never()).refund(any());
        verify(events).reply(eq(EventTypes.PAYMENT_REFUNDED), eq(orderId),
                any(PaymentMessages.PaymentRefunded.class), any());
    }

    @Test
    void refundOfAPendingPaymentIsEscalatedInsteadOfGuessing() {
        existing(PaymentStatus.PENDING);

        service.handleRefund(refundCommand());

        verify(provider, never()).refund(any());
        verify(events).reply(eq(EventTypes.PAYMENT_REFUND_FAILED), eq(orderId),
                any(PaymentMessages.PaymentRefundFailed.class), any());
    }

    @Test
    void refundCallThatCannotReachTheProviderStaysRefundingForTheRecoveryJob() {
        Payment payment = existing(PaymentStatus.SUCCEEDED);
        when(provider.refund(any(RefundRequest.class))).thenThrow(new IllegalStateException("timeout"));

        service.handleRefund(refundCommand());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDING);
        verify(events, never()).publish(any(), any(), any());
    }

    @Test
    void adminCanRefundOnlySucceededPayments() {
        Payment payment = existing(PaymentStatus.FAILED);

        assertThatThrownBy(() -> service.adminRefund(payment.getId(), "customer return"))
                .isInstanceOf(BusinessException.class);
        verify(provider, never()).refund(any());
    }

    // ------------------------------------------------------------------ recovery

    @Test
    void stuckPaymentWithAttemptsLeftIsClaimedAndChargedAgain() {
        Payment payment = existing(PaymentStatus.PENDING);
        payment.setProviderReference(null);
        payment.setAttempts(1);
        when(payments.findStuck(any(Instant.class), any())).thenReturn(List.of(payment));
        when(payments.claim(eq(payment.getId()), any(Instant.class))).thenReturn(1);
        when(provider.charge(any(ChargeRequest.class))).thenReturn(ChargeResult.success("ref-9"));

        service.recoverStuck();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
    }

    @Test
    void paymentClaimedByAnotherInstanceIsLeftAlone() {
        Payment payment = existing(PaymentStatus.PENDING);
        payment.setProviderReference(null);
        when(payments.findStuck(any(Instant.class), any())).thenReturn(List.of(payment));
        when(payments.claim(eq(payment.getId()), any(Instant.class))).thenReturn(0);

        service.recoverStuck();

        verify(provider, never()).charge(any());
    }

    @Test
    void paymentThatUsedAllAttemptsIsFailedSoTheSagaCanCompensate() {
        Payment payment = existing(PaymentStatus.PENDING);
        payment.setProviderReference(null);
        payment.setAttempts(props.getMaxChargeAttempts());
        when(payments.findStuck(any(Instant.class), any())).thenReturn(List.of(payment));

        service.recoverStuck();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(events).publish(eq(payment), eq(EventTypes.PAYMENT_FAILED), any(PaymentMessages.PaymentFailed.class));
        verify(provider, never()).charge(any());
    }
}
