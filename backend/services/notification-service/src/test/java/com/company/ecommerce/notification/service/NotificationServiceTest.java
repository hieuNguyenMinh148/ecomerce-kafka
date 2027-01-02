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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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

import static org.mockito.Mockito.times;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock NotificationRepository notifications;
    @Mock RecipientRepository recipients;
    @Mock OrderUserRepository orderUsers;
    @Mock EmailSender sender;
    @Mock InboxRepository inbox;

    private final NotificationProperties props = new NotificationProperties();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);
    private final UUID userId = UUID.randomUUID();
    private final UUID orderId = UUID.randomUUID();

    private NotificationService service;
    private Notification stored;

    @BeforeEach
    void setUp() {
        service = new NotificationService(notifications, recipients, orderUsers, sender, new EmailTemplates(props),
                inbox, props, clock, mock(PlatformTransactionManager.class));
        lenient().when(inbox.markProcessed(any(), any())).thenReturn(true);
        lenient().when(recipients.save(any(Recipient.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(notifications.saveAndFlush(any(Notification.class))).thenAnswer(i -> {
            Notification notification = i.getArgument(0);
            notification.setId(UUID.randomUUID());
            stored = notification;
            return notification;
        });
        lenient().when(notifications.findById(any())).thenAnswer(i -> Optional.ofNullable(stored));
    }

    private EventEnvelope<Object> event(String type, Object payload) {
        return EventEnvelope.create(type, 1, "aggregate", 0, "corr-12345678", null, null, payload);
    }

    private Recipient recipient() {
        Recipient recipient = new Recipient();
        recipient.setUserId(userId);
        recipient.setEmail("an@example.com");
        recipient.setFullName("An");
        return recipient;
    }

    private EmailMessage sentMessage() {
        ArgumentCaptor<EmailMessage> captor = ArgumentCaptor.forClass(EmailMessage.class);
        verify(sender).send(captor.capture());
        return captor.getValue();
    }

    // ------------------------------------------------------------------ user events

    @Test
    void registrationSendsAWelcomeEmailAndRemembersTheAddress() {
        service.onEvent("c", event(EventTypes.USER_REGISTERED, new UserRegistered(userId, "an@example.com", "An")));

        EmailMessage message = sentMessage();
        assertThat(message.to()).isEqualTo("an@example.com");
        assertThat(message.subject()).contains("Chào mừng");
        assertThat(stored.getType()).isEqualTo(NotificationType.WELCOME);
        assertThat(stored.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(stored.getAttempts()).isEqualTo(1);
        verify(recipients).save(any(Recipient.class));
    }

    @Test
    void passwordResetIsSentButItsContentIsNeverStored() {
        service.onEvent("c", event(EventTypes.PASSWORD_RESET_REQUESTED,
                new PasswordResetRequested(userId, "an@example.com", "An", "SECRET-TOKEN")));

        assertThat(sentMessage().body()).contains("SECRET-TOKEN").contains("/reset-password?token=");
        assertThat(stored.getBody()).isEqualTo(NotificationService.CONTENT_NOT_STORED).doesNotContain("SECRET-TOKEN");
        assertThat(stored.isRetryable()).isFalse();
    }

    // ------------------------------------------------------------------ order, payment, shipping events

    @Test
    void orderConfirmedUsesTheUserIdCarriedByTheEvent() {
        when(recipients.findById(userId)).thenReturn(Optional.of(recipient()));

        service.onEvent("c", event(EventTypes.ORDER_CONFIRMED,
                new OrderMessages.OrderConfirmed(orderId, userId, new BigDecimal("500000"), "VND")));

        assertThat(sentMessage().subject()).contains(EmailTemplates.ref(orderId));
        assertThat(stored.getType()).isEqualTo(NotificationType.ORDER_CONFIRMED);
        assertThat(stored.getOrderId()).isEqualTo(orderId);
    }

    @Test
    void paymentEventsFindTheOwnerThroughTheOrderProjection() {
        OrderUser owner = new OrderUser();
        owner.setOrderId(orderId);
        owner.setUserId(userId);
        when(orderUsers.findById(orderId)).thenReturn(Optional.of(owner));
        when(recipients.findById(userId)).thenReturn(Optional.of(recipient()));

        service.onEvent("c", event(EventTypes.PAYMENT_SUCCEEDED,
                new PaymentMessages.PaymentSucceeded(orderId, UUID.randomUUID(), new BigDecimal("500000"), "VND")));

        assertThat(sentMessage().to()).isEqualTo("an@example.com");
        assertThat(stored.getType()).isEqualTo(NotificationType.PAYMENT_SUCCEEDED);
    }

    @Test
    void anOrderWeHaveNotHeardOfYetFailsSoKafkaRedeliversTheEventLater() {
        assertThatThrownBy(() -> service.onEvent("c", event(EventTypes.PAYMENT_FAILED,
                new PaymentMessages.PaymentFailed(orderId, "declined"))))
                .isInstanceOf(IllegalStateException.class);

        verify(sender, never()).send(any());
        verify(notifications, never()).saveAndFlush(any());
    }

    @Test
    void unknownEmailAddressIsRecordedAsSkippedAndNothingIsSent() {
        service.onEvent("c", event(EventTypes.ORDER_CANCELLED,
                new OrderMessages.OrderCancelled(orderId, userId, "Out of stock")));

        assertThat(stored.getStatus()).isEqualTo(NotificationStatus.SKIPPED);
        verify(sender, never()).send(any());
    }

    @Test
    void onlyMeaningfulShipmentStepsSendAnEmail() {
        OrderUser owner = new OrderUser();
        owner.setOrderId(orderId);
        owner.setUserId(userId);
        when(orderUsers.findById(orderId)).thenReturn(Optional.of(owner));
        when(recipients.findById(userId)).thenReturn(Optional.of(recipient()));

        service.onEvent("c", event(EventTypes.SHIPMENT_STATUS_CHANGED,
                new ShippingMessages.ShipmentStatusChanged(orderId, UUID.randomUUID(), "TRK1", "IN_TRANSIT", null)));
        verify(sender, never()).send(any());

        service.onEvent("c", event(EventTypes.SHIPMENT_STATUS_CHANGED,
                new ShippingMessages.ShipmentStatusChanged(orderId, UUID.randomUUID(), "TRK1", "OUT_FOR_DELIVERY",
                        null)));
        assertThat(sentMessage().body()).contains("đang trên đường");
    }

    @Test
    void orderCreatedOnlyRemembersTheOwner() {
        service.onEvent("c", event(EventTypes.ORDER_CREATED, new OrderCreated(orderId, userId, "VND",
                new BigDecimal("500000"), BigDecimal.ZERO, List.of(), null)));

        ArgumentCaptor<OrderUser> owner = ArgumentCaptor.forClass(OrderUser.class);
        verify(orderUsers).save(owner.capture());
        assertThat(owner.getValue().getOrderId()).isEqualTo(orderId);
        assertThat(owner.getValue().getUserId()).isEqualTo(userId);
        verify(sender, never()).send(any());
    }

    // ------------------------------------------------------------------ idempotency, failures, retry

    @Test
    void redeliveredEventSendsNothing() {
        when(inbox.markProcessed(any(), any())).thenReturn(false);

        service.onEvent("c", event(EventTypes.USER_REGISTERED, new UserRegistered(userId, "an@example.com", "An")));

        verify(notifications, never()).saveAndFlush(any());
        verify(sender, never()).send(any());
    }

    @Test
    void eventsOfOtherTypesAreIgnoredWithoutTouchingTheDatabase() {
        service.onEvent("c", event("ProductCreated", new Object()));

        verifyNoInteractions(inbox, notifications, recipients, orderUsers, sender);
    }

    @Test
    void failedSendIsRecordedAndTheRetryJobDeliversItLater() {
        when(recipients.findById(userId)).thenReturn(Optional.of(recipient()));
        doThrow(new IllegalStateException("smtp down")).doNothing().when(sender).send(any());

        service.onEvent("c", event(EventTypes.ORDER_DELIVERED, new OrderMessages.OrderDelivered(orderId, userId)));

        assertThat(stored.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(stored.getAttempts()).isEqualTo(1);
        assertThat(stored.getLastError()).contains("smtp down");
        assertThat(stored.isRetryable()).isTrue();

        when(notifications.findRetryable(anyInt(), any(Instant.class), any())).thenReturn(List.of(stored));
        when(notifications.claim(any(UUID.class), any(Instant.class))).thenReturn(1);

        service.retryDue();

        assertThat(stored.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(stored.getAttempts()).isEqualTo(2);
        assertThat(stored.getLastError()).isNull();
    }

    @Test
    void notificationClaimedByAnotherInstanceIsNotSentTwice() {
        when(recipients.findById(userId)).thenReturn(Optional.of(recipient()));
        doThrow(new IllegalStateException("smtp down")).when(sender).send(any());
        service.onEvent("c", event(EventTypes.ORDER_DELIVERED, new OrderMessages.OrderDelivered(orderId, userId)));

        when(notifications.findRetryable(anyInt(), any(Instant.class), any())).thenReturn(List.of(stored));
        when(notifications.claim(any(UUID.class), any(Instant.class))).thenReturn(0);

        service.retryDue();

        verify(sender, times(1)).send(any()); // only the first, failed attempt
        assertThat(stored.getAttempts()).isEqualTo(1);
    }
}
