package com.company.ecommerce.shipping;

import com.company.ecommerce.shipping.dto.response.QuoteResponse;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Shared contract files in backend/contracts/http; change them only together with both sides. */
class ShippingApiContractTest {

    private final JsonMapper mapper = JsonMapper.builder().findAndAddModules()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Test
    void stillProvidesTheContractedFields() throws IOException {
        QuoteResponse quote = mapper.readValue(Path.of("../../contracts/http/shipping-quote.json").toFile(), QuoteResponse.class);

        assertThat(quote.fee()).isEqualByComparingTo("30000");
    }
}
