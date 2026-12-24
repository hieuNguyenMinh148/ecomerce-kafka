package com.company.ecommerce.shipping.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.shipping.config.ShippingProperties;
import com.company.ecommerce.shipping.entity.ShippingRate;
import com.company.ecommerce.shipping.repository.ShippingRateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class ShippingFeeServiceTest {

    @Mock ShippingRateRepository rates;

    private final ShippingProperties properties = new ShippingProperties();
    private ShippingFeeService service;

    @BeforeEach
    void setUp() {
        service = new ShippingFeeService(rates, properties);
    }

    private ShippingRate rate(String province, String fee, int days) {
        ShippingRate rate = new ShippingRate();
        rate.setProvince(province);
        rate.setBaseFee(new BigDecimal(fee));
        rate.setEstimatedDays(days);
        return rate;
    }

    @Test
    void usesTheRateOfTheNormalizedProvince() {
        when(rates.findById("ho chi minh")).thenReturn(Optional.of(rate("ho chi minh", "20000", 2)));

        ShippingFeeService.Quote quote = service.quote("TP. Hồ Chí Minh", new BigDecimal("100000"));

        assertThat(quote.fee()).isEqualByComparingTo("20000");
        assertThat(quote.estimatedDays()).isEqualTo(2);
        assertThat(quote.freeShipping()).isFalse();
    }

    @Test
    void unknownProvinceFallsBackToTheDefaultRate() {
        when(rates.findById("atlantis")).thenReturn(Optional.empty());
        when(rates.findById("default")).thenReturn(Optional.of(rate("default", "30000", 5)));

        ShippingFeeService.Quote quote = service.quote("Atlantis", new BigDecimal("100000"));

        assertThat(quote.fee()).isEqualByComparingTo("30000");
        assertThat(quote.estimatedDays()).isEqualTo(5);
    }

    @Test
    void largeOrdersShipFreeWhenAThresholdIsConfigured() {
        properties.setFreeShippingThreshold(new BigDecimal("1000000"));
        when(rates.findById("ha noi")).thenReturn(Optional.of(rate("ha noi", "25000", 3)));

        assertThat(service.quote("Hà Nội", new BigDecimal("1000000")).fee()).isEqualByComparingTo("0");
        assertThat(service.quote("Hà Nội", new BigDecimal("1000000")).freeShipping()).isTrue();
        assertThat(service.quote("Hà Nội", new BigDecimal("999999")).fee()).isEqualByComparingTo("25000");
    }

    @Test
    void zeroThresholdDisablesFreeShipping() {
        properties.setFreeShippingThreshold(BigDecimal.ZERO);
        when(rates.findById("ha noi")).thenReturn(Optional.of(rate("ha noi", "25000", 3)));

        assertThat(service.quote("Hà Nội", new BigDecimal("99999999")).fee()).isEqualByComparingTo("25000");
    }

    @Test
    void missingDefaultRateIsAConfigurationError() {
        when(rates.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.quote("Anywhere", BigDecimal.TEN)).isInstanceOf(BusinessException.class);
    }

    @Test
    void upsertStoresTheNormalizedProvinceKey() {
        when(rates.findById("da nang")).thenReturn(Optional.empty());
        when(rates.save(any(ShippingRate.class))).thenAnswer(i -> i.getArgument(0));

        ShippingRate saved = service.upsertRate("Đà Nẵng", new BigDecimal("27000"), 3);

        assertThat(saved.getProvince()).isEqualTo("da nang");
        assertThat(saved.getBaseFee()).isEqualByComparingTo("27000");
        verify(rates).save(saved);
    }
}
