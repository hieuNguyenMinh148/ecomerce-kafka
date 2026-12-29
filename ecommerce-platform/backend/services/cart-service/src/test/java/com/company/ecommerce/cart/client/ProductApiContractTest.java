package com.company.ecommerce.cart.client;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Shared contract files in backend/contracts/http; change them only together with both sides. */
class ProductApiContractTest {

    private final JsonMapper mapper = JsonMapper.builder().findAndAddModules()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Test
    void readsWhatTheProviderPromises() throws IOException {
        ProductInfo[] products = mapper.readValue(Path.of("../../contracts/http/product-batch.json").toFile(), ProductInfo[].class);

        assertThat(products).hasSize(1);
        assertThat(products[0]).hasNoNullFieldsOrProperties();
        assertThat(products[0].images()).hasSize(1);
    }
}
