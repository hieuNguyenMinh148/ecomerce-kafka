package com.company.ecommerce.common.observability;

import com.company.ecommerce.common.events.EventHeaders;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.client.RestClient;

@AutoConfiguration
@ConditionalOnClass(MeterRegistry.class)
public class ObservabilityAutoConfiguration {

    /** Adds {@code application} and {@code environment} tags to every metric (used by Grafana dashboards). */
    @Bean
    public MeterRegistryCustomizer<MeterRegistry> commonMetricTags(
            @Value("${spring.application.name:unknown}") String application,
            @Value("${app.environment:local}") String environment) {
        return registry -> registry.config().commonTags("application", application, "environment", environment);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class ServletConfiguration {

        @Bean
        public FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter() {
            FilterRegistrationBean<CorrelationIdFilter> registration =
                    new FilterRegistrationBean<>(new CorrelationIdFilter());
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
            return registration;
        }
    }

    /** Every RestClient built from the auto-configured builder forwards the current correlation id. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(RestClient.class)
    static class RestClientConfiguration {

        @Bean
        public RestClientCustomizer correlationIdRestClientCustomizer() {
            return builder -> builder.requestInterceptor((request, body, execution) -> {
                String correlationId = MDC.get(EventHeaders.MDC_CORRELATION_ID);
                if (correlationId != null) {
                    request.getHeaders().set(EventHeaders.CORRELATION_ID, correlationId);
                }
                return execution.execute(request, body);
            });
        }
    }
}
