package com.company.ecommerce.shipping.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

/** Fee and delivery estimate for one destination province; the row named "default" covers everything else. */
@Entity
@Table(name = "shipping_rates")
@Getter
@Setter
@NoArgsConstructor
public class ShippingRate {

    public static final String DEFAULT_KEY = "default";

    @Id
    @Column(length = 100)
    private String province;

    @Column(name = "base_fee", nullable = false, precision = 14, scale = 2)
    private BigDecimal baseFee;

    @Column(name = "estimated_days", nullable = false)
    private int estimatedDays;

    @Version
    private long version;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
