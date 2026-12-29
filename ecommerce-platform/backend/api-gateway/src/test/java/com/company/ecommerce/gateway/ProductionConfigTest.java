package com.company.ecommerce.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionConfigTest {

    @Test
    void productionOverridesAreSafe() throws IOException {
        PropertySource<?> prod = new YamlPropertySourceLoader()
                .load("prod", new ClassPathResource("application-prod.yml")).get(0);

        assertThat(prod.getProperty("app.gateway.cors-allowed-origins")).isEqualTo("${CORS_ALLOWED_ORIGINS:}");
    }
}
