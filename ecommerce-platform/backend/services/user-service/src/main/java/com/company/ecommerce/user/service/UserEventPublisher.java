package com.company.ecommerce.user.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.PasswordResetRequested;
import com.company.ecommerce.common.events.payload.UserRegistered;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import com.company.ecommerce.user.entity.User;
import org.springframework.stereotype.Component;

/** Writes user events to the outbox. Must be called inside the business transaction. */
@Component
public class UserEventPublisher {

    private final OutboxPublisher outbox;

    public UserEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    public void publishRegistered(User user) {
        EventEnvelope<UserRegistered> envelope = EventEnvelope.create(
                EventTypes.USER_REGISTERED, 1, user.getId().toString(), user.getVersion(),
                OutboxPublisher.currentCorrelationId(), null, null,
                new UserRegistered(user.getId(), user.getEmail(), user.getFullName()));
        outbox.publish(new OutboxMessage(Topics.USER_EVENTS, "User",
                user.getId().toString(), user.getId().toString(), envelope));
    }

    public void publishPasswordResetRequested(User user, String resetToken) {
        EventEnvelope<PasswordResetRequested> envelope = EventEnvelope.create(
                EventTypes.PASSWORD_RESET_REQUESTED, 1, user.getId().toString(), user.getVersion(),
                OutboxPublisher.currentCorrelationId(), null, null,
                new PasswordResetRequested(user.getId(), user.getEmail(), user.getFullName(), resetToken));
        outbox.publish(new OutboxMessage(Topics.USER_EVENTS, "User",
                user.getId().toString(), user.getId().toString(), envelope));
    }
}
