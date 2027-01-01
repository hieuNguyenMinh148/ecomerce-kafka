package com.company.ecommerce.shipping.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.shipping.config.ShippingProperties;
import com.company.ecommerce.shipping.entity.ShippingRate;
import com.company.ecommerce.shipping.repository.ShippingRateRepository;
import com.company.ecommerce.shipping.util.ProvinceNames;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/** Shipping fee and delivery estimate from the rate table, with free shipping above a threshold. */
@Service
public class ShippingFeeService {

    public record Quote(BigDecimal fee, int estimatedDays, boolean freeShipping) {
    }

    private final ShippingRateRepository rates;
    private final ShippingProperties properties;

    public ShippingFeeService(ShippingRateRepository rates, ShippingProperties properties) {
        this.rates = rates;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public Quote quote(String province, BigDecimal subtotal) {
        ShippingRate rate = rateFor(province);
        BigDecimal threshold = properties.getFreeShippingThreshold();
        boolean free = threshold != null && threshold.signum() > 0 && subtotal != null
                && subtotal.compareTo(threshold) >= 0;
        return new Quote(free ? BigDecimal.ZERO : rate.getBaseFee(), rate.getEstimatedDays(), free);
    }

    @Transactional(readOnly = true)
    public int estimatedDays(String province) {
        return rateFor(province).getEstimatedDays();
    }

    @Transactional(readOnly = true)
    public List<ShippingRate> listRates() {
        return rates.findAll().stream().sorted((a, b) -> a.getProvince().compareTo(b.getProvince())).toList();
    }

    @Transactional
    public ShippingRate upsertRate(String province, BigDecimal baseFee, int estimatedDays) {
        String key = ProvinceNames.normalize(province);
        if (key.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Province is required");
        }
        ShippingRate rate = rates.findById(key).orElseGet(() -> {
            ShippingRate fresh = new ShippingRate();
            fresh.setProvince(key);
            return fresh;
        });
        rate.setBaseFee(baseFee);
        rate.setEstimatedDays(estimatedDays);
        return rates.save(rate);
    }

    private ShippingRate rateFor(String province) {
        return rates.findById(ProvinceNames.normalize(province))
                .or(() -> rates.findById(ShippingRate.DEFAULT_KEY))
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_ERROR,
                        "No default shipping rate is configured"));
    }
}
