package com.company.ecommerce.common.observability;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ObservabilityDefaultsTest {

    @Test
    void kafkaObservationIsEnabledForProducersAndConsumers() throws IOException {
        List<PropertySource<?>> documents = new YamlPropertySourceLoader()
                .load("defaults", new ClassPathResource("observability-defaults.yml"));

        PropertySource<?> common = documents.get(0);
        assertThat(common.getProperty("spring.kafka.template.observation-enabled")).isEqualTo(true);
        assertThat(common.getProperty("spring.kafka.listener.observation-enabled")).isEqualTo(true);
    }
}
