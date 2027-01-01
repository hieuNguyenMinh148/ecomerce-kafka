package com.company.ecommerce.product;

import com.company.ecommerce.product.dto.response.ProductResponse;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Shared contract files in backend/contracts/http; change them only together with both sides. */
class ProductApiContractTest {

    private final JsonMapper mapper = JsonMapper.builder().findAndAddModules()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Test
    void stillProvidesTheContractedFields() throws IOException {
        ProductResponse[] products = mapper.readValue(Path.of("../../contracts/http/product-batch.json").toFile(), ProductResponse[].class);

        assertThat(products).singleElement()
                .satisfies(product -> assertThat(product.sku()).isEqualTo("SKU-1"));
    }
}
