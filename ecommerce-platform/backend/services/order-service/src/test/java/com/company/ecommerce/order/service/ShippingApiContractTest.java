package com.company.ecommerce.order.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Shared contract files in backend/contracts/http; change them only together with both sides. */
class ShippingApiContractTest {

    private final JsonMapper mapper = JsonMapper.builder().findAndAddModules()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Test
    void readsWhatTheProviderPromises() throws IOException {
        RestShippingFeeCalculator.Quote quote = mapper.readValue(Path.of("../../contracts/http/shipping-quote.json").toFile(),
                RestShippingFeeCalculator.Quote.class);

        assertThat(quote.fee()).isEqualByComparingTo("30000");
        assertThat(quote.estimatedDays()).isEqualTo(2);
        assertThat(quote.freeShipping()).isTrue();
    }
}
