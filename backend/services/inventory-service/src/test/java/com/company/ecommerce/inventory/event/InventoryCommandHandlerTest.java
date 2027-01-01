package com.company.ecommerce.inventory.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.InventoryMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.outbox.InboxRepository;
import com.company.ecommerce.inventory.exception.InsufficientStockException;
import com.company.ecommerce.inventory.service.InventoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryCommandHandlerTest {

    @Mock InventoryService inventory;
    @Mock InboxRepository inbox;
    @Mock InventoryEventPublisher events;

    private InventoryCommandHandler handler;
    private final UUID orderId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        handler = new InventoryCommandHandler(inventory, inbox, events,
                mock(PlatformTransactionManager.class), Duration.ofMinutes(15));
    }

    private EventEnvelope<Object> command(String type, Object payload) {
        return EventEnvelope.create(type, 1, orderId.toString(), 0, "corr-12345678", null,
                UUID.randomUUID().toString(), payload);
    }

    private EventEnvelope<Object> reserveCommand() {
        return command(EventTypes.RESERVE_INVENTORY, new InventoryMessages.ReserveInventory(orderId,
                List.of(new InventoryMessages.Item(productId, 2))));
    }

    @Test
    void successfulReservationAnswersInventoryReserved() {
        EventEnvelope<Object> command = reserveCommand();
        when(inbox.markProcessed(any(), eq(command.eventId()))).thenReturn(true);

        handler.handle(command);

        verify(inventory).reserve(eq(orderId), any(), any(Duration.class));
        verify(events).reply(eq(EventTypes.INVENTORY_RESERVED), eq(orderId),
                any(InventoryMessages.InventoryReserved.class), eq(command));
    }

    @Test
    void insufficientStockAnswersReservationFailedWithTheProduct() {
        EventEnvelope<Object> command = reserveCommand();
        when(inbox.markProcessed(any(), eq(command.eventId()))).thenReturn(true);
        doThrow(new InsufficientStockException(productId)).when(inventory).reserve(any(), any(), any());

        handler.handle(command);

        verify(events, never()).reply(eq(EventTypes.INVENTORY_RESERVED), any(), any(), any());
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(events).reply(eq(EventTypes.INVENTORY_RESERVATION_FAILED), eq(orderId), payload.capture(),
                eq(command));
        InventoryMessages.InventoryReservationFailed failed =
                (InventoryMessages.InventoryReservationFailed) payload.getValue();
        assertThat(failed.productId()).isEqualTo(productId);
    }

    @Test
    void redeliveredCommandIsIgnored() {
        EventEnvelope<Object> command = reserveCommand();
        when(inbox.markProcessed(any(), eq(command.eventId()))).thenReturn(false);

        handler.handle(command);

        verify(inventory, never()).reserve(any(), any(), any());
        verify(events, never()).reply(any(), any(), any(), any());
    }

    @Test
    void confirmFailureAnswersConfirmationFailed() {
        EventEnvelope<Object> command = command(EventTypes.CONFIRM_INVENTORY,
                new InventoryMessages.ConfirmInventory(orderId));
        when(inbox.markProcessed(any(), eq(command.eventId()))).thenReturn(true);
        doThrow(new BusinessException(ErrorCode.CONFLICT, "reservation expired")).when(inventory).confirm(orderId);

        handler.handle(command);

        verify(events).reply(eq(EventTypes.INVENTORY_CONFIRMATION_FAILED), eq(orderId),
                any(InventoryMessages.InventoryConfirmationFailed.class), eq(command));
        verify(events, never()).reply(eq(EventTypes.INVENTORY_CONFIRMED), any(), any(), any());
    }

    @Test
    void releaseAlwaysAnswersReleased() {
        EventEnvelope<Object> command = command(EventTypes.RELEASE_INVENTORY,
                new InventoryMessages.ReleaseInventory(orderId, "payment failed"));
        when(inbox.markProcessed(any(), eq(command.eventId()))).thenReturn(true);

        handler.handle(command);

        verify(inventory).release(orderId);
        verify(events).reply(eq(EventTypes.INVENTORY_RELEASED), eq(orderId),
                any(InventoryMessages.InventoryReleased.class), eq(command));
    }
}
