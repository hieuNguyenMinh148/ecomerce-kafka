package com.company.ecommerce.common.events;

import com.company.ecommerce.common.events.payload.OrderMessages;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compatibility rule of ARCHITECTURE 4.3: within one event version fields may only be added. A removed, renamed or
 * retyped field breaks consumers that are still running the previous build.
 */
class EventContractTest {

    private static final String PAYLOADS = "com.company.ecommerce.common.events.payload.";

    @Test
    void publishedFieldsAreStillPresentWithTheSameType() throws IOException, ClassNotFoundException {
        List<String> lines;
        try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/contracts/event-payloads.txt"))) {
            lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()).toList();
        }
        assertThat(lines).isNotEmpty();

        List<String> broken = new ArrayList<>();
        for (String line : lines) {
            String[] parts = line.split(" = ", 2);
            List<String> actual = new ArrayList<>();
            for (RecordComponent component : Class.forName(PAYLOADS + parts[0]).getRecordComponents()) {
                String type = component.getGenericType().getTypeName().replaceAll("\\b(?:[a-z]+\\.)+", "");
                actual.add(component.getName() + ":" + type);
            }
            for (String field : parts[1].split(", ")) {
                if (!actual.contains(field)) {
                    broken.add(parts[0] + "." + field);
                }
            }
        }
        assertThat(broken).isEmpty();
    }

    @Test
    void consumersIgnoreFieldsAddedByANewerProducer() {
        UUID orderId = UUID.randomUUID();
        var envelope = EventJson.read("""
                {"eventType":"x","eventVersion":1,"addedToEnvelope":true,
                 "payload":{"orderId":"%s","reason":"r","addedToPayload":1}}
                """.formatted(orderId));

        OrderMessages.CancelOrder payload = envelope.payloadAs(OrderMessages.CancelOrder.class);

        assertThat(payload).isEqualTo(new OrderMessages.CancelOrder(orderId, "r"));
        assertThat(envelope.payload().size()).isEqualTo(Map.of("orderId", 1, "reason", 1, "addedToPayload", 1).size());
    }
}
