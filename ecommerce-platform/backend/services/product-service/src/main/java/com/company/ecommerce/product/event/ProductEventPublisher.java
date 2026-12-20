package com.company.ecommerce.product.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.ProductPayload;
import com.company.ecommerce.common.events.payload.ProductPriceChanged;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import com.company.ecommerce.product.entity.Product;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Writes product events to the outbox (same transaction as the change). Key = productId. */
@Component
public class ProductEventPublisher {

    private final OutboxPublisher outbox;

    public ProductEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    public void publish(String eventType, Product product) {
        ProductPayload payload = new ProductPayload(product.getId(), product.getSku(), product.getName(),
                product.getPrice(), product.getCurrency(), product.getStatus().name(), product.getCategoryId());
        send(eventType, product, payload);
    }

    public void publishPriceChanged(Product product, BigDecimal oldPrice) {
        send(EventTypes.PRICE_CHANGED, product,
                new ProductPriceChanged(product.getId(), oldPrice, product.getPrice(), product.getCurrency()));
    }

    private void send(String eventType, Product product, Object payload) {
        String id = product.getId().toString();
        EventEnvelope<Object> envelope = EventEnvelope.create(eventType, 1, id, product.getVersion(),
                OutboxPublisher.currentCorrelationId(), null, null, payload);
        outbox.publish(new OutboxMessage(Topics.PRODUCT_EVENTS, "Product", id, id, envelope));
    }
}
