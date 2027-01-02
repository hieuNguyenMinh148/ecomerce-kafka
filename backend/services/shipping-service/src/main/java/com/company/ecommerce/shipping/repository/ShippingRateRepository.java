package com.company.ecommerce.shipping.repository;

import com.company.ecommerce.shipping.entity.ShippingRate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShippingRateRepository extends JpaRepository<ShippingRate, String> {
}
