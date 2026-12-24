package com.company.ecommerce.shipping.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.OrderCreated;
import com.company.ecommerce.common.events.payload.ShippingMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.outbox.InboxRepository;
import com.company.ecommerce.shipping.carrier.Booking;
import com.company.ecommerce.shipping.carrier.BookingRequest;
import com.company.ecommerce.shipping.carrier.CarrierClient;
import com.company.ecommerce.shipping.carrier.CarrierException;
import com.company.ecommerce.shipping.entity.Shipment;
import com.company.ecommerce.shipping.entity.ShipmentEvent;
import com.company.ecommerce.shipping.entity.ShipmentStatus;
import com.company.ecommerce.shipping.event.ShippingEventPublisher;
import com.company.ecommerce.shipping.repository.ShipmentEventRepository;
import com.company.ecommerce.shipping.repository.ShipmentRepository;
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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShipmentServiceTest {

    @Mock ShipmentRepository shipments;
    @Mock ShipmentEventRepository trackingEvents;
    @Mock CarrierClient carrier;
    @Mock ShippingFeeService fees;
    @Mock ShippingEventPublisher events;
    @Mock InboxRepository inbox;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);
    private final UUID orderId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private ShipmentService service;

    @BeforeEach
    void setUp() {
        service = new ShipmentService(shipments, trackingEvents, carrier, fees, events, inbox, clock,
                mock(PlatformTransactionManager.class));
        lenient().when(inbox.markProcessed(any(), any())).thenReturn(true);
        lenient().when(fees.estimatedDays(any())).thenReturn(3);
        lenient().when(shipments.saveAndFlush(any(Shipment.class))).thenAnswer(i -> {
            Shipment shipment = i.getArgument(0);
            shipment.setId(UUID.randomUUID());
            return shipment;
        });
    }

    private EventEnvelope<Object> createCommand() {
        OrderCreated.ShippingAddress address =
                new OrderCreated.ShippingAddress("An", "0901234567", "1 Main St", null, null, "Hà Nội");
        List<OrderCreated.Item> items = List.of(
                new OrderCreated.Item(UUID.randomUUID(), "A", "Shirt", 2, BigDecimal.TEN),
                new OrderCreated.Item(UUID.randomUUID(), "B", "Shoes", 1, BigDecimal.TEN));
        return EventEnvelope.create(EventTypes.CREATE_SHIPMENT, 1, orderId.toString(), 0, "corr-12345678", null,
                UUID.randomUUID().toString(), new ShippingMessages.CreateShipment(orderId, userId, address, items));
    }

    private Shipment newShipment(ShipmentStatus status) {
        Shipment shipment = new Shipment();
        shipment.setId(UUID.randomUUID());
        shipment.setOrderId(orderId);
        shipment.setUserId(userId);
        shipment.setStatus(status);
        shipment.setTrackingNumber("TRK-1");
        return shipment;
    }

    /** A stored shipment that findById returns (use only in tests that actually look it up). */
    private Shipment shipmentIn(ShipmentStatus status) {
        Shipment shipment = newShipment(status);
        when(shipments.findById(shipment.getId())).thenReturn(Optional.of(shipment));
        return shipment;
    }

    // ------------------------------------------------------------------ CreateShipment

    @Test
    void createsTheShipmentAndAnswersShipmentCreated() {
        EventEnvelope<Object> command = createCommand();
        when(shipments.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(carrier.book(any(BookingRequest.class))).thenReturn(new Booking("mock", "TRK-9"));

        service.handleCreateShipment(command);

        ArgumentCaptor<Shipment> saved = ArgumentCaptor.forClass(Shipment.class);
        verify(shipments).saveAndFlush(saved.capture());
        Shipment shipment = saved.getValue();
        assertThat(shipment.getTrackingNumber()).isEqualTo("TRK-9");
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.CREATED);
        assertThat(shipment.getItemCount()).isEqualTo(3);
        assertThat(shipment.getEstimatedDelivery()).isEqualTo(LocalDate.of(2026, 12, 17));
        verify(trackingEvents).save(any(ShipmentEvent.class));
        verify(events).reply(eq(EventTypes.SHIPMENT_CREATED), eq(orderId),
                any(ShippingMessages.ShipmentCreated.class), eq(command));
    }

    @Test
    void carrierRefusalAnswersShipmentFailedAndSavesNothing() {
        EventEnvelope<Object> command = createCommand();
        when(shipments.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(carrier.book(any(BookingRequest.class))).thenThrow(new CarrierException("address rejected"));

        service.handleCreateShipment(command);

        verify(shipments, never()).saveAndFlush(any());
        verify(events).reply(eq(EventTypes.SHIPMENT_FAILED), eq(orderId),
                any(ShippingMessages.ShipmentFailed.class), eq(command));
        verify(events, never()).reply(eq(EventTypes.SHIPMENT_CREATED), any(), any(), any());
    }

    @Test
    void redeliveredCommandNeverReachesTheCarrier() {
        when(inbox.markProcessed(any(), any())).thenReturn(false);

        service.handleCreateShipment(createCommand());

        verify(carrier, never()).book(any());
        verify(events, never()).reply(anyString(), any(), any(), any());
    }

    @Test
    void existingShipmentIsConfirmedAgainWithoutBookingTwice() {
        EventEnvelope<Object> command = createCommand();
        Shipment existing = newShipment(ShipmentStatus.CREATED);
        when(shipments.findByOrderId(orderId)).thenReturn(Optional.of(existing));

        service.handleCreateShipment(command);

        verify(carrier, never()).book(any());
        verify(events).reply(eq(EventTypes.SHIPMENT_CREATED), eq(orderId),
                any(ShippingMessages.ShipmentCreated.class), eq(command));
    }

    // ------------------------------------------------------------------ tracking

    @Test
    void movingForwardRecordsTheStepAndAnnouncesIt() {
        Shipment shipment = shipmentIn(ShipmentStatus.CREATED);

        service.updateStatus(shipment.getId(), ShipmentStatus.PICKED_UP, "Hub 1", "Picked up", "staff-1");

        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.PICKED_UP);
        verify(trackingEvents).save(any(ShipmentEvent.class));
        verify(events).publish(eq(EventTypes.SHIPMENT_STATUS_CHANGED), eq(orderId), anyLong(),
                any(ShippingMessages.ShipmentStatusChanged.class));
        verify(events, never()).publish(eq(EventTypes.SHIPMENT_DELIVERED), any(), anyLong(), any());
    }

    @Test
    void deliveryAlsoAnnouncesShipmentDelivered() {
        Shipment shipment = shipmentIn(ShipmentStatus.OUT_FOR_DELIVERY);

        service.updateStatus(shipment.getId(), ShipmentStatus.DELIVERED, null, "Left with the customer", "staff-1");

        verify(events, times(2)).publish(any(), eq(orderId), anyLong(), any());
        verify(events).publish(eq(EventTypes.SHIPMENT_DELIVERED), eq(orderId), anyLong(),
                any(ShippingMessages.ShipmentDelivered.class));
    }

    @Test
    void skippingAStepIsRejected() {
        Shipment shipment = shipmentIn(ShipmentStatus.CREATED);

        assertThatThrownBy(() -> service.updateStatus(shipment.getId(), ShipmentStatus.DELIVERED, null, null, "x"))
                .isInstanceOf(BusinessException.class);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.CREATED);
        verify(events, never()).publish(any(), any(), anyLong(), any());
    }

    @Test
    void failedDeliveryCanBeRetriedOrReturned() {
        assertThat(ShipmentStatus.DELIVERY_FAILED.canTransitionTo(ShipmentStatus.OUT_FOR_DELIVERY)).isTrue();
        assertThat(ShipmentStatus.DELIVERY_FAILED.canTransitionTo(ShipmentStatus.RETURNED)).isTrue();
        assertThat(ShipmentStatus.DELIVERED.allowedNext()).isEmpty();
        assertThat(ShipmentStatus.RETURNED.allowedNext()).isEmpty();
    }

    @Test
    void unknownShipmentIsNotFound() {
        UUID id = UUID.randomUUID();
        when(shipments.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateStatus(id, ShipmentStatus.PICKED_UP, null, null, "x"))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
