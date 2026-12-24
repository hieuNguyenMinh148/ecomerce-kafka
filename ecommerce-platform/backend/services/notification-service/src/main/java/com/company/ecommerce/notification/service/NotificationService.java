package com.company.ecommerce.notification.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.OrderCreated;
import com.company.ecommerce.common.events.payload.OrderMessages;
import com.company.ecommerce.common.events.payload.PasswordResetRequested;
import com.company.ecommerce.common.events.payload.PaymentMessages;
import com.company.ecommerce.common.events.payload.ShippingMessages;
import com.company.ecommerce.common.events.payload.UserRegistered;
import com.company.ecommerce.common.outbox.InboxRepository;
import com.company.ecommerce.notification.config.NotificationProperties;
import com.company.ecommerce.notification.email.EmailMessage;
import com.company.ecommerce.notification.email.EmailSender;
import com.company.ecommerce.notification.email.EmailTemplates;
import com.company.ecommerce.notification.entity.Notification;
import com.company.ecommerce.notification.entity.NotificationStatus;
import com.company.ecommerce.notification.entity.NotificationType;
import com.company.ecommerce.notification.entity.OrderUser;
import com.company.ecommerce.notification.entity.Recipient;
import com.company.ecommerce.notification.repository.NotificationRepository;
import com.company.ecommerce.notification.repository.OrderUserRepository;
import com.company.ecommerce.notification.repository.RecipientRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Turns domain events into e-mails.
 *
 * <p>A notification can never affect the business flow: it is written after the order, payment or shipment already
 * succeeded, and a failure here is only retried (never rolled back into the order). Sending follows the same
 * three steps as payments: (1) a short transaction stores the notification and the inbox row, (2) the message is
 * sent outside any transaction, (3) a second transaction records the result. A notification that is not delivered
 * is picked up by {@link #retryDue()}. Messages carrying a secret (password reset) are never stored, so they are
 * not retried either: the user simply asks for another link.</p>
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    static final String CONTENT_NOT_STORED = "[content not stored]";

    /** Event types this service reacts to; everything else is ignored before touching the database. */
    private static final Set<String> HANDLED = Set.of(
            EventTypes.USER_REGISTERED, EventTypes.PASSWORD_RESET_REQUESTED,
            EventTypes.ORDER_CREATED, EventTypes.ORDER_CONFIRMED, EventTypes.ORDER_CANCELLED,
            EventTypes.ORDER_DELIVERED,
            EventTypes.PAYMENT_SUCCEEDED, EventTypes.PAYMENT_FAILED, EventTypes.PAYMENT_REFUNDED,
            EventTypes.SHIPMENT_CREATED, EventTypes.SHIPMENT_STATUS_CHANGED);

    /** Tracking steps worth an e-mail; the rest (in transit, ...) would only be noise. */
    private static final Set<String> NOTIFIED_SHIPMENT_STATUSES = Set.of(
            "PICKED_UP", "OUT_FOR_DELIVERY", "DELIVERY_FAILED");

    private record Prepared(UUID notificationId, EmailMessage message) {
    }

    private final NotificationRepository notifications;
    private final RecipientRepository recipients;
    private final OrderUserRepository orderUsers;
    private final EmailSender sender;
    private final EmailTemplates templates;
    private final InboxRepository inbox;
    private final NotificationProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public NotificationService(NotificationRepository notifications,
                               RecipientRepository recipients,
                               OrderUserRepository orderUsers,
                               EmailSender sender,
                               EmailTemplates templates,
                               InboxRepository inbox,
                               NotificationProperties props,
                               Clock clock,
                               PlatformTransactionManager transactionManager) {
        this.notifications = notifications;
        this.recipients = recipients;
        this.orderUsers = orderUsers;
        this.sender = sender;
        this.templates = templates;
        this.inbox = inbox;
        this.props = props;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public static boolean handles(String eventType) {
        return HANDLED.contains(eventType);
    }

    /** Entry point for every event the listener reads. Safe to call twice with the same event. */
    public void onEvent(String consumerName, EventEnvelope<?> event) {
        if (!handles(event.eventType())) {
            return;
        }
        Prepared prepared = tx.execute(status -> {
            if (!inbox.markProcessed(consumerName, event.eventId())) {
                return null;
            }
            return prepare(event);
        });
        if (prepared != null) {
            deliver(prepared.notificationId(), prepared.message());
        }
    }

    /** Re-sends notifications that were not delivered. Called periodically by {@link NotificationRetryJob}. */
    public void retryDue() {
        Instant cutoff = clock.instant().minus(props.getRetryAfter());
        List<Notification> due = tx.execute(status ->
                notifications.findRetryable(props.getMaxAttempts(), cutoff, PageRequest.of(0, 50)));
        if (due == null) {
            return;
        }
        for (Notification notification : due) {
            UUID id = notification.getId();
            EmailMessage message = new EmailMessage(notification.getRecipient(), notification.getSubject(),
                    notification.getBody());
            Integer claimed = tx.execute(status -> notifications.claim(id, cutoff));
            if (claimed != null && claimed == 1) {
                log.info("Retrying notification {}", id);
                deliver(id, message);
            }
        }
    }

    // ------------------------------------------------------------------ building notifications

    private Prepared prepare(EventEnvelope<?> event) {
        return switch (event.eventType()) {
            case EventTypes.ORDER_CREATED -> {
                rememberOrderOwner(event.payloadAs(OrderCreated.class));
                yield null;
            }
            case EventTypes.USER_REGISTERED -> welcome(event);
            case EventTypes.PASSWORD_RESET_REQUESTED -> passwordReset(event);
            case EventTypes.ORDER_CONFIRMED -> {
                OrderMessages.OrderConfirmed p = event.payloadAs(OrderMessages.OrderConfirmed.class);
                yield forOrder(event, p.orderId(), p.userId(), NotificationType.ORDER_CONFIRMED,
                        name -> templates.orderConfirmed(name, p.orderId(), p.total(), p.currency()));
            }
            case EventTypes.ORDER_CANCELLED -> {
                OrderMessages.OrderCancelled p = event.payloadAs(OrderMessages.OrderCancelled.class);
                yield forOrder(event, p.orderId(), p.userId(), NotificationType.ORDER_CANCELLED,
                        name -> templates.orderCancelled(name, p.orderId(), p.reason()));
            }
            case EventTypes.ORDER_DELIVERED -> {
                OrderMessages.OrderDelivered p = event.payloadAs(OrderMessages.OrderDelivered.class);
                yield forOrder(event, p.orderId(), p.userId(), NotificationType.ORDER_DELIVERED,
                        name -> templates.orderDelivered(name, p.orderId()));
            }
            case EventTypes.PAYMENT_SUCCEEDED -> {
                PaymentMessages.PaymentSucceeded p = event.payloadAs(PaymentMessages.PaymentSucceeded.class);
                yield forOrder(event, p.orderId(), null, NotificationType.PAYMENT_SUCCEEDED,
                        name -> templates.paymentSucceeded(name, p.orderId(), p.amount(), p.currency()));
            }
            case EventTypes.PAYMENT_FAILED -> {
                PaymentMessages.PaymentFailed p = event.payloadAs(PaymentMessages.PaymentFailed.class);
                yield forOrder(event, p.orderId(), null, NotificationType.PAYMENT_FAILED,
                        name -> templates.paymentFailed(name, p.orderId(), p.reason()));
            }
            case EventTypes.PAYMENT_REFUNDED -> {
                PaymentMessages.PaymentRefunded p = event.payloadAs(PaymentMessages.PaymentRefunded.class);
                yield forOrder(event, p.orderId(), null, NotificationType.PAYMENT_REFUNDED,
                        name -> templates.paymentRefunded(name, p.orderId()));
            }
            case EventTypes.SHIPMENT_CREATED -> {
                ShippingMessages.ShipmentCreated p = event.payloadAs(ShippingMessages.ShipmentCreated.class);
                yield forOrder(event, p.orderId(), null, NotificationType.SHIPMENT_CREATED,
                        name -> templates.shipmentCreated(name, p.orderId(), p.trackingNumber()));
            }
            case EventTypes.SHIPMENT_STATUS_CHANGED -> {
                ShippingMessages.ShipmentStatusChanged p =
                        event.payloadAs(ShippingMessages.ShipmentStatusChanged.class);
                if (!NOTIFIED_SHIPMENT_STATUSES.contains(p.status())) {
                    yield null;
                }
                yield forOrder(event, p.orderId(), null, NotificationType.SHIPMENT_UPDATED,
                        name -> templates.shipmentUpdated(name, p.orderId(), p.status(), p.trackingNumber()));
            }
            default -> null;
        };
    }

    private Prepared welcome(EventEnvelope<?> event) {
        UserRegistered user = event.payloadAs(UserRegistered.class);
        Recipient recipient = upsertRecipient(user.userId(), user.email(), user.fullName());
        return store(event, user.userId(), null, NotificationType.WELCOME, recipient.getEmail(),
                templates.welcome(user.fullName()), true);
    }

    private Prepared passwordReset(EventEnvelope<?> event) {
        PasswordResetRequested request = event.payloadAs(PasswordResetRequested.class);
        Recipient recipient = upsertRecipient(request.userId(), request.email(), request.fullName());
        return store(event, request.userId(), null, NotificationType.PASSWORD_RESET, recipient.getEmail(),
                templates.passwordReset(request.fullName(), request.resetToken()), false);
    }

    /**
     * Order-scoped events. The owner comes from the event when it carries one, otherwise from the order projection.
     * An order we have not heard of yet throws: the whole message (and its inbox row) rolls back and Kafka redelivers
     * it a few seconds later, when OrderCreated has been processed.
     */
    private Prepared forOrder(EventEnvelope<?> event, UUID orderId, UUID userIdHint, NotificationType type,
                              Function<String, EmailTemplates.Content> content) {
        UUID userId = userIdHint != null ? userIdHint
                : orderUsers.findById(orderId).map(OrderUser::getUserId).orElseThrow(
                        () -> new IllegalStateException("Owner of order " + orderId + " is not known yet"));
        Recipient recipient = recipients.findById(userId).orElse(null);
        if (recipient == null) {
            storeSkipped(event, userId, orderId, type, "No e-mail address known for user " + userId);
            return null;
        }
        return store(event, userId, orderId, type, recipient.getEmail(), content.apply(recipient.getFullName()), true);
    }

    private void rememberOrderOwner(OrderCreated order) {
        OrderUser owner = new OrderUser();
        owner.setOrderId(order.orderId());
        owner.setUserId(order.userId());
        orderUsers.save(owner);
    }

    private Recipient upsertRecipient(UUID userId, String email, String fullName) {
        Recipient recipient = recipients.findById(userId).orElseGet(() -> {
            Recipient fresh = new Recipient();
            fresh.setUserId(userId);
            return fresh;
        });
        recipient.setEmail(email);
        recipient.setFullName(fullName);
        return recipients.save(recipient);
    }

    private Prepared store(EventEnvelope<?> event, UUID userId, UUID orderId, NotificationType type, String to,
                           EmailTemplates.Content content, boolean retryable) {
        Notification notification = new Notification();
        notification.setEventId(event.eventId());
        notification.setUserId(userId);
        notification.setOrderId(orderId);
        notification.setType(type);
        notification.setRecipient(to);
        notification.setSubject(content.subject());
        notification.setBody(retryable ? content.body() : CONTENT_NOT_STORED);
        notification.setRetryable(retryable);
        notification.setStatus(NotificationStatus.PENDING);
        notifications.saveAndFlush(notification);
        return new Prepared(notification.getId(), new EmailMessage(to, content.subject(), content.body()));
    }

    private void storeSkipped(EventEnvelope<?> event, UUID userId, UUID orderId, NotificationType type, String reason) {
        log.warn("Notification {} skipped: {}", type, reason);
        Notification notification = new Notification();
        notification.setEventId(event.eventId());
        notification.setUserId(userId);
        notification.setOrderId(orderId);
        notification.setType(type);
        notification.setSubject(type.name());
        notification.setBody(reason);
        notification.setStatus(NotificationStatus.SKIPPED);
        notification.setRetryable(false);
        notifications.saveAndFlush(notification);
    }

    // ------------------------------------------------------------------ sending (outside transactions)

    private void deliver(UUID notificationId, EmailMessage message) {
        try {
            sender.send(message);
        } catch (RuntimeException e) {
            log.warn("Sending notification {} failed: {}", notificationId, e.toString());
            tx.executeWithoutResult(status -> markFailed(notificationId, e.toString()));
            return;
        }
        tx.executeWithoutResult(status -> markSent(notificationId));
    }

    private void markSent(UUID notificationId) {
        Notification notification = notifications.findById(notificationId).orElseThrow();
        notification.setStatus(NotificationStatus.SENT);
        notification.setAttempts(notification.getAttempts() + 1);
        notification.setSentAt(clock.instant());
        notification.setLastError(null);
    }

    private void markFailed(UUID notificationId, String error) {
        Notification notification = notifications.findById(notificationId).orElseThrow();
        notification.setStatus(NotificationStatus.FAILED);
        notification.setAttempts(notification.getAttempts() + 1);
        notification.setLastError(error.length() > 500 ? error.substring(0, 500) : error);
    }
}
