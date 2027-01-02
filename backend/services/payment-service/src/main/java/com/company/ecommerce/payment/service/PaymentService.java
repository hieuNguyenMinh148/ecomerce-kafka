package com.company.ecommerce.payment.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.PaymentMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.outbox.InboxRepository;
import com.company.ecommerce.payment.config.PaymentProperties;
import com.company.ecommerce.payment.entity.Payment;
import com.company.ecommerce.payment.entity.PaymentStatus;
import com.company.ecommerce.payment.entity.PaymentTransaction;
import com.company.ecommerce.payment.entity.TransactionStatus;
import com.company.ecommerce.payment.entity.TransactionType;
import com.company.ecommerce.payment.event.PaymentEventPublisher;
import com.company.ecommerce.payment.provider.ChargeRequest;
import com.company.ecommerce.payment.provider.ChargeResult;
import com.company.ecommerce.payment.provider.PaymentProvider;
import com.company.ecommerce.payment.provider.RefundRequest;
import com.company.ecommerce.payment.provider.RefundResult;
import com.company.ecommerce.payment.repository.PaymentRepository;
import com.company.ecommerce.payment.repository.PaymentTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Payment processing.
 *
 * <p><b>Money moves outside the database transaction, never inside it.</b> A provider call cannot be rolled back, so
 * every operation is split in three steps: (1) a short transaction records the intent and the inbox row and commits;
 * (2) the provider is called with an idempotency key (the payment id); (3) a second transaction records the answer
 * and writes the outbox event. If the process dies between steps 1 and 3 the payment stays PENDING/REFUNDING and
 * {@link #recoverStuck()} drives it again; the idempotency key guarantees the customer is never charged twice.</p>
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    public static final String CONSUMER = "payment-service.payment-commands";

    private final PaymentRepository payments;
    private final PaymentTransactionRepository transactions;
    private final PaymentProvider provider;
    private final PaymentEventPublisher events;
    private final InboxRepository inbox;
    private final PaymentProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRepository payments,
                          PaymentTransactionRepository transactions,
                          PaymentProvider provider,
                          PaymentEventPublisher events,
                          InboxRepository inbox,
                          PaymentProperties props,
                          Clock clock,
                          PlatformTransactionManager transactionManager) {
        this.payments = payments;
        this.transactions = transactions;
        this.provider = provider;
        this.events = events;
        this.inbox = inbox;
        this.props = props;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------------ commands from the saga

    public void handleRequestPayment(EventEnvelope<?> command) {
        PaymentMessages.RequestPayment request = command.payloadAs(PaymentMessages.RequestPayment.class);
        UUID paymentId = tx.execute(status -> {
            if (!inbox.markProcessed(CONSUMER, command.eventId())) {
                return null;
            }
            if (payments.findByOrderId(request.orderId()).isPresent()) {
                log.warn("Order {} already has a payment, ignoring another RequestPayment", request.orderId());
                return null;
            }
            Payment payment = new Payment();
            payment.setOrderId(request.orderId());
            payment.setUserId(request.userId());
            payment.setAmount(request.amount());
            payment.setCurrency(request.currency());
            payment.setProvider(provider.name());
            payment.setStatus(PaymentStatus.PENDING);
            payment.setAttempts(1);
            payment.setSagaId(command.sagaId());
            payment.setCorrelationId(command.correlationId());
            payments.saveAndFlush(payment);
            return payment.getId();
        });
        if (paymentId != null) {
            charge(paymentId);
        }
    }

    public void handleRefund(EventEnvelope<?> command) {
        PaymentMessages.RefundPayment request = command.payloadAs(PaymentMessages.RefundPayment.class);
        UUID toRefund = tx.execute(status -> {
            if (!inbox.markProcessed(CONSUMER, command.eventId())) {
                return null;
            }
            Payment payment = payments.findByOrderId(request.orderId()).orElse(null);
            if (payment == null || payment.getStatus() == PaymentStatus.FAILED
                    || payment.getStatus() == PaymentStatus.REFUNDED) {
                // Nothing was ever taken (or it was already returned): the goal of the refund is met.
                events.reply(EventTypes.PAYMENT_REFUNDED, request.orderId(),
                        new PaymentMessages.PaymentRefunded(request.orderId(),
                                payment == null ? null : payment.getId()), command);
                return null;
            }
            if (payment.getStatus() == PaymentStatus.PENDING) {
                events.reply(EventTypes.PAYMENT_REFUND_FAILED, request.orderId(),
                        new PaymentMessages.PaymentRefundFailed(request.orderId(),
                                "Payment is still pending at the provider; reconcile manually"), command);
                return null;
            }
            beginRefund(payment);
            return payment.getId();
        });
        if (toRefund != null) {
            executeRefund(toRefund, request.reason());
        }
    }

    // ------------------------------------------------------------------ provider calls (outside transactions)

    /** Calls the provider for a PENDING payment that has no provider reference yet, then records the answer. */
    public void charge(UUID paymentId) {
        ChargeRequest request = tx.execute(status -> {
            Payment payment = payments.findById(paymentId).orElseThrow();
            if (payment.getStatus() != PaymentStatus.PENDING || payment.getProviderReference() != null) {
                return null;
            }
            return new ChargeRequest(payment.getId(), payment.getOrderId(), payment.getAmount(),
                    payment.getCurrency(), payment.getId().toString());
        });
        if (request == null) {
            return;
        }
        ChargeResult result;
        try {
            result = provider.charge(request);
        } catch (RuntimeException e) {
            log.warn("Charge call for payment {} failed, the recovery job will retry: {}", paymentId, e.toString());
            return;
        }
        tx.executeWithoutResult(status -> applyCharge(paymentId, request.amount(), result));
    }

    void executeRefund(UUID paymentId, String reason) {
        RefundRequest request = tx.execute(status -> {
            Payment payment = payments.findById(paymentId).orElseThrow();
            if (payment.getStatus() != PaymentStatus.REFUNDING) {
                return null;
            }
            return new RefundRequest(payment.getId(), payment.getProviderReference(), payment.getAmount(),
                    payment.getCurrency(), "refund-" + payment.getId(), reason);
        });
        if (request == null) {
            return;
        }
        RefundResult result;
        try {
            result = provider.refund(request);
        } catch (RuntimeException e) {
            log.warn("Refund call for payment {} failed, the recovery job will retry: {}", paymentId, e.toString());
            return;
        }
        tx.executeWithoutResult(status -> applyRefund(paymentId, request.amount(), result));
    }

    // ------------------------------------------------------------------ webhook and admin

    /** Final answer from the provider for a payment it had left PENDING. Safe to receive more than once. */
    public void applyWebhook(String providerReference, boolean success, String reason) {
        tx.executeWithoutResult(status -> {
            Payment payment = payments.findByProviderReference(providerReference).orElse(null);
            if (payment == null) {
                log.warn("Webhook for unknown provider reference {}", providerReference);
                return;
            }
            if (payment.getStatus() != PaymentStatus.PENDING) {
                log.info("Webhook for payment {} ignored: already {}", payment.getId(), payment.getStatus());
                return;
            }
            if (success) {
                markSucceeded(payment, providerReference);
            } else {
                markFailed(payment, providerReference, reason == null ? "Declined by provider" : reason);
            }
        });
    }

    /** Refund started by finance staff (for example a return after delivery). */
    public void adminRefund(UUID paymentId, String reason) {
        tx.executeWithoutResult(status -> {
            Payment payment = payments.findById(paymentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payment", paymentId));
            if (payment.getStatus() != PaymentStatus.SUCCEEDED && payment.getStatus() != PaymentStatus.REFUND_FAILED) {
                throw new BusinessException(ErrorCode.CONFLICT,
                        "Only a succeeded payment can be refunded (status: " + payment.getStatus() + ")");
            }
            beginRefund(payment);
        });
        executeRefund(paymentId, reason);
    }

    // ------------------------------------------------------------------ recovery

    /**
     * Drives payments that are stuck because this service or the provider call failed midway. A payment whose
     * attempts are used up is failed definitively so the saga can compensate instead of waiting forever.
     */
    public void recoverStuck() {
        Instant cutoff = clock.instant().minus(props.getStaleAfter());
        List<Payment> stuck = tx.execute(status -> payments.findStuck(cutoff, PageRequest.of(0, 50)));
        if (stuck == null) {
            return;
        }
        for (Payment payment : stuck) {
            UUID id = payment.getId();
            PaymentStatus state = payment.getStatus();
            if (payment.getAttempts() >= props.getMaxChargeAttempts()) {
                giveUp(id);
                continue;
            }
            Integer claimed = tx.execute(status -> payments.claim(id, cutoff));
            if (claimed != null && claimed == 1) {
                log.info("Recovering payment {} in state {}", id, state);
                if (state == PaymentStatus.PENDING) {
                    charge(id);
                } else {
                    executeRefund(id, "Refund retry");
                }
            }
        }
    }

    private void giveUp(UUID paymentId) {
        tx.executeWithoutResult(status -> {
            Payment payment = payments.findById(paymentId).orElseThrow();
            if (payment.getStatus() == PaymentStatus.PENDING) {
                markFailed(payment, null, "Payment provider unavailable");
            } else if (payment.getStatus() == PaymentStatus.REFUNDING) {
                payment.setStatus(PaymentStatus.REFUND_FAILED);
                payment.setFailureReason("Refund could not be completed: provider unavailable");
                events.publish(payment, EventTypes.PAYMENT_REFUND_FAILED,
                        new PaymentMessages.PaymentRefundFailed(payment.getOrderId(), payment.getFailureReason()));
            }
        });
    }

    // ------------------------------------------------------------------ state changes (inside transactions)

    private void applyCharge(UUID paymentId, BigDecimal amount, ChargeResult result) {
        Payment payment = payments.findById(paymentId).orElseThrow();
        if (payment.getStatus() != PaymentStatus.PENDING) {
            log.info("Charge answer for payment {} ignored: already {}", paymentId, payment.getStatus());
            return;
        }
        switch (result.outcome()) {
            case SUCCESS -> markSucceeded(payment, result.providerReference());
            case FAILED -> markFailed(payment, result.providerReference(), result.failureReason());
            case PENDING -> {
                payment.setProviderReference(result.providerReference());
                record(payment, TransactionType.CHARGE, TransactionStatus.PENDING, amount,
                        result.providerReference(), null);
            }
        }
    }

    private void applyRefund(UUID paymentId, BigDecimal amount, RefundResult result) {
        Payment payment = payments.findById(paymentId).orElseThrow();
        if (payment.getStatus() != PaymentStatus.REFUNDING) {
            log.info("Refund answer for payment {} ignored: already {}", paymentId, payment.getStatus());
            return;
        }
        if (result.success()) {
            payment.setStatus(PaymentStatus.REFUNDED);
            payment.setFailureReason(null);
            record(payment, TransactionType.REFUND, TransactionStatus.SUCCESS, amount,
                    result.providerReference(), null);
            events.publish(payment, EventTypes.PAYMENT_REFUNDED,
                    new PaymentMessages.PaymentRefunded(payment.getOrderId(), payment.getId()));
        } else {
            payment.setStatus(PaymentStatus.REFUND_FAILED);
            payment.setFailureReason(truncate(result.failureReason()));
            record(payment, TransactionType.REFUND, TransactionStatus.FAILURE, amount, null,
                    result.failureReason());
            events.publish(payment, EventTypes.PAYMENT_REFUND_FAILED,
                    new PaymentMessages.PaymentRefundFailed(payment.getOrderId(), result.failureReason()));
        }
    }

    private void markSucceeded(Payment payment, String reference) {
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setProviderReference(reference);
        record(payment, TransactionType.CHARGE, TransactionStatus.SUCCESS, payment.getAmount(), reference, null);
        events.publish(payment, EventTypes.PAYMENT_SUCCEEDED, new PaymentMessages.PaymentSucceeded(
                payment.getOrderId(), payment.getId(), payment.getAmount(), payment.getCurrency()));
    }

    private void markFailed(Payment payment, String reference, String reason) {
        payment.setStatus(PaymentStatus.FAILED);
        if (reference != null) {
            payment.setProviderReference(reference);
        }
        payment.setFailureReason(truncate(reason));
        record(payment, TransactionType.CHARGE, TransactionStatus.FAILURE, payment.getAmount(), reference, reason);
        events.publish(payment, EventTypes.PAYMENT_FAILED,
                new PaymentMessages.PaymentFailed(payment.getOrderId(), reason));
    }

    private void beginRefund(Payment payment) {
        if (payment.getStatus() != PaymentStatus.REFUNDING) {
            payment.setStatus(PaymentStatus.REFUNDING);
            payment.setAttempts(1);
            payment.setFailureReason(null);
        }
    }

    private void record(Payment payment, TransactionType type, TransactionStatus status, BigDecimal amount,
                        String reference, String error) {
        PaymentTransaction entry = new PaymentTransaction();
        entry.setPaymentId(payment.getId());
        entry.setType(type);
        entry.setStatus(status);
        entry.setAmount(amount);
        entry.setProviderReference(reference);
        entry.setErrorMessage(truncate(error));
        transactions.save(entry);
    }

    private static String truncate(String value) {
        return value == null || value.length() <= 500 ? value : value.substring(0, 500);
    }
}
