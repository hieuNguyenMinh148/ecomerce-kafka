package com.company.ecommerce.shipping.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.ShippingMessages;
import com.company.ecommerce.common.outbox.InboxRepository;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShipmentCancellationTest {

    @Mock ShipmentRepository shipments;
    @Mock ShipmentEventRepository trackingEvents;
    @Mock CarrierClient carrier;
    @Mock ShippingFeeService fees;
    @Mock ShippingEventPublisher events;
    @Mock InboxRepository inbox;

    private final UUID orderId = UUID.randomUUID();
    private ShipmentService service;

    @BeforeEach
    void setUp() {
        service = new ShipmentService(shipments, trackingEvents, carrier, fees, events, inbox,
                Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC),
                mock(PlatformTransactionManager.class));
        lenient().when(inbox.markProcessed(any(), any())).thenReturn(true);
    }

    private EventEnvelope<Object> cancelCommand() {
        return EventEnvelope.create(EventTypes.CANCEL_SHIPMENT, 1, orderId.toString(), 0, "corr-12345678", null,
                UUID.randomUUID().toString(), new ShippingMessages.CancelShipment(orderId, "customer cancelled"));
    }

    private Shipment shipmentIn(ShipmentStatus status) {
        Shipment shipment = new Shipment();
        shipment.setId(UUID.randomUUID());
        shipment.setOrderId(orderId);
        shipment.setStatus(status);
        shipment.setTrackingNumber("TRK-1");
        lenient().when(shipments.findByOrderId(orderId)).thenReturn(Optional.of(shipment));
        lenient().when(shipments.findById(shipment.getId())).thenReturn(Optional.of(shipment));
        return shipment;
    }

    @Test
    void parcelNotYetPickedUpIsCancelledAtTheCarrierAndLocally() {
        Shipment shipment = shipmentIn(ShipmentStatus.CREATED);
        EventEnvelope<Object> command = cancelCommand();

        service.handleCancelShipment(command);

        verify(carrier).cancel("TRK-1");
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.CANCELLED);
        verify(trackingEvents).save(any(ShipmentEvent.class));
        verify(events).reply(eq(EventTypes.SHIPMENT_CANCELLED), eq(orderId),
                any(ShippingMessages.ShipmentCancelled.class), eq(command));
    }

    @Test
    void orderWithoutShipmentCountsAsCancelled() {
        when(shipments.findByOrderId(orderId)).thenReturn(Optional.empty());

        service.handleCancelShipment(cancelCommand());

        verify(carrier, never()).cancel(anyString());
        verify(events).reply(eq(EventTypes.SHIPMENT_CANCELLED), eq(orderId), any(), any());
    }

    @Test
    void alreadyCancelledShipmentIsConfirmedWithoutCallingTheCarrier() {
        shipmentIn(ShipmentStatus.CANCELLED);

        service.handleCancelShipment(cancelCommand());

        verify(carrier, never()).cancel(anyString());
        verify(events).reply(eq(EventTypes.SHIPMENT_CANCELLED), eq(orderId), any(), any());
    }

    @Test
    void parcelAlreadyWithTheCarrierCannotBeCancelled() {
        Shipment shipment = shipmentIn(ShipmentStatus.PICKED_UP);

        service.handleCancelShipment(cancelCommand());

        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.PICKED_UP);
        verify(carrier, never()).cancel(anyString());
        verify(events).reply(eq(EventTypes.SHIPMENT_CANCELLATION_FAILED), eq(orderId),
                any(ShippingMessages.ShipmentCancellationFailed.class), any());
    }

    @Test
    void carrierRefusalLeavesTheShipmentUntouchedAndReportsFailure() {
        Shipment shipment = shipmentIn(ShipmentStatus.CREATED);
        doThrow(new CarrierException("cannot cancel")).when(carrier).cancel("TRK-1");

        service.handleCancelShipment(cancelCommand());

        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.CREATED);
        verify(events).reply(eq(EventTypes.SHIPMENT_CANCELLATION_FAILED), eq(orderId),
                any(ShippingMessages.ShipmentCancellationFailed.class), any());
        verify(events, never()).reply(eq(EventTypes.SHIPMENT_CANCELLED), any(), any(), any());
    }

    @Test
    void redeliveredCommandDoesNothing() {
        when(inbox.markProcessed(any(), any())).thenReturn(false);

        service.handleCancelShipment(cancelCommand());

        verify(carrier, never()).cancel(anyString());
        verify(events, never()).reply(any(), any(), any(), any());
    }

    @Test
    void cancelledIsAFinalStatusForStaffUpdates() {
        assertThat(ShipmentStatus.CANCELLED.allowedNext()).isEmpty();
        assertThat(ShipmentStatus.CREATED.canTransitionTo(ShipmentStatus.CANCELLED)).isFalse();
    }
}
