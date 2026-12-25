package com.company.ecommerce.inventory.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.InventoryMessages;
import com.company.ecommerce.common.outbox.InboxRepository;
import com.company.ecommerce.inventory.service.InventoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Duration;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryRestockHandlerTest {

    @Mock InventoryService inventory;
    @Mock InboxRepository inbox;
    @Mock InventoryEventPublisher events;

    private InventoryCommandHandler handler;
    private final UUID orderId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        handler = new InventoryCommandHandler(inventory, inbox, events, mock(PlatformTransactionManager.class),
                Duration.ofMinutes(15));
    }

    private EventEnvelope<Object> command() {
        return EventEnvelope.create(EventTypes.RESTOCK_INVENTORY, 1, orderId.toString(), 0, "corr-12345678", null,
                UUID.randomUUID().toString(), new InventoryMessages.RestockInventory(orderId, "customer cancelled"));
    }

    @Test
    void restockPutsGoodsBackAndAnswersRestocked() {
        EventEnvelope<Object> command = command();
        when(inbox.markProcessed(any(), eq(command.eventId()))).thenReturn(true);

        handler.handle(command);

        verify(inventory).restock(orderId);
        verify(events).reply(eq(EventTypes.INVENTORY_RESTOCKED), eq(orderId),
                any(InventoryMessages.InventoryRestocked.class), eq(command));
    }

    @Test
    void redeliveredRestockCommandDoesNothing() {
        EventEnvelope<Object> command = command();
        when(inbox.markProcessed(any(), eq(command.eventId()))).thenReturn(false);

        handler.handle(command);

        verify(inventory, never()).restock(any());
        verify(events, never()).reply(any(), any(), any(), any());
    }
}
