package com.company.ecommerce.inventory.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.InventoryMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.outbox.InboxRepository;
import com.company.ecommerce.inventory.exception.InsufficientStockException;
import com.company.ecommerce.inventory.service.InventoryService;
import com.company.ecommerce.inventory.service.ReservationItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Executes saga commands and answers with an event, exactly once per command id.
 *
 * <p>A business failure (no stock, reservation gone) must roll back the work AND still produce a "failed" event.
 * That is why the happy path and the failure path are two separate transactions: the first rolls back (including its
 * inbox row), the second records the inbox row and writes the failure event. A redelivered command finds the inbox row
 * and does nothing, so the saga never sees a second, contradicting answer.</p>
 */
@Component
public class InventoryCommandHandler {

    private static final Logger log = LoggerFactory.getLogger(InventoryCommandHandler.class);

    static final String CONSUMER = "inventory-service.inventory-commands";

    private final InventoryService inventory;
    private final InboxRepository inbox;
    private final InventoryEventPublisher events;
    private final TransactionTemplate tx;
    private final Duration reservationTtl;

    public InventoryCommandHandler(InventoryService inventory,
                                   InboxRepository inbox,
                                   InventoryEventPublisher events,
                                   PlatformTransactionManager transactionManager,
                                   @Value("${app.inventory.reservation-ttl:15m}") Duration reservationTtl) {
        this.inventory = inventory;
        this.inbox = inbox;
        this.events = events;
        this.tx = new TransactionTemplate(transactionManager);
        this.reservationTtl = reservationTtl;
    }

    public void handle(EventEnvelope<?> command) {
        switch (command.eventType()) {
            case EventTypes.RESERVE_INVENTORY -> reserve(command);
            case EventTypes.CONFIRM_INVENTORY -> confirm(command);
            case EventTypes.RELEASE_INVENTORY -> release(command);
            case EventTypes.RESTOCK_INVENTORY -> restock(command);
            default -> log.debug("Ignoring command type {}", command.eventType());
        }
    }

    private void reserve(EventEnvelope<?> command) {
        InventoryMessages.ReserveInventory request = command.payloadAs(InventoryMessages.ReserveInventory.class);
        List<ReservationItem> items = request.items().stream()
                .map(i -> new ReservationItem(i.productId(), i.quantity())).toList();
        try {
            tx.executeWithoutResult(status -> {
                if (!inbox.markProcessed(CONSUMER, command.eventId())) {
                    return;
                }
                inventory.reserve(request.orderId(), items, reservationTtl);
                events.reply(EventTypes.INVENTORY_RESERVED, request.orderId(),
                        new InventoryMessages.InventoryReserved(request.orderId()), command);
            });
        } catch (BusinessException e) {
            UUID productId = e instanceof InsufficientStockException stock ? stock.getProductId() : null;
            tx.executeWithoutResult(status -> {
                if (inbox.markProcessed(CONSUMER, command.eventId())) {
                    events.reply(EventTypes.INVENTORY_RESERVATION_FAILED, request.orderId(),
                            new InventoryMessages.InventoryReservationFailed(request.orderId(), productId,
                                    e.getMessage()), command);
                }
            });
        }
    }

    private void confirm(EventEnvelope<?> command) {
        InventoryMessages.ConfirmInventory request = command.payloadAs(InventoryMessages.ConfirmInventory.class);
        try {
            tx.executeWithoutResult(status -> {
                if (!inbox.markProcessed(CONSUMER, command.eventId())) {
                    return;
                }
                inventory.confirm(request.orderId());
                events.reply(EventTypes.INVENTORY_CONFIRMED, request.orderId(),
                        new InventoryMessages.InventoryConfirmed(request.orderId()), command);
            });
        } catch (BusinessException e) {
            tx.executeWithoutResult(status -> {
                if (inbox.markProcessed(CONSUMER, command.eventId())) {
                    events.reply(EventTypes.INVENTORY_CONFIRMATION_FAILED, request.orderId(),
                            new InventoryMessages.InventoryConfirmationFailed(request.orderId(), e.getMessage()),
                            command);
                }
            });
        }
    }

    /** Releasing is idempotent and always answers "released", even when there was nothing left to release. */
    private void release(EventEnvelope<?> command) {
        InventoryMessages.ReleaseInventory request = command.payloadAs(InventoryMessages.ReleaseInventory.class);
        tx.executeWithoutResult(status -> {
            if (!inbox.markProcessed(CONSUMER, command.eventId())) {
                return;
            }
            inventory.release(request.orderId());
            events.reply(EventTypes.INVENTORY_RELEASED, request.orderId(),
                    new InventoryMessages.InventoryReleased(request.orderId()), command);
        });
    }

    /** Restocking is idempotent and always answers "restocked", even when there was nothing to put back. */
    private void restock(EventEnvelope<?> command) {
        InventoryMessages.RestockInventory request = command.payloadAs(InventoryMessages.RestockInventory.class);
        tx.executeWithoutResult(status -> {
            if (!inbox.markProcessed(CONSUMER, command.eventId())) {
                return;
            }
            inventory.restock(request.orderId());
            events.reply(EventTypes.INVENTORY_RESTOCKED, request.orderId(),
                    new InventoryMessages.InventoryRestocked(request.orderId()), command);
        });
    }
}
