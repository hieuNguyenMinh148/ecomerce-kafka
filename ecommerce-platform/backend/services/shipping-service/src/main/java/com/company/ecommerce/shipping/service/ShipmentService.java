package com.company.ecommerce.shipping.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.OrderCreated;
import com.company.ecommerce.common.events.payload.ShippingMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Shipment creation (saga command) and tracking updates (staff).
 *
 * <p>Creating a shipment calls the carrier, which cannot be rolled back, so the carrier call is made outside any
 * database transaction and keyed by the order id (the carrier returns the same booking for a repeated key).
 * A carrier refusal is a normal outcome: it answers {@code ShipmentFailed} and the saga retries with a fresh
 * command (new attempt, new command id). If the process dies after booking but before saving, the retry books
 * the same order again, gets the same booking, and saves it.</p>
 */
@Service
public class ShipmentService {

    private static final Logger log = LoggerFactory.getLogger(ShipmentService.class);

    public static final String CONSUMER = "shipping-service.shipping-commands";

    private final ShipmentRepository shipments;
    private final ShipmentEventRepository trackingEvents;
    private final CarrierClient carrier;
    private final ShippingFeeService fees;
    private final ShippingEventPublisher events;
    private final InboxRepository inbox;
    private final Clock clock;
    private final TransactionTemplate tx;

    public ShipmentService(ShipmentRepository shipments,
                           ShipmentEventRepository trackingEvents,
                           CarrierClient carrier,
                           ShippingFeeService fees,
                           ShippingEventPublisher events,
                           InboxRepository inbox,
                           Clock clock,
                           PlatformTransactionManager transactionManager) {
        this.shipments = shipments;
        this.trackingEvents = trackingEvents;
        this.carrier = carrier;
        this.fees = fees;
        this.events = events;
        this.inbox = inbox;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------------ saga command

    public void handleCreateShipment(EventEnvelope<?> command) {
        ShippingMessages.CreateShipment request = command.payloadAs(ShippingMessages.CreateShipment.class);
        UUID orderId = request.orderId();

        Boolean firstDelivery = tx.execute(status -> inbox.markProcessed(CONSUMER, command.eventId()));
        if (!Boolean.TRUE.equals(firstDelivery)) {
            return;
        }

        // An earlier attempt may have saved the shipment even though its reply was lost: just confirm it again.
        Shipment already = tx.execute(status -> shipments.findByOrderId(orderId).orElse(null));
        if (already != null) {
            tx.executeWithoutResult(status -> events.reply(EventTypes.SHIPMENT_CREATED, orderId,
                    new ShippingMessages.ShipmentCreated(orderId, already.getId(), already.getTrackingNumber()),
                    command));
            return;
        }

        OrderCreated.ShippingAddress address = request.address();
        int itemCount = request.items() == null ? 0 : request.items().stream()
                .mapToInt(OrderCreated.Item::quantity).sum();
        Booking booking = book(request, command, itemCount);
        if (booking == null) {
            return;
        }

        tx.executeWithoutResult(status -> {
            Shipment shipment = new Shipment();
            shipment.setOrderId(orderId);
            shipment.setUserId(request.userId());
            shipment.setStatus(ShipmentStatus.CREATED);
            shipment.setTrackingNumber(booking.trackingNumber());
            shipment.setCarrier(booking.carrier());
            shipment.setRecipientName(address.recipientName());
            shipment.setPhone(address.phone());
            shipment.setAddressLine(address.addressLine());
            shipment.setWard(address.ward());
            shipment.setDistrict(address.district());
            shipment.setProvince(address.province());
            shipment.setItemCount(itemCount);
            shipment.setEstimatedDelivery(
                    LocalDate.now(clock.withZone(ZoneOffset.UTC)).plusDays(fees.estimatedDays(address.province())));
            shipments.saveAndFlush(shipment);
            track(shipment, ShipmentStatus.CREATED, "Shipment booked with " + booking.carrier(), null, "system");
            events.reply(EventTypes.SHIPMENT_CREATED, orderId,
                    new ShippingMessages.ShipmentCreated(orderId, shipment.getId(), shipment.getTrackingNumber()),
                    command);
        });
    }

    /**
     * Cancels the parcel of a cancelled order. Possible only before the carrier picks it up; later it answers
     * ShipmentCancellationFailed and the saga asks a human. No shipment, or one already cancelled, counts as done.
     */
    public void handleCancelShipment(EventEnvelope<?> command) {
        ShippingMessages.CancelShipment request = command.payloadAs(ShippingMessages.CancelShipment.class);
        UUID orderId = request.orderId();

        Boolean firstDelivery = tx.execute(status -> inbox.markProcessed(CONSUMER, command.eventId()));
        if (!Boolean.TRUE.equals(firstDelivery)) {
            return;
        }
        Shipment shipment = tx.execute(status -> shipments.findByOrderId(orderId).orElse(null));
        if (shipment == null || shipment.getStatus() == ShipmentStatus.CANCELLED) {
            tx.executeWithoutResult(status -> events.reply(EventTypes.SHIPMENT_CANCELLED, orderId,
                    new ShippingMessages.ShipmentCancelled(orderId), command));
            return;
        }
        if (shipment.getStatus() != ShipmentStatus.CREATED) {
            cancellationFailed(orderId, command,
                    "Shipment is already " + shipment.getStatus() + " and cannot be cancelled");
            return;
        }
        try {
            carrier.cancel(shipment.getTrackingNumber());
        } catch (CarrierException e) {
            log.warn("Carrier refused to cancel shipment of order {}: {}", orderId, e.getMessage());
            cancellationFailed(orderId, command, e.getMessage());
            return;
        }

        UUID shipmentId = shipment.getId();
        tx.executeWithoutResult(status -> {
            Shipment current = shipments.findById(shipmentId).orElseThrow();
            if (current.getStatus() != ShipmentStatus.CREATED) {
                // Staff moved the parcel while we were talking to the carrier: report it instead of lying.
                events.reply(EventTypes.SHIPMENT_CANCELLATION_FAILED, orderId,
                        new ShippingMessages.ShipmentCancellationFailed(orderId,
                                "Shipment moved to " + current.getStatus() + " while cancelling"), command);
                return;
            }
            current.setStatus(ShipmentStatus.CANCELLED);
            track(current, ShipmentStatus.CANCELLED,
                    request.reason() == null ? "Shipment cancelled" : "Shipment cancelled: " + request.reason(),
                    null, "saga");
            events.reply(EventTypes.SHIPMENT_CANCELLED, orderId,
                    new ShippingMessages.ShipmentCancelled(orderId), command);
        });
    }

    private void cancellationFailed(UUID orderId, EventEnvelope<?> command, String reason) {
        tx.executeWithoutResult(status -> events.reply(EventTypes.SHIPMENT_CANCELLATION_FAILED, orderId,
                new ShippingMessages.ShipmentCancellationFailed(orderId, reason), command));
    }

    /** Books with the carrier. A refusal is answered with ShipmentFailed and reported as {@code null}. */
    private Booking book(ShippingMessages.CreateShipment request, EventEnvelope<?> command, int itemCount) {
        OrderCreated.ShippingAddress address = request.address();
        try {
            return carrier.book(new BookingRequest(request.orderId(), address.recipientName(), address.phone(),
                    address.addressLine(), address.ward(), address.district(), address.province(), itemCount));
        } catch (CarrierException e) {
            log.warn("Carrier refused shipment for order {}: {}", request.orderId(), e.getMessage());
            tx.executeWithoutResult(status -> events.reply(EventTypes.SHIPMENT_FAILED, request.orderId(),
                    new ShippingMessages.ShipmentFailed(request.orderId(), e.getMessage()), command));
            return null;
        }
    }

    // ------------------------------------------------------------------ tracking updates

    /** Moves a shipment along its lifecycle and announces the change (order-service and notifications listen). */
    @Transactional
    public Shipment updateStatus(UUID shipmentId, ShipmentStatus next, String location, String description,
                                 String actor) {
        Shipment shipment = shipments.findById(shipmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment", shipmentId));
        if (!shipment.getStatus().canTransitionTo(next)) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "Cannot move a shipment from " + shipment.getStatus() + " to " + next);
        }
        shipment.setStatus(next);
        track(shipment, next, description, location, actor);

        events.publish(EventTypes.SHIPMENT_STATUS_CHANGED, shipment.getOrderId(), shipment.getVersion(),
                new ShippingMessages.ShipmentStatusChanged(shipment.getOrderId(), shipment.getId(),
                        shipment.getTrackingNumber(), next.name(), description));
        if (next == ShipmentStatus.DELIVERED) {
            events.publish(EventTypes.SHIPMENT_DELIVERED, shipment.getOrderId(), shipment.getVersion(),
                    new ShippingMessages.ShipmentDelivered(shipment.getOrderId(), shipment.getId(),
                            shipment.getTrackingNumber()));
        }
        return shipment;
    }

    private void track(Shipment shipment, ShipmentStatus status, String description, String location, String actor) {
        ShipmentEvent entry = new ShipmentEvent();
        entry.setShipmentId(shipment.getId());
        entry.setStatus(status);
        entry.setDescription(description);
        entry.setLocation(location);
        entry.setActor(actor);
        trackingEvents.save(entry);
    }
}
